package de.keksuccino.persephone.media.video.opus.silk;

import de.keksuccino.persephone.media.video.opus.FrequencyTable;

/**
 * The tables of RFC 6716 for the parameters of a frame, except for the ones of the line spectrum ({@link LineSpectrumTables}) and the excitation ({@link ExcitationTables}). All of them are read-only.
 */
final class FrameTables {

    /** Table 4, for Opus frames with 2 and 3 SILK frames. */
    static final FrequencyTable[] REDUNDANCY_FLAGS = FrequencyTable.arrayOf(new int[][] {
            {0, 53, 53, 150},
            {0, 41, 20, 29, 41, 15, 28, 82}
    });

    /** Table 9, for inactive and active frames. */
    static final FrequencyTable[] FRAME_TYPE = FrequencyTable.arrayOf(new int[][] {
            {26, 230, 0, 0, 0, 0},
            {0, 0, 24, 74, 148, 10}
    });

    /** Table 11, for every signal type. */
    static final FrequencyTable[] GAIN_HIGH_BITS = FrequencyTable.arrayOf(new int[][] {
            {32, 112, 68, 29, 12, 1, 1, 1},
            {2, 17, 45, 60, 62, 47, 19, 4},
            {1, 3, 26, 71, 94, 50, 9, 2}
    });
    /** Table 12. */
    static final FrequencyTable GAIN_LOW_BITS = FrequencyTable.of(32, 32, 32, 32, 32, 32, 32, 32);
    /** Table 13. */
    static final FrequencyTable GAIN_DELTA = FrequencyTable.of(6, 5, 11, 31, 132, 21, 8, 4, 3, 2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1);

    /** Table 29. */
    static final FrequencyTable LAG_HIGH_PART = FrequencyTable.of(3, 3, 6, 11, 21, 30, 32, 19, 11, 10, 12, 13, 13, 12, 11, 9, 8, 7, 6, 4, 2, 2, 2, 1, 1, 1, 1, 1, 1, 1, 1, 1);
    /** Table 30. */
    static final FrequencyTable LAG_LOW_PART_NARROW = FrequencyTable.of(64, 64, 64, 64);
    static final FrequencyTable LAG_LOW_PART_MEDIUM = FrequencyTable.of(43, 42, 43, 43, 42, 43);
    static final FrequencyTable LAG_LOW_PART_WIDE = FrequencyTable.of(32, 32, 32, 32, 32, 32, 32, 32);
    /** Table 31. */
    static final FrequencyTable LAG_DELTA = FrequencyTable.of(46, 2, 2, 3, 4, 6, 10, 15, 26, 38, 30, 22, 15, 10, 7, 6, 4, 4, 2, 2, 2);

    /** Table 32. */
    static final FrequencyTable CONTOUR_NARROW_10_MS = FrequencyTable.of(143, 50, 63);
    static final FrequencyTable CONTOUR_NARROW_20_MS = FrequencyTable.of(68, 12, 21, 17, 19, 22, 30, 24, 17, 16, 10);
    static final FrequencyTable CONTOUR_10_MS = FrequencyTable.of(91, 46, 39, 19, 14, 12, 8, 7, 6, 5, 5, 4);
    static final FrequencyTable CONTOUR_20_MS = FrequencyTable.of(33, 22, 18, 16, 15, 14, 14, 13, 13, 10, 9, 9, 8, 6, 6, 6, 5, 4, 4, 4, 3, 3, 3, 2, 2, 2, 2, 2, 2, 2, 1, 1, 1, 1);

    /** Table 33. */
    static final byte[][] CONTOUR_OFFSETS_NARROW_10_MS = {
            {0, 0},
            {1, 0},
            {0, 1}
    };
    /** Table 34. */
    static final byte[][] CONTOUR_OFFSETS_NARROW_20_MS = {
            {0, 0, 0, 0},
            {2, 1, 0, -1},
            {-1, 0, 1, 2},
            {-1, 0, 0, 1},
            {-1, 0, 0, 0},
            {0, 0, 0, 1},
            {0, 0, 1, 1},
            {1, 1, 0, 0},
            {1, 0, 0, 0},
            {0, 0, 0, -1},
            {1, 0, 0, -1}
    };
    /** Table 35. */
    static final byte[][] CONTOUR_OFFSETS_10_MS = {
            {0, 0},
            {0, 1},
            {1, 0},
            {-1, 1},
            {1, -1},
            {-1, 2},
            {2, -1},
            {-2, 2},
            {2, -2},
            {-2, 3},
            {3, -2},
            {-3, 3}
    };
    /** Table 36. */
    static final byte[][] CONTOUR_OFFSETS_20_MS = {
            {0, 0, 0, 0},
            {0, 0, 1, 1},
            {1, 1, 0, 0},
            {-1, 0, 0, 0},
            {0, 0, 0, 1},
            {1, 0, 0, 0},
            {-1, 0, 0, 1},
            {0, 0, 0, -1},
            {-1, 0, 1, 2},
            {1, 0, 0, -1},
            {-2, -1, 1, 2},
            {2, 1, 0, -1},
            {-2, 0, 0, 2},
            {-2, 0, 1, 3},
            {2, 1, -1, -2},
            {-3, -1, 1, 3},
            {2, 0, 0, -2},
            {3, 1, 0, -2},
            {-3, -1, 2, 4},
            {-4, -1, 1, 4},
            {3, 1, -1, -3},
            {-4, -1, 2, 5},
            {4, 2, -1, -3},
            {4, 1, -1, -4},
            {-5, -1, 2, 6},
            {5, 2, -1, -4},
            {-6, -2, 2, 6},
            {-5, -2, 2, 5},
            {6, 2, -1, -5},
            {-7, -2, 3, 8},
            {6, 2, -2, -6},
            {5, 2, -2, -5},
            {8, 3, -2, -7},
            {-9, -3, 3, 9}
    };

    /** Table 37. */
    static final FrequencyTable PERIODICITY = FrequencyTable.of(77, 80, 99);
    /** Table 38, for every periodicity. */
    static final FrequencyTable[] LTP_FILTER = FrequencyTable.arrayOf(new int[][] {
            {185, 15, 13, 13, 9, 9, 6, 6},
            {57, 34, 21, 20, 15, 13, 12, 13, 10, 10, 9, 10, 9, 8, 7, 8},
            {15, 16, 14, 12, 12, 12, 11, 11, 11, 10, 9, 9, 9, 9, 8, 8, 8, 8, 7, 7, 6, 6, 5, 4, 5, 4, 4, 4, 3, 4, 3, 2}
    });
    /** Tables 39 to 41, for every periodicity: the filters with 5 taps each (Q7). */
    static final byte[][][] LTP_FILTER_TAPS = {
            {
                    {4, 6, 24, 7, 5},
                    {0, 0, 2, 0, 0},
                    {12, 28, 41, 13, -4},
                    {-9, 15, 42, 25, 14},
                    {1, -2, 62, 41, -9},
                    {-10, 37, 65, -4, 3},
                    {-6, 4, 66, 7, -8},
                    {16, 14, 38, -3, 33}
            },
            {
                    {13, 22, 39, 23, 12},
                    {-1, 36, 64, 27, -6},
                    {-7, 10, 55, 43, 17},
                    {1, 1, 8, 1, 1},
                    {6, -11, 74, 53, -9},
                    {-12, 55, 76, -12, 8},
                    {-3, 3, 93, 27, -4},
                    {26, 39, 59, 3, -8},
                    {2, 0, 77, 11, 9},
                    {-8, 22, 44, -6, 7},
                    {40, 9, 26, 3, 9},
                    {-7, 20, 101, -7, 4},
                    {3, -8, 42, 26, 0},
                    {-15, 33, 68, 2, 23},
                    {-2, 55, 46, -2, 15},
                    {3, -1, 21, 16, 41}
            },
            {
                    {-6, 27, 61, 39, 5},
                    {-11, 42, 88, 4, 1},
                    {-2, 60, 65, 6, -4},
                    {-1, -5, 73, 56, 1},
                    {-9, 19, 94, 29, -9},
                    {0, 12, 99, 6, 4},
                    {8, -19, 102, 46, -13},
                    {3, 2, 13, 3, 2},
                    {9, -21, 84, 72, -18},
                    {-11, 46, 104, -22, 8},
                    {18, 38, 48, 23, 0},
                    {-16, 70, 83, -21, 11},
                    {5, -11, 117, 22, -8},
                    {-6, 23, 117, -12, 3},
                    {3, -8, 95, 28, 4},
                    {-10, 15, 77, 60, -15},
                    {-1, 4, 124, 2, -4},
                    {3, 38, 84, 24, -25},
                    {2, 13, 42, 13, 31},
                    {21, -4, 56, 46, -1},
                    {-1, 35, 79, -13, 19},
                    {-7, 65, 88, -9, -14},
                    {20, 4, 81, 49, -29},
                    {20, 0, 75, 3, -17},
                    {5, -9, 44, 92, -8},
                    {1, -3, 22, 69, 31},
                    {-6, 95, 41, -12, 5},
                    {39, 67, 16, -4, 1},
                    {0, -6, 120, 55, -36},
                    {-13, 44, 122, 4, -24},
                    {81, 5, 11, 3, 7},
                    {2, 0, 9, 10, 88}
            }
    };
    /** Table 42. */
    static final FrequencyTable LTP_SCALE = FrequencyTable.of(128, 64, 64);
    /** The factors for the values of table 42 (Q14, section 4.2.7.6.3). */
    static final int[] LTP_SCALE_FACTORS = {15565, 12288, 8192};

    /** Table 43. */
    static final FrequencyTable SEED = FrequencyTable.of(64, 64, 64, 64);

    private FrameTables() {
    }

}
