package de.keksuccino.persephone.media.subtitle.ass;

/**
 * Characters next to each other in the same line that look the same, so they get combined into the same masks and get their karaoke color together.
 */
final class Segment {

    /** The characters that belong to it. */
    int start;
    int end;
    /** The first character that isn't hidden, or -1 if there is none. The whole segment gets drawn with the look of its run. */
    int firstVisible;
    /** Where the karaoke color starts and ends to fill it, in 1/64 pixels. */
    int fillStart;
    int fillEnd;

    /** What the current time means for the karaoke. {@link KaraokeTimer} sets the following fields. */
    KaraokeType karaoke;
    /** If the time of the segment has come, so it's drawn with the primary color. */
    boolean sung;
    /** If only the part up to {@link #fillPosition} is sung. */
    boolean partlySung;
    /** Distance from the left edge of the segment in 1/64 pixels. */
    int fillPosition;
    /** If the primary and the secondary color have changed their places, because the text is upside down and gets filled from the right. */
    boolean swapsColors;

}
