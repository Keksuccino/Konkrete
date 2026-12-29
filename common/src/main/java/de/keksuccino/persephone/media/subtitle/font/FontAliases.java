package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Other names to look for when a font isn't installed. The fonts of a group have the same sizes for all characters, so texts and signs look nearly the same with any of them.
 */
final class FontAliases {

    private static final List<List<String>> GROUPS = List.of(
            List.of("Arial", "Helvetica", "Liberation Sans", "Arimo", "Nimbus Sans"),
            List.of("Arial Narrow", "Liberation Sans Narrow", "Nimbus Sans Narrow"),
            List.of("Times New Roman", "Times", "Liberation Serif", "Tinos", "Nimbus Roman", "serif"),
            List.of("Courier New", "Courier", "Liberation Mono", "Cousine", "Nimbus Mono PS", "monospace"),
            List.of("Calibri", "Carlito"),
            List.of("Cambria", "Caladea"),
            List.of("Georgia", "Gelasio"));

    private FontAliases() {
    }

    /**
     * Finds the names of fonts that can replace a font that isn't installed, the best one first. It doesn't check if these are installed.
     *
     * @param name Upper and lower case don't matter.
     * @return Empty if there is no replacement.
     */
    @NotNull
    static List<String> find(@NotNull String name) {
        for (List<String> group : GROUPS) {
            if (group.stream().noneMatch(name::equalsIgnoreCase)) continue;
            List<String> others = new ArrayList<>(group);
            others.removeIf(name::equalsIgnoreCase);
            return others;
        }
        return List.of();
    }

}
