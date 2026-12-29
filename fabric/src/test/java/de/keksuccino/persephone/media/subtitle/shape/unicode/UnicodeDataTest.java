package de.keksuccino.persephone.media.subtitle.shape.unicode;

import org.junit.jupiter.api.Test;
import java.text.Normalizer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UnicodeDataTest {

    @Test
    void knowsPropertiesOfCharacters() {
        assertEquals(CharacterData.CLASS_ABOVE, CharacterData.getCombiningClass(0x301));
        assertEquals(CharacterData.CLASS_BELOW, CharacterData.getCombiningClass(0x323));
        assertEquals(0, CharacterData.getCombiningClass('a'));
        // Shadda comes before the vowels in Arabic, and the dot of shin before dagesh in Hebrew
        assertTrue(CharacterData.getCombiningClass(0x651) < CharacterData.getCombiningClass(0x64E));
        assertTrue(CharacterData.getCombiningClass(0x5C1) < CharacterData.getCombiningClass(0x5BC));
        assertEquals(CharacterData.JOINS_BOTH, CharacterData.getJoiningType(0x628));
        assertEquals(CharacterData.JOINS_RIGHT, CharacterData.getJoiningType(0x627));
        assertEquals(CharacterData.JOINS_TRANSPARENT, CharacterData.getJoiningType(0x64E));
        assertEquals(CharacterData.JOINS_NEVER, CharacterData.getJoiningType('a'));
        // The start, the end and the outside of a long range, which has several entries in the table
        assertEquals(CharacterData.JOINS_BOTH, CharacterData.getJoiningType(0x1820));
        assertEquals(CharacterData.JOINS_BOTH, CharacterData.getJoiningType(0x1850));
        assertEquals(CharacterData.JOINS_BOTH, CharacterData.getJoiningType(0x1878));
        assertEquals(CharacterData.JOINS_NEVER, CharacterData.getJoiningType(0x1879));
        assertEquals(CharacterData.JOINS_ALAPH, CharacterData.getJoiningType(0x710));
        assertEquals(')', CharacterData.getMirrored('('));
        assertEquals('a', CharacterData.getMirrored('a'));
    }

    @Test
    void mirrorsInBothDirections() {
        for (int codepoint = 0; codepoint < 0x10000; codepoint++) {
            int mirrored = CharacterData.getMirrored(codepoint);
            if (mirrored == codepoint) continue;
            // Java can be older than the table
            assertTrue(Character.isMirrored(codepoint) || !Character.isDefined(codepoint));
            assertEquals(codepoint, CharacterData.getMirrored(mirrored));
        }
    }

    @Test
    void knowsPartsOfSyllables() {
        assertEquals(SyllabicData.CONSONANT, SyllabicData.getCategory(0x915));
        assertEquals(SyllabicData.VIRAMA, SyllabicData.getCategory(0x94D));
        assertEquals(SyllabicData.VOWEL_DEPENDENT, SyllabicData.getCategory(0x93F));
        assertEquals(SyllabicData.POSITION_LEFT, SyllabicData.getPosition(0x93F));
        assertEquals(SyllabicData.OTHER, SyllabicData.getCategory('a'));
        // Unicode only has a position for this Tibetan vowel sign that doesn't fit to the order of its marks
        assertEquals(SyllabicData.POSITION_TOP, SyllabicData.getPosition(0xF72));
        assertEquals(SyllabicData.POSITION_BOTTOM, SyllabicData.getUniversalPosition(0xF72));
        assertEquals(SyllabicData.VOWEL_DEPENDENT, SyllabicData.getUniversalCategory(0xF72));
        assertEquals(SyllabicData.VOWEL_DEPENDENT, SyllabicData.getUniversalCategory(0x93F));
        assertTrue(SyllabicData.isDiscouraged(0x905, 0x93E));
        assertFalse(SyllabicData.isDiscouraged(0x915, 0x93E));
    }

    @Test
    void splitsAndCombinesCharacters() {
        Compositions compositions = new Compositions();
        assertEquals((long) 'e' << 32 | 0x301, compositions.decompose(0xE9));
        assertEquals(0L, compositions.decompose('e'));
        // Only one step: the letter with the circumflex stays together
        assertEquals((long) 0xEA << 32 | 0x301, compositions.decompose(0x1EBF));
        // The ohm sign is the same character as omega
        assertEquals((long) 0x3A9 << 32, compositions.decompose(0x2126));
        assertEquals(0xE9, compositions.compose('e', 0x301));
        assertEquals(0, compositions.compose('e', 'e'));
        for (int codepoint = 0xC0; codepoint < 0x2000; codepoint++) {
            long parts = compositions.decompose(codepoint);
            if (parts == 0L) continue;
            String text = Character.toString((int) (parts >>> 32)) + (((int) parts == 0) ? "" : Character.toString((int) parts));
            String character = Character.toString(codepoint);
            assertEquals(Normalizer.normalize(character, Normalizer.Form.NFD), Normalizer.normalize(text, Normalizer.Form.NFD));
            boolean composed = (int) parts != 0 && Normalizer.normalize(character, Normalizer.Form.NFC).equals(character);
            if (composed) assertEquals(codepoint, compositions.compose((int) (parts >>> 32), (int) parts));
        }
    }

}
