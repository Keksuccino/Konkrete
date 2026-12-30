package de.keksuccino.persephone.media.subtitle.vtt.css;

/**
 * What happens to spaces and long lines, the property {@code white-space}.
 *
 * @param keepsSpaces If several spaces in a row and spaces at the start of a line stay. Otherwise they become one or disappear.
 * @param keepsLineBreaks If a line break in the text is one on the screen. Otherwise it's a space.
 * @param wraps If lines get wrapped that are too long.
 * @param breaksSpaces If spaces at the end of a line need space like letters, so they can move into the next line. Otherwise they reach over the edge.
 */
public record WhiteSpace(boolean keepsSpaces, boolean keepsLineBreaks, boolean wraps, boolean breaksSpaces) {

    /** What cues have without a style sheet. */
    public static final WhiteSpace PRE_LINE = new WhiteSpace(false, true, true, false);
    static final WhiteSpace NORMAL = new WhiteSpace(false, false, true, false);
    static final WhiteSpace NOWRAP = new WhiteSpace(false, false, false, false);
    static final WhiteSpace PRE = new WhiteSpace(true, true, false, false);
    static final WhiteSpace PRE_WRAP = new WhiteSpace(true, true, true, false);
    static final WhiteSpace BREAK_SPACES = new WhiteSpace(true, true, true, true);

}
