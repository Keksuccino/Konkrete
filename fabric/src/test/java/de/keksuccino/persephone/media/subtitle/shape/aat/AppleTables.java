package de.keksuccino.persephone.media.subtitle.shape.aat;

import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.concat;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.ints;
import static de.keksuccino.persephone.media.subtitle.shape.TinyFont.shorts;

/**
 * Builds the tables of Apple for tests.
 */
final class AppleTables {

    static final int NOTHING = 0xFFFF;
    /** The coverage of subtables for horizontal and vertical text, together with their type. */
    static final int ALWAYS = 0x20000000;
    /** The first class that belongs to the font. The ones before it are the end of the text, glyphs without a class, deleted glyphs and the end of the line. */
    static final int FIRST_CLASS = 4;

    /**
     * A lookup table with one value per glyph, starting with glyph 1.
     */
    static byte[] values(int... values) {
        return concat(shorts(8, 1, values.length), shorts(values));
    }

    /**
     * A state table in the new format.
     *
     * @param classes See {@link #values(int...)}.
     * @param states For every state, the number of the entry for every class.
     * @param entries The next state, the flags, and what to do.
     * @param arrays The data behind it that the header points to.
     */
    static byte[] states(byte[] classes, int[][] states, int[][] entries, byte[]... arrays) {
        byte[] stateArray = new byte[0];
        for (int[] state : states) stateArray = concat(stateArray, shorts(state));
        byte[] entryArray = new byte[0];
        for (int[] entry : entries) entryArray = concat(entryArray, shorts(entry));
        int start = 16 + arrays.length * 4;
        byte[] header = ints(states[0].length, start, start + classes.length, start + classes.length + stateArray.length);
        byte[] data = concat(classes, stateArray, entryArray);
        for (byte[] array : arrays) {
            header = concat(header, ints(start + data.length));
            data = concat(data, array);
        }
        return concat(header, data);
    }

    /**
     * @param features The bits of the features that switch it on.
     */
    static byte[] subtable(int coverage, int features, byte[] data) {
        return concat(ints(12 + data.length, coverage, features), data);
    }

    /**
     * A <code>morx</code> table with one chain.
     *
     * @param defaults The features that are on.
     * @param settings Rows of a feature, its setting, the bits that it switches on, and the ones that it keeps.
     */
    static byte[] morx(int defaults, int[][] settings, byte[]... subtables) {
        byte[] features = new byte[0];
        for (int[] setting : settings) features = concat(features, shorts(setting[0], setting[1]), ints(setting[2], setting[3]));
        byte[] data = concat(features, concat(subtables));
        return concat(shorts(2, 0), ints(1, defaults, 16 + data.length, settings.length, subtables.length), data);
    }

    static byte[] kerx(byte[]... subtables) {
        return concat(shorts(2, 0), ints(subtables.length), concat(subtables));
    }

    private AppleTables() {
    }

}
