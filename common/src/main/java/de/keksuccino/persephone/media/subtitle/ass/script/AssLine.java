package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;

/**
 * The compiled text of an event: characters, drawings and tags in the order of the text. Never changes, so everything that depends on the time has to get calculated from it for every frame.<br><br>
 *
 * The tags only count for the text and the drawings after them, except for the ones that count for the whole line, see {@link AssTagType}. A tag doesn't have to change anything, so two pieces of text with a tag between them can still
 * look the same and belong together.
 */
public final class AssLine {

    /** The character of a line break, no matter if it was written as {@code \N} or {@code \n}. */
    public static final int LINE_BREAK = '\n';
    /** The character that stands for a drawing. */
    public static final int DRAWING = 0xFFFC;

    private final int[] characters;
    private final AssItem[] items;
    private final int wrapStyle;
    private final boolean placed;
    private final boolean animated;

    AssLine(int @NotNull [] characters, @NotNull AssItem @NotNull [] items, int wrapStyle, boolean placed, boolean animated) {
        this.characters = characters;
        this.items = items;
        this.wrapStyle = wrapStyle;
        this.placed = placed;
        this.animated = animated;
    }

    /**
     * All characters of the line as code points, with {@link #LINE_BREAK} for line breaks, and with {@link #DRAWING} in the place of every drawing. Each one belongs to exactly one {@link AssText} or {@link AssDrawing}. All escapes are
     * resolved: {@code \h} is a no-break space (U+00A0), and tabs are normal spaces. Empty if there is nothing to draw. Nobody is allowed to change the array.
     */
    public int @NotNull [] getCharacters() {
        return this.characters;
    }

    /**
     * Nobody is allowed to change the array.
     */
    @NotNull
    public AssItem @NotNull [] getItems() {
        return this.items;
    }

    /**
     * How lines get wrapped that are too long. One value counts for the whole text. Everything that has influence on it is already included: {@code \q}, the script and scrolling effects.
     *
     * @return 0 for lines of similar length with the first ones wider, 1 for filling every line, 2 for no wrapping, 3 for lines of similar length with the last ones wider. Scripts can have other
     * values too. The renderer treats 3 and all unknown values like 0.
     */
    public int getWrapStyle() {
        return this.wrapStyle;
    }

    /**
     * If the line has something that ties it to a place in the video: a position, a movement, an origin, a clip or a drawing. It looks at the raw text for that, so broken tags count too. Lines like that never move into the bars
     * next to the video.
     */
    public boolean isPlaced() {
        return this.placed;
    }

    /**
     * If the line has tags that change something during the event: animations, movements, fades or karaoke. The effect of the event doesn't count.
     */
    public boolean isAnimated() {
        return this.animated;
    }

}
