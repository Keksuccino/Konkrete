package de.keksuccino.persephone.media.subtitle.shape.unicode;

import java.text.Normalizer;
import java.util.Arrays;

/**
 * Splits characters into a letter and a mark, and puts them together again (canonical decomposition and composition of UAX #15), one step at a time. Remembers the last results, because Java only offers
 * this for strings. Not thread-safe.
 */
public final class Compositions {

    private static final int CACHE_SIZE = 256;

    private final int[] decomposedKeys = new int[CACHE_SIZE];
    private final long[] decomposedValues = new long[CACHE_SIZE];
    private final long[] composedKeys = new long[CACHE_SIZE];
    private final int[] composedValues = new int[CACHE_SIZE];

    public Compositions() {
        // 0 is a valid character, so the empty entries need a key that doesn't exist
        Arrays.fill(this.decomposedKeys, -1);
        Arrays.fill(this.composedKeys, -1L);
    }

    /**
     * @return The first character in the upper 32 bits, and the second one in the lower ones, which is 0 if the character only stands for another one. 0 if there is no decomposition.
     */
    public long decompose(int codepoint) {
        // Nothing below has a decomposition
        if (codepoint < 0xC0) {
            return 0L;
        }
        int slot = codepoint & CACHE_SIZE - 1;
        if (this.decomposedKeys[slot] != codepoint) {
            this.decomposedValues[slot] = findDecomposition(codepoint);
            this.decomposedKeys[slot] = codepoint;
        }
        return this.decomposedValues[slot];
    }

    /**
     * @return The character that stands for both, or 0 if there is none.
     */
    public int compose(int first, int second) {
        // The first character that gets combined with something in front of it is the grave accent
        if (second < 0x300) {
            return 0;
        }
        long key = (long) first << 32 | second;
        int slot = first * 31 + second & CACHE_SIZE - 1;
        if (this.composedKeys[slot] != key) {
            this.composedValues[slot] = findComposition(first, second);
            this.composedKeys[slot] = key;
        }
        return this.composedValues[slot];
    }

    private static long findDecomposition(int codepoint) {
        if (codepoint >= Character.MIN_SURROGATE && codepoint <= Character.MAX_SURROGATE || !Character.isValidCodePoint(codepoint)) {
            return 0L;
        }
        String text = Character.toString(codepoint);
        String decomposed = Normalizer.normalize(text, Normalizer.Form.NFD);
        if (decomposed.equals(text)) {
            return 0L;
        }
        String composed = Normalizer.normalize(text, Normalizer.Form.NFC);
        if (!composed.equals(text) && composed.codePointCount(0, composed.length()) == 1) {
            return (long) composed.codePointAt(0) << 32;
        }
        int second = decomposed.codePointBefore(decomposed.length());
        String rest = decomposed.substring(0, decomposed.length() - Character.charCount(second));
        if (rest.isEmpty()) {
            return (long) second << 32;
        }
        String first = Normalizer.normalize(rest, Normalizer.Form.NFC);
        if (first.codePointCount(0, first.length()) != 1) {
            return findUncomposable(codepoint, second);
        }
        return (long) first.codePointAt(0) << 32 | second;
    }

    /**
     * The few characters with several marks where the letter with the first marks has a character of its own, but one that normal compositions avoid.
     */
    private static long findUncomposable(int codepoint, int second) {
        return switch (codepoint) {
            // The Hebrew shin with dagesh and one of its dots
            case 0xFB2C, 0xFB2D -> 0xFB49L << 32 | second;
            // Musical notes with flags
            case 0x1D160, 0x1D161, 0x1D162, 0x1D163, 0x1D164 -> 0x1D15FL << 32 | second;
            case 0x1D1BD, 0x1D1BE -> (long) (codepoint - 2) << 32 | second;
            case 0x1D1BF, 0x1D1C0 -> (long) (codepoint - 4) << 32 | second;
            default -> 0L;
        };
    }

    private static int findComposition(int first, int second) {
        if (!Character.isValidCodePoint(first) || first >= Character.MIN_SURROGATE && first <= Character.MAX_SURROGATE || second >= Character.MIN_SURROGATE && second <= Character.MAX_SURROGATE) {
            return 0;
        }
        String composed = Normalizer.normalize(new StringBuilder(4).appendCodePoint(first).appendCodePoint(second), Normalizer.Form.NFC);
        if (composed.codePointCount(0, composed.length()) != 1) {
            return 0;
        }
        // Java also takes pairs that only mean the same, for example with another character for the same mark
        int result = composed.codePointAt(0);
        return (findDecomposition(result) == ((long) first << 32 | second)) ? result : 0;
    }

}
