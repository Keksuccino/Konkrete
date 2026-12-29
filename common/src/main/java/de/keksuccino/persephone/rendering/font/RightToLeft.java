package de.keksuccino.persephone.rendering.font;

/**
 * Finds the characters of languages that get read from right to left, like Arabic and Hebrew.
 */
final class RightToLeft {

    private static final int FIRST_CHARACTER = 0x590;

    private RightToLeft() {
    }

    /**
     * Returns if the character is in one of the areas that Unicode only uses for these languages. Has to be fast for all other characters, because every character of every text goes through this in every frame.
     */
    private static boolean isInAreas(int codepoint) {
        if (codepoint < FIRST_CHARACTER) return false;
        return (codepoint <= 0x8FF) || ((codepoint >= 0xFB1D) && ((codepoint <= 0xFDFF) || ((codepoint >= 0xFE70) && (codepoint <= 0xFEFF)) || ((codepoint >= 0x10800) && (codepoint <= 0x10FFF)) || ((codepoint >= 0x1E800) && (codepoint <= 0x1EFFF))));
    }

    /**
     * Returns if the character is a letter, or anything else that always gets read from right to left. Digits don't count, because the ones of Arabic get read from left to right too.
     */
    static boolean isLetter(int codepoint) {
        if (!isInAreas(codepoint)) return false;
        byte direction = Character.getDirectionality(codepoint);
        return (direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT) || (direction == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC);
    }

    /**
     * Returns if the character is a mark for one of the letters, like a vowel point.
     */
    static boolean isMark(int codepoint) {
        return isInAreas(codepoint) && (Character.getDirectionality(codepoint) == Character.DIRECTIONALITY_NONSPACING_MARK);
    }

    /**
     * Returns if the character gets read in the same direction as the letters around it, like spaces and punctuation.
     */
    static boolean isNeutral(int codepoint) {
        return switch (Character.getDirectionality(codepoint)) {
            case Character.DIRECTIONALITY_WHITESPACE, Character.DIRECTIONALITY_SEGMENT_SEPARATOR, Character.DIRECTIONALITY_OTHER_NEUTRALS, Character.DIRECTIONALITY_COMMON_NUMBER_SEPARATOR,
                    Character.DIRECTIONALITY_EUROPEAN_NUMBER_SEPARATOR, Character.DIRECTIONALITY_BOUNDARY_NEUTRAL -> true;
            default -> false;
        };
    }

}
