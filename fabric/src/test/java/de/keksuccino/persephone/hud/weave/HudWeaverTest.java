package de.keksuccino.persephone.hud.weave;

import de.keksuccino.persephone.hud.file.HudFiles;
import de.keksuccino.persephone.hud.file.SampleHud;
import de.keksuccino.persephone.hud.trace.HudTrace;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Changes a real class and runs it. The JVM checks the whole class while it gets loaded, so these tests also fail if the weaver writes something invalid.
 */
class HudWeaverTest {

    private static final Class<?>[] GRAPHICS = {GuiGraphicsExtractor.class};

    private Class<?> changedClass;
    private Object drawings;

    @NotNull
    private static byte[] read(@NotNull Class<?> type) throws IOException {
        try (InputStream in = type.getClassLoader().getResourceAsStream(type.getName().replace('.', '/') + ".class")) {
            return in.readAllBytes();
        }
    }

    @NotNull
    private static byte[] weave(@NotNull Class<?> type) throws IOException {
        GraphicsTypes graphics = new GraphicsTypes();
        ClassBytesWeaver weaver = new ClassBytesWeaver(new HudWeaver(graphics, new HudFiles()), graphics, new SampleHud.Mods(Path.of("missing")));
        return weaver.weave(read(type));
    }

    @BeforeEach
    void loadChangedClass() throws ReflectiveOperationException, IOException {
        byte[] bytes = weave(SampleDrawings.class);
        this.changedClass = new ClassLoader(SampleDrawings.class.getClassLoader()) {

            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.equals(SampleDrawings.class.getName())) return super.loadClass(name, resolve);
                Class<?> loaded = this.findLoadedClass(name);
                return (loaded != null) ? loaded : this.defineClass(name, bytes, 0, bytes.length);
            }

        }.loadClass(SampleDrawings.class.getName());
        this.drawings = this.changedClass.getConstructor().newInstance();
        HudTrace.start();
    }

    @AfterEach
    void stop() {
        HudTrace.stop();
    }

    private Object run(@NotNull String method, @NotNull Class<?>[] parameters, Object... arguments) throws ReflectiveOperationException {
        return this.changedClass.getMethod(method, parameters).invoke(this.drawings, arguments);
    }

    private Object getField(@NotNull String name) throws ReflectiveOperationException {
        return this.changedClass.getField(name).get(this.drawings);
    }

    @Test
    void pathsKnowTheMethodsAndTheCalls() throws ReflectiveOperationException {
        assertEquals(30, this.run("nested", new Class<?>[]{GuiGraphicsExtractor.class, long.class, double.class}, null, 20L, 1.5D));
        List<String> expected = List.of("nested[SampleDrawings]@1 > simple[SampleDrawings]", "nested[SampleDrawings]@2 > simple[SampleDrawings]", "nested[SampleDrawings]");
        assertEquals(expected, this.getField("paths"));
        assertEquals("ROOT", HudTrace.current().toString());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2, 4, 5, 7, 8, 101})
    void methodsStillDoTheSame(int mode) throws ReflectiveOperationException {
        Class<?>[] parameters = {GuiGraphicsExtractor.class, int.class};
        assertEquals(new SampleDrawings().branches(null, mode), this.run("branches", parameters, null, mode));
        assertEquals("ROOT", HudTrace.current().toString());
    }

    @Test
    void exceptionsLeaveThePath() {
        InvocationTargetException ex = assertThrows(InvocationTargetException.class, () -> this.run("failing", GRAPHICS, new Object[]{null}));
        assertEquals(IllegalArgumentException.class, ex.getCause().getClass());
        assertEquals("ROOT", HudTrace.current().toString());
    }

    @Test
    void lambdasBelongToTheirMethod() throws ReflectiveOperationException {
        this.run("lambda", GRAPHICS, new Object[]{null});
assertTrue(((List<?>)this.getField("paths")).getFirst().toString().contains(" > lambda#lambda"));
    }

    @Test
    void otherMethodsStayAsTheyAre() throws ReflectiveOperationException, IOException {
        this.run("unrelated", new Class<?>[]{String.class}, "text");
        assertEquals(List.of("ROOT"), this.getField("paths"));
        byte[] unrelated = read(ModDependencies.class);
        GraphicsTypes graphics = new GraphicsTypes();
        assertSame(unrelated, new ClassBytesWeaver(new HudWeaver(graphics, new HudFiles()), graphics, new SampleHud.Mods(Path.of("missing"))).weave(unrelated));
    }

}
