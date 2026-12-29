package de.keksuccino.persephone.rendering.font;

/**
 * What a character should look like, which decides in which order the files get searched for it. The caches of {@link FontFamily} use the ordinals.
 */
enum GlyphLook {

    TEXT,
    /** An emoji that is a single character, like most smileys. */
    EMOJI,
    /** An emoji that consists of multiple characters, like flags, keycaps, and symbols that only are emojis because of the selector behind them. Files without colors often have the first character, but can't draw the whole emoji. */
    EMOJI_SEQUENCE;

    static final int COUNT = 3;

}
