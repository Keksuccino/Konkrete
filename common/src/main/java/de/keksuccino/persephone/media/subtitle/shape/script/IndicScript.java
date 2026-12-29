package de.keksuccino.persephone.media.subtitle.shape.script;

/**
 * The differences between the scripts of India that the shaping rules know.
 *
 * @param virama The character that removes the vowel of a consonant.
 * @param rephPosition Where a reph goes, one of the positions of {@link IndicCharacters}. That's the letter ra at the start of a syllable, which moves on top of the consonant behind it.
 * @param reph How a reph is written.
 * @param subjoinsBeforeBase If consonants before the base can have their form below it, too.
 */
record IndicScript(int virama, int rephPosition, Reph reph, boolean subjoinsBeforeBase) {

    enum Reph {

        /** Ra and virama. */
        IMPLICIT,
        /** Ra, virama and a joiner. */
        EXPLICIT,
        /** A character of its own. */
        CHARACTER

    }

    static IndicScript of(Character.UnicodeScript script) {
        return switch (script) {
            case BENGALI -> new IndicScript(0x09CD, IndicCharacters.POSITION_AFTER_SUBJOINED, Reph.IMPLICIT, true);
            case GURMUKHI -> new IndicScript(0x0A4D, IndicCharacters.POSITION_BEFORE_SUBJOINED, Reph.IMPLICIT, true);
            case GUJARATI -> new IndicScript(0x0ACD, IndicCharacters.POSITION_BEFORE_POST, Reph.IMPLICIT, true);
            case ORIYA -> new IndicScript(0x0B4D, IndicCharacters.POSITION_AFTER_MAIN, Reph.IMPLICIT, true);
            case TAMIL -> new IndicScript(0x0BCD, IndicCharacters.POSITION_AFTER_POST, Reph.IMPLICIT, true);
            case TELUGU -> new IndicScript(0x0C4D, IndicCharacters.POSITION_AFTER_POST, Reph.EXPLICIT, false);
            case KANNADA -> new IndicScript(0x0CCD, IndicCharacters.POSITION_AFTER_POST, Reph.IMPLICIT, false);
            case MALAYALAM -> new IndicScript(0x0D4D, IndicCharacters.POSITION_AFTER_MAIN, Reph.CHARACTER, true);
            default -> new IndicScript(0x094D, IndicCharacters.POSITION_BEFORE_POST, Reph.IMPLICIT, true);
        };
    }

}
