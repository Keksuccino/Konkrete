package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.SortedMap;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Everything the game can draw into its HUD, read from its code.<br>
 * It gets saved as a text file that is easy to read and to compare. See {@link HudAnalyzer} for how it gets created.
 *
 * @param entries The methods that start drawing. Everything else gets called by them.
 * @param methods All methods that draw something for the HUD, by their name.
 * @param textureGroups The textures of draw calls that can use many different ones, like the hearts.
 * @param collector The public methods of the class that collects everything drawn in a frame. Nothing can get into the HUD without one of them.
 * @param otherSprites The HUD sprites of the game that its code never mentions, because a data file picks them or nothing uses them.
 */
record HudSnapshot(@NotNull SortedSet<String> entries, @NotNull SortedMap<String, HudMethod> methods, @NotNull SortedMap<String, SortedSet<String>> textureGroups, @NotNull SortedSet<String> collector, @NotNull SortedSet<String> otherSprites) {

    private static final String ENTRY = "entry ";
    private static final String METHOD = "method ";
    private static final String TEXTURES = "textures ";
    private static final String COLLECTOR = "everything gets collected by";
    private static final String OTHER_SPRITES = "sprites without code";
    private static final String INDENT = "    ";

    @NotNull
    String toText() {
        StringBuilder text = new StringBuilder();
        for (String entry : this.entries) text.append(ENTRY).append(entry).append('\n');
        for (HudMethod method : this.methods.values()) {
            text.append('\n').append(METHOD).append(method.name()).append('\n');
            for (HudStep step : method.steps()) text.append(INDENT).append(step.toLine()).append('\n');
        }
        this.textureGroups.forEach((name, textures) -> appendList(text, TEXTURES + name, textures));
        appendList(text, COLLECTOR, this.collector);
        appendList(text, OTHER_SPRITES, this.otherSprites);
        return text.toString();
    }

    private static void appendList(@NotNull StringBuilder text, @NotNull String title, @NotNull SortedSet<String> lines) {
        text.append('\n').append(title).append('\n');
        for (String line : lines) text.append(INDENT).append(line).append('\n');
    }

    @NotNull
    static HudSnapshot parse(@NotNull String text) {
        HudSnapshot snapshot = new HudSnapshot(new TreeSet<>(), new TreeMap<>(), new TreeMap<>(), new TreeSet<>(), new TreeSet<>());
        List<HudStep> steps = null;
        SortedSet<String> list = null;
        for (String line : text.lines().toList()) {
            if (line.isBlank() || line.startsWith("#")) continue;
            if (line.startsWith(ENTRY)) {
                snapshot.entries.add(line.substring(ENTRY.length()));
            } else if (line.startsWith(METHOD)) {
                steps = new ArrayList<>();
                list = null;
                String name = line.substring(METHOD.length());
                snapshot.methods.put(name, new HudMethod(name, "", steps));
            } else if (line.startsWith(TEXTURES)) {
                list = snapshot.textureGroups.computeIfAbsent(line.substring(TEXTURES.length()), key -> new TreeSet<>());
            } else if (line.equals(COLLECTOR)) {
                list = snapshot.collector;
            } else if (line.equals(OTHER_SPRITES)) {
                list = snapshot.otherSprites;
            } else if (list != null) {
                list.add(line.strip());
            } else if (steps != null) {
                steps.add(HudStep.parse(line.substring(INDENT.length())));
            } else {
                throw new IllegalArgumentException("Not a line of a HUD snapshot: " + line);
            }
        }
        return snapshot;
    }

    /** Gets all textures that a step can use. */
    @NotNull
    Set<String> texturesOf(@NotNull HudStep step) {
        Set<String> textures = new TreeSet<>();
        for (String texture : step.textures()) {
            if (texture.startsWith("<")) textures.addAll(this.textureGroups.getOrDefault(texture.substring(1, texture.length() - 1), Collections.emptySortedSet()));
            else textures.add(texture);
        }
        return textures;
    }

    /** Gets all overloads of a method, by its class and name without parameters. */
    @NotNull
    List<HudMethod> methodsNamed(@NotNull String shortName) {
        return this.methods.values().stream().filter(method -> method.shortName().equals(shortName)).toList();
    }

}
