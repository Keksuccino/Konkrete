package de.keksuccino.persephone.hud.trace;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class HudTraceTest {

    private static final int HUD = register("Hud", "extract", null);
    private static final int MODULE = register("Module", "draw", TraceInstances.AUTOMATIC);

    private static int register(@NotNull String className, @NotNull String method, TraceInstances instances) {
        return HudTrace.register(new TraceMarker(TraceMarker.Kind.MOD, "test", "com.example." + className, method, "()V", List.of(), instances));
    }

    @BeforeEach
    void startFrame() {
        HudTrace.start();
    }

    @AfterEach
    void stop() {
        HudTrace.stop();
    }

    /** Runs a marked method with an object, and returns its node. */
    @NotNull
    private static TraceNode draw(int marker, Object object) {
        TraceNode before = HudTrace.enter(marker, object);
        try {
            return HudTrace.current();
        } finally {
            HudTrace.exit(before);
        }
    }

    @Test
    void samePathIsAlwaysTheSameNode() {
        HudTrace.site = 3;
        TraceNode before = HudTrace.enter(HUD);
        TraceNode node = HudTrace.current();
        assertEquals(3, node.getCallSite());
        HudTrace.site = 7;
        HudTrace.exit(before);
        assertEquals(3, HudTrace.site);
        HudTrace.enter(HUD);
        assertSame(node, HudTrace.current());
    }

    @Test
    void otherCallIsAnotherPath() {
        HudTrace.site = 1;
        TraceNode first = draw(MODULE, null);
        HudTrace.site = 2;
        assertNotSame(first, draw(MODULE, null));
    }

    @Test
    void objectsWithIdsKeepTheirNodes() {
        TraceNode clock = draw(MODULE, new NamedModule("clock"));
        TraceNode radar = draw(MODULE, new NamedModule("radar"));
        assertEquals("clock", clock.getInstance().name());
        HudTrace.stop();
        HudTrace.start();
        // Some mods create new objects for the same things in every frame, and the order can be different
        assertSame(radar, draw(MODULE, new NamedModule("radar")));
        assertSame(clock, draw(MODULE, new NamedModule("clock")));
    }

    @Test
    void equalObjectsGetNumbers() {
        assertEquals(0, draw(MODULE, new PlainModule()).getInstance().number());
        assertEquals(1, draw(MODULE, new PlainModule()).getInstance().number());
    }

    /** Persephone itself wraps the code of the loaders to enter the scope of a HUD layer, so it has to be there when the layer gets drawn. */
    @Test
    void wrappedCodeBelongsToTheOriginalMethodAndItsScopes() {
        TraceScope layer = new TraceScope("content", "mymod", "layer");
        HudTrace.enter(HUD);
        TraceNode original = HudTrace.current();
        HudTrace.site = 2;
        TraceNode beforeMod = HudTrace.enter(MODULE);
        TraceNode beforeOriginal = HudTrace.enterOriginal(HudTrace.createKey(HUD, 2));
        assertSame(original, HudTrace.current());
        assertEquals(2, HudTrace.site);
        HudTrace.exitOriginal(beforeOriginal);
        TraceNode beforeScope = HudTrace.enterScope(layer);
        beforeOriginal = HudTrace.enterOriginal(HudTrace.createKey(HUD, 2));
        assertSame(layer, HudTrace.current().getScope());
        assertSame(original, HudTrace.current().getParent());
        assertEquals(2, HudTrace.current().getCallSite());
        HudTrace.exitOriginal(beforeOriginal);
        HudTrace.exit(beforeScope);
        HudTrace.exit(beforeMod);
        assertSame(original, HudTrace.current());
    }

    /** Names of players change all the time, and nobody should find them in a file. */
    @Test
    void privateDataIsNoId() {
        assertNull(draw(MODULE, new NamedModule("9f5a1c1e-1b2d-4c3e-8f4a-5b6c7d8e9f01")).getInstance().name());
        assertNull(draw(MODULE, new NamedModule("Hello you!")).getInstance().name());
        assertNull(draw(MODULE, new PlayerRow("Steve")).getInstance().name());
    }

    @Test
    void nothingHappensOutsideOfTheHud() {
        HudTrace.stop();
        assertNull(HudTrace.enter(HUD));
    }

    private record NamedModule(String id) {
    }

    private record PlayerRow(String playerName) {
    }

    private static final class PlainModule {
    }

}
