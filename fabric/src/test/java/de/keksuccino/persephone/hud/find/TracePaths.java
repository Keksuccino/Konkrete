package de.keksuccino.persephone.hud.find;

import de.keksuccino.persephone.hud.trace.HudTrace;
import de.keksuccino.persephone.hud.trace.TraceInstances;
import de.keksuccino.persephone.hud.trace.TraceMarker;
import de.keksuccino.persephone.hud.trace.TraceNode;
import de.keksuccino.persephone.hud.trace.TraceScope;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns the text of a code path into real nodes, by running through it like the changed classes do in the game. It's the same text that {@link TraceNode#toString()} returns, but without the numbers of the calls.
 * HUD layers look like {@code <mymod:clock>}.
 */
public final class TracePaths {

    private static final Pattern METHOD = Pattern.compile("(?<mod>[^:]+):(?<class>[^#]+)#(?<method>[^\\[]+)(\\[(?<type>[^=#]+)(=(?<name>[^#]+))?(#(?<number>\\d+))?])?");
    private static final Map<String, Integer> MARKERS = new HashMap<>();
    private static final Map<String, TraceScope> LAYERS = new HashMap<>();
    private static final Map<String, Thing> THINGS = new HashMap<>();
    private static final TraceInstances INSTANCES = new TraceInstances() {

        @Override
        @NotNull
        public String getType(@NotNull Object object) {
            return ((Thing)object).type;
        }

        @Override
        @Nullable
        public String getName(@NotNull Object object) {
            return ((Thing)object).name;
        }

    };

    private TracePaths() {
    }

    @NotNull
    public static TraceNode parse(@NotNull String path) {
        HudTrace.start();
        for (String step : path.split(" > ")) {
            if (step.startsWith("<")) {
                String id = step.substring(1, step.length() - 1);
                HudTrace.enterScope(LAYERS.computeIfAbsent(id, key -> new TraceScope(id, id.substring(0, id.indexOf(':')), id)));
                continue;
            }
            Matcher matcher = METHOD.matcher(step);
            if (!matcher.matches()) throw new IllegalArgumentException(step);
            enter(matcher);
        }
        TraceNode node = HudTrace.current();
        HudTrace.stop();
        return node;
    }

    private static void enter(@NotNull MatchResult step) {
        String modId = step.group("mod");
        TraceMarker.Kind kind = !modId.equals("minecraft") ? TraceMarker.Kind.MOD : step.group("class").equals("GuiGraphicsExtractor") ? TraceMarker.Kind.HELPER : TraceMarker.Kind.VANILLA;
        int marker = MARKERS.computeIfAbsent(modId + ":" + step.group("class") + "#" + step.group("method"), key -> HudTrace.register(new TraceMarker(kind, modId, step.group("class"), step.group("method"), "()V", List.of(), INSTANCES)));
        if (step.group("type") == null) {
            HudTrace.enter(marker);
            return;
        }
        int number = (step.group("number") != null) ? Integer.parseInt(step.group("number")) : 0;
        // An object only gets a number if there were others in the same frame that look the same
        for (int i = 0; i <= number; i++) {
            Thing thing = THINGS.computeIfAbsent(step.group("type") + "=" + step.group("name") + "#" + i, key -> new Thing(step.group("type"), step.group("name")));
            TraceNode before = HudTrace.enter(marker, thing);
            if (i < number) HudTrace.exit(before);
        }
    }

    /**
     * Returns the ID of a layer, or the part that one of the vanilla methods draws.
     */
    @Nullable
    static String getHostId(@NotNull TraceNode node) {
        if (node.getScope() != null) return (String)node.getScope().getContent();
        return node.getMarker().method().equals("extractFood") ? "minecraft:food" : null;
    }

    /** Not a record, because two objects are never the same thing, also if they look like it. */
    private static final class Thing {

        private final String type;
        @Nullable
        private final String name;

        private Thing(@NotNull String type, @Nullable String name) {
            this.type = type;
            this.name = name;
        }

    }

}
