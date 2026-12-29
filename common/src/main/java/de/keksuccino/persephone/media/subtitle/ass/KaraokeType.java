package de.keksuccino.persephone.media.subtitle.ass;

/**
 * The kinds of karaoke, which differ in what happens when the time of a syllable has come.
 */
enum KaraokeType {

    /** No karaoke. */
    NONE,
    /** {@code \k}: switches from the secondary to the primary color. */
    SWITCH,
    /** {@code \kf}: the primary color fills the syllable from left to right. */
    FILL,
    /** {@code \ko}: like {@link #SWITCH}, and the border isn't there before. */
    BORDER

}
