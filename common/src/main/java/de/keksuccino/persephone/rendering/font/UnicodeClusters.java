package de.keksuccino.persephone.rendering.font;

import org.jetbrains.annotations.NotNull;

/**
 * Splits text into clusters, which are the characters people see. One of them can consist of many codepoints, like letters with accents, flags and most emojis.
 * Every cluster gets drawn by a single font file, and never gets split by a line break or the caret of a text field.
 */
final class UnicodeClusters {

    private static final int ZERO_WIDTH_NON_JOINER = 0x200C;
    static final int ZERO_WIDTH_JOINER = 0x200D;
    /** Turns the character before it into a normal character without colors. */
    static final int TEXT_PRESENTATION_SELECTOR = 0xFE0E;
    /** Turns the character before it into a colored emoji. */
    static final int EMOJI_PRESENTATION_SELECTOR = 0xFE0F;
    static final int COMBINING_KEYCAP = 0x20E3;

    private static final int FIRST_EMOJI_BLOCK = 0x1F000;
    private static final int FIRST_COMBINING_CHARACTER = 0x300;

    private UnicodeClusters() {
    }

    /**
     * Returns where the cluster that starts at {@code start} ends.
     */
    static int findEnd(@NotNull int[] codepoints, int start, int end) {
        int index = start + 1;
        // Nearly all characters in most texts end here
        if ((index >= end) || (codepoints[index] < FIRST_COMBINING_CHARACTER)) return index;
        int first = codepoints[start];
        if (first == '\n') return index;
        // Two of them are one flag
        if (isRegionalIndicator(first)) return isRegionalIndicator(codepoints[index]) ? (index + 1) : index;
        while (index < end) {
            int next = codepoints[index];
            if (isExtender(next)) {
                index++;
            } else if ((next == ZERO_WIDTH_JOINER) && ((index + 1) < end) && Character.isExtendedPictographic(codepoints[index + 1])) {
                index += 2;
            } else if (isJoiner(next) && Character.isLetter(first) && !RightToLeft.isLetter(first)) {
                // Languages of India use them to change how a letter gets connected, so its marks can also be behind them
                index++;
            } else {
                break;
            }
        }
        return index;
    }

    /**
     * Does the same as {@link #findEnd} for text in {@linkplain TextOrder#VISUAL visual order}, where the marks of languages like Hebrew are in front of their letter.
     */
    static int findVisualEnd(@NotNull int[] codepoints, int start, int end) {
        int letter = start;
        while ((letter < end) && isExtender(codepoints[letter])) letter++;
        if ((letter < end) && RightToLeft.isLetter(codepoints[letter])) return letter + 1;
        int clusterEnd = findEnd(codepoints, start, end);
        // The marks at the end can already belong to the next letter
        if ((clusterEnd < end) && RightToLeft.isLetter(codepoints[clusterEnd])) {
            while ((clusterEnd > (start + 1)) && (RightToLeft.isMark(codepoints[clusterEnd - 1]) || isJoiner(codepoints[clusterEnd - 1]))) clusterEnd--;
        }
        return clusterEnd;
    }

    /**
     * Returns if the cluster should look like a colored emoji, as long as a font has one for it.
     */
    static boolean isEmoji(@NotNull int[] codepoints, int start, int end) {
        int first = codepoints[start];
        if (isRegionalIndicator(first)) return true;
        boolean emoji = prefersEmojiPresentation(first);
        for (int i = start + 1; i < end; i++) {
            int codepoint = codepoints[i];
            if (codepoint == TEXT_PRESENTATION_SELECTOR) return false;
            if ((codepoint == EMOJI_PRESENTATION_SELECTOR) || (codepoint == COMBINING_KEYCAP) || Character.isEmojiModifier(codepoint) || isTag(codepoint)) emoji = true;
            if ((codepoint == ZERO_WIDTH_JOINER) && ((i + 1) < end) && Character.isExtendedPictographic(codepoints[i + 1])) emoji = true;
        }
        return emoji;
    }

    /**
     * Unicode says that some of the newer symbols, like the trash can U+1F5D1, are no emojis without a presentation selector. Nearly nobody knows that when they paste one into a text, so all of them count as emojis here.
     */
    private static boolean prefersEmojiPresentation(int codepoint) {
        return (codepoint >= FIRST_EMOJI_BLOCK) ? Character.isExtendedPictographic(codepoint) : Character.isEmojiPresentation(codepoint);
    }

    /**
     * Returns if the codepoint always belongs to the character before it.
     */
    private static boolean isExtender(int codepoint) {
        if (codepoint < FIRST_COMBINING_CHARACTER) return false;
        if (Character.isEmojiModifier(codepoint) || isTag(codepoint) || isTrailingJamo(codepoint)) return true;
        int type = Character.getType(codepoint);
        return (type == Character.NON_SPACING_MARK) || (type == Character.ENCLOSING_MARK) || (type == Character.COMBINING_SPACING_MARK);
    }

    private static boolean isJoiner(int codepoint) {
        return (codepoint == ZERO_WIDTH_JOINER) || (codepoint == ZERO_WIDTH_NON_JOINER);
    }

    private static boolean isRegionalIndicator(int codepoint) {
        return (codepoint >= 0x1F1E6) && (codepoint <= 0x1F1FF);
    }

    /** Invisible characters that some flags consist of, like the one of Scotland. */
    private static boolean isTag(int codepoint) {
        return (codepoint >= 0xE0020) && (codepoint <= 0xE007F);
    }

    /** The second and third part of Korean syllables that are split into their letters, for example in file names on macOS. */
    private static boolean isTrailingJamo(int codepoint) {
        return (codepoint >= 0x1160) && (codepoint <= 0x11FF);
    }

}
