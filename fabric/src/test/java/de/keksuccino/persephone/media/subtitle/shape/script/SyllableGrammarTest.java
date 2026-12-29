package de.keksuccino.persephone.media.subtitle.shape.script;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SyllableGrammarTest {

    private static final int A = 0;
    private static final int B = 1;
    private static final int C = 2;

    private static final SyllableGrammar GRAMMAR = new SyllableGrammar(new String[] {"a", "b", "c", null}, new String[] {
            "tail", "b* c?",
            "pair", "b c"
    }, new String[] {
            "a tail",
            "(a | c) pair pair* a",
            "c?"
    });

    /**
     * @return The number of the rule and the length of the match.
     */
    private static String match(int... categories) {
        int match = GRAMMAR.match(categories, 0, categories.length);
        return (match < 0) ? "-" : (match & 0x0F) + " " + (match >> 4);
    }

    @Test
    void findsLongestMatch() {
        assertEquals("0 1", match(A));
        assertEquals("0 4", match(A, B, B, C, C));
        assertEquals("0 3", match(A, B, C, B));
        assertEquals("1 4", match(A, B, C, A, B));
        assertEquals("1 6", match(C, B, C, B, C, A));
        assertEquals("2 1", match(C, B, C, B));
        assertEquals("-", match(B, A));
        assertEquals("-", match(3, A));
    }

    @Test
    void startsInTheMiddle() {
        int match = GRAMMAR.match(new int[] {B, B, A, B, B}, 2, 4);
        assertEquals(4, match >> 4);
        assertEquals(0, match & 0x0F);
    }

}
