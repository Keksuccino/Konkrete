package de.keksuccino.persephone.hud.check;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * One thing that a method of the HUD does, in the order of its code.
 *
 * @param depth 0 for the method itself, more for code in a lambda.
 * @param kind What it does.
 * @param text What exactly it does, without numbers and positions. A change here can affect the mapping.
 * @param details Where and how big it gets drawn, in which color, which text. Empty if there is nothing to tell.
 */
record HudStep(int depth, @NotNull Kind kind, @NotNull String text, @NotNull String details) {

    enum Kind {

        /** Draws something. */
        DRAW("draw"),
        /** Runs another method that draws something. */
        CALL("call"),
        /** Creates a lambda that draws something, and gives it to another method or keeps it in a field. */
        LAMBDA("lambda"),
        /** Starts a new layer above everything that got drawn before. */
        STRATUM("layer"),
        /** Gives the graphics object away, for example to an event that lets mods draw. */
        HANDOVER("give"),
        /** Moves, scales or clips everything that follows. Only affects how it looks. */
        TRANSFORM("pose");

        final String id;

        Kind(@NotNull String id) {
            this.id = id;
        }

    }

    /** Comes after calls that are not followed, because screens are not part of the HUD. */
    static final String NOT_HUD = " (not part of the HUD)";
    /** Comes after calls that could run so many different methods that following them makes no sense. */
    static final String UNCLEAR = " (too many possible targets)";
    /** Comes before the methods that a call really runs, if the name of the call alone doesn't tell. */
    static final String TARGETS = " => ";
    private static final String DETAILS_SEPARATOR = " | ";

    /** If this step only affects how things look, but not which things there are. */
    boolean isDetail() {
        return this.kind == Kind.TRANSFORM;
    }

    /** If nobody can tell what gets drawn here. Counts as a draw call that belongs to no part, so somebody has to look at it. */
    boolean isUnclear() {
        return this.text.endsWith(UNCLEAR);
    }

    /** The step without its numbers and positions. */
    @NotNull
    String structure() {
        return "    ".repeat(this.depth) + this.kind.id + " " + this.text;
    }

    @NotNull
    String toLine() {
        return this.details.isEmpty() ? this.structure() : this.structure() + DETAILS_SEPARATOR + this.details;
    }

    /** Gets the methods that a call can run, as class and name without parameters. */
    @NotNull
    List<String> targets() {
        if (this.kind != Kind.CALL || this.text.endsWith(NOT_HUD) || this.isUnclear()) return List.of();
        int targets = this.text.indexOf(TARGETS);
        if (targets < 0) return List.of(this.text.split(" ")[0]);
        // Textures come after the targets.
        return Arrays.stream(this.text.substring(targets + TARGETS.length()).split(", ")).map(target -> target.split(" ")[0]).toList();
    }

    /** Gets all textures that are named in this step, and the names of texture groups in angle brackets. */
    @NotNull
    Set<String> textures() {
        Set<String> textures = new TreeSet<>();
        String text = this.kind == Kind.CALL && this.text.contains(TARGETS) ? this.text.substring(this.text.indexOf(TARGETS) + TARGETS.length()) : this.text;
        for (String word : text.split(" ")) {
            if (word.startsWith("<")) textures.add(word);
            else if (word.contains("/")) textures.addAll(Arrays.asList(word.replaceAll("[{},]", "").split("\\|")));
        }
        return textures;
    }

    @NotNull
    static HudStep parse(@NotNull String line) {
        String content = line.stripLeading();
        int depth = (line.length() - content.length()) / 4;
        int separator = content.indexOf(DETAILS_SEPARATOR);
        String structure = separator < 0 ? content : content.substring(0, separator);
        String details = separator < 0 ? "" : content.substring(separator + DETAILS_SEPARATOR.length());
        String id = structure.contains(" ") ? structure.substring(0, structure.indexOf(' ')) : structure;
        Kind kind = Arrays.stream(Kind.values()).filter(value -> value.id.equals(id)).findFirst().orElseThrow(() -> new IllegalArgumentException("Not a step of a HUD snapshot: " + line));
        return new HudStep(depth, kind, structure.substring(Math.min(structure.length(), id.length() + 1)), details);
    }

}
