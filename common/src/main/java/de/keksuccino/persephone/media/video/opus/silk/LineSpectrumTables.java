package de.keksuccino.persephone.media.video.opus.silk;

import de.keksuccino.persephone.media.video.opus.FrequencyTable;

/**
 * The tables of RFC 6716 for the normalized line spectral frequencies (sections 4.2.7.5.1 to 4.2.7.5.5). There is one set for narrowband and mediumband, and one for wideband. All of them are read-only.
 */
final class LineSpectrumTables {

    /** Table 14, for signals that aren't voiced and for voiced ones. */
    static final FrequencyTable[] STAGE_1_NARROW = FrequencyTable.arrayOf(new int[][] {
            {44, 34, 30, 19, 21, 12, 11, 3, 3, 2, 16, 2, 2, 1, 5, 2, 1, 3, 3, 1, 1, 2, 2, 2, 3, 1, 9, 9, 2, 7, 2, 1},
            {1, 10, 1, 8, 3, 8, 8, 14, 13, 14, 1, 14, 12, 13, 11, 11, 12, 11, 10, 10, 11, 8, 9, 8, 7, 8, 1, 1, 6, 1, 6, 5}
    });
    static final FrequencyTable[] STAGE_1_WIDE = FrequencyTable.arrayOf(new int[][] {
            {31, 21, 3, 17, 1, 8, 17, 4, 1, 18, 16, 4, 2, 3, 1, 10, 1, 3, 16, 11, 16, 2, 2, 3, 2, 11, 1, 4, 9, 8, 7, 3},
            {1, 4, 16, 5, 18, 11, 5, 14, 15, 1, 3, 12, 13, 14, 14, 6, 14, 12, 2, 6, 1, 12, 12, 11, 10, 3, 10, 5, 1, 1, 1, 3}
    });

    /** Table 15, codebooks a to h. */
    static final FrequencyTable[] STAGE_2_NARROW = FrequencyTable.arrayOf(new int[][] {
            {1, 1, 1, 15, 224, 11, 1, 1, 1},
            {1, 1, 2, 34, 183, 32, 1, 1, 1},
            {1, 1, 4, 42, 149, 55, 2, 1, 1},
            {1, 1, 8, 52, 123, 61, 8, 1, 1},
            {1, 3, 16, 53, 101, 74, 6, 1, 1},
            {1, 3, 17, 55, 90, 73, 15, 1, 1},
            {1, 7, 24, 53, 74, 67, 26, 3, 1},
            {1, 1, 18, 63, 78, 58, 30, 6, 1}
    });
    /** Table 16, codebooks i to p. */
    static final FrequencyTable[] STAGE_2_WIDE = FrequencyTable.arrayOf(new int[][] {
            {1, 1, 1, 9, 232, 9, 1, 1, 1},
            {1, 1, 2, 28, 186, 35, 1, 1, 1},
            {1, 1, 3, 42, 152, 53, 2, 1, 1},
            {1, 1, 10, 49, 126, 65, 2, 1, 1},
            {1, 4, 19, 48, 100, 77, 5, 1, 1},
            {1, 1, 14, 54, 100, 72, 12, 1, 1},
            {1, 1, 15, 61, 87, 61, 25, 4, 1},
            {1, 7, 21, 50, 77, 81, 17, 1, 1}
    });
    /** Table 19. */
    static final FrequencyTable STAGE_2_EXTENSION = FrequencyTable.of(156, 60, 24, 9, 4, 2, 1);

    /** Table 17: the codebook of table 15 for every coefficient, one row for every index of stage 1. */
    static final String[] STAGE_2_SELECTION_NARROW = {
            "aaaaaaaaaa",
            "bdbccbcbbb",
            "cbbbbbbbbb",
            "bccccbcbbb",
            "cddddccccc",
            "afddccccbb",
            "accccccccb",
            "cdgeeefeff",
            "ceffefegee",
            "ceehefeffe",
            "edddcdcccc",
            "bffgefefff",
            "chegffffff",
            "chfffffgfe",
            "ddfeefefee",
            "cddffeeeee",
            "ceegefefff",
            "cfegfffefe",
            "chefefefff",
            "cfeghgfgfe",
            "dghegffgef",
            "chgeeefeff",
            "effeggfgfe",
            "cffgfgegee",
            "efffdheffe",
            "cdeffgeffe",
            "cdcddecddd",
            "bbcccccdcc",
            "effgggfgef",
            "dffeeeeddc",
            "cfdhffeefe",
            "eefefgfgfe"
    };
    /** Table 18: the codebook of table 16 for every coefficient, one row for every index of stage 1. */
    static final String[] STAGE_2_SELECTION_WIDE = {
            "iiiiiiiiiiiiiiii",
            "klllllkkkkkjjjil",
            "knnlpmmnknmnnmll",
            "ikjkkjjjjjiiiiij",
            "ionmompnmmmnnmml",
            "ilnnmllnllllllkm",
            "iiiiiiiiiiiiiiii",
            "ikolpknlmnnmllkl",
            "iokoomnmonmmnlll",
            "kjiiiiiiiiiiiiii",
            "ijiiiiiiiiiiiiij",
            "kklmnlllllllkkjl",
            "kkllmllllllllkjl",
            "lmmmommnlnmmnmlm",
            "iomnmpnkonpmmlnl",
            "ijijjjjjjjiiiiji",
            "jonpnmnlmnmmmllm",
            "jllmmllnkllnnnlm",
            "kllkkklkjkjkjjjm",
            "iklnllkkkjjiiiii",
            "lmlnllkkjjjjjkkm",
            "kolppmnmnlnllkll",
            "klnoolnlmmllllkm",
            "jllmmmmlnnnljjjj",
            "knloompmmnlmmlll",
            "iojjiiiiiiiiiiii",
            "ioolnknnlmmppmmm",
            "llplnmlllkklllkl",
            "iijiiikjkjjkkkjj",
            "ilknllklkjiijiij",
            "lnnmpnllklkkjiji",
            "klnlmlllkjkomiii"
    };

    /** Table 20 (Q8), lists A and B. */
    static final int[][] PREDICTION_WEIGHTS_NARROW = {
            {179, 138, 140, 148, 151, 149, 153, 151, 163},
            {116, 67, 82, 59, 92, 72, 100, 89, 92}
    };
    /** Table 20 (Q8), lists C and D. */
    static final int[][] PREDICTION_WEIGHTS_WIDE = {
            {175, 148, 160, 176, 178, 173, 174, 164, 177, 174, 196, 182, 198, 192, 182},
            {68, 62, 66, 60, 72, 117, 85, 90, 118, 136, 151, 142, 160, 142, 155}
    };
    /** Table 21: the list of table 20 for every coefficient, one row for every index of stage 1. */
    static final String[] PREDICTION_SELECTION_NARROW = {
            "ABAAAAAAA",
            "BAAAAAAAA",
            "AAAAAAAAA",
            "BBBAAAABA",
            "ABAAAAAAA",
            "ABAAAAAAA",
            "BABBAAABA",
            "ABBAABBAA",
            "AABBABABB",
            "AABBAABBB",
            "AAAAAAAAA",
            "ABABBBBBA",
            "ABABBBBBA",
            "ABBBBBBBA",
            "BABBABBBB",
            "ABBBBBABA",
            "AABBABABA",
            "AABBBABBB",
            "ABBAABBBA",
            "AAABBBABA",
            "ABBAABABA",
            "ABBAAABBA",
            "AAAAABBBB",
            "AABBAAABB",
            "AAABABBBB",
            "ABBBBBBBA",
            "AAAAAAAAA",
            "AAAAAAAAA",
            "AABABBABA",
            "BAABAAAAA",
            "AAABBABAB",
            "BABBABBBB"
    };
    /** Table 22: the list of table 20 for every coefficient, one row for every index of stage 1. */
    static final String[] PREDICTION_SELECTION_WIDE = {
            "CCCCCCCCCCCCCCD",
            "CCCCCCCCCCCCCCC",
            "CCDCCDDDCDDDDCC",
            "CCCCCCCCCCCCDCC",
            "CDDCDCDDCDDDDDC",
            "CCDCCCCCCCCCCCC",
            "DCCCCCCCCCCDCDC",
            "CDDCCCDCDDDCDCD",
            "CDCDDCDCDCDDDDD",
            "CCCCCCCCCCCCCCD",
            "CDCCCCCCCCCCCCC",
            "CCDCDDDDDDDCDCC",
            "CCDCCDCDCDCCDCC",
            "CCCCDDCDCDDDDCC",
            "CDCCCDDCDDDCDDD",
            "CCDDCCCCCCCCDDC",
            "CDDCDCDDDDDCDCC",
            "CCDCCCCDCCDDDCC",
            "CCCCCCCCCCCCCCD",
            "CCCCCCCCCCCCDCC",
            "CCCCCCCCCCCCCCC",
            "CDCDCDDCDCDCDDC",
            "CCDDDDCDDCCDDCC",
            "CDDCDCDCDCCCCDC",
            "CCCDDCDCDDDDDDD",
            "CCCCCCCCCCCCCCD",
            "CDDCCCDDCCDDDDD",
            "CCCCCDCDDDDCDDD",
            "CCCCCCCCCCCCCCD",
            "CCCCCCCCCCCCCCD",
            "DCCCCCCCCCCDCCC",
            "CCDCCDDDCCDCCDC"
    };

    /** Table 23 (Q8). */
    static final int[][] CODEBOOK_NARROW = {
            {12, 35, 60, 83, 108, 132, 157, 180, 206, 228},
            {15, 32, 55, 77, 101, 125, 151, 175, 201, 225},
            {19, 42, 66, 89, 114, 137, 162, 184, 209, 230},
            {12, 25, 50, 72, 97, 120, 147, 172, 200, 223},
            {26, 44, 69, 90, 114, 135, 159, 180, 205, 225},
            {13, 22, 53, 80, 106, 130, 156, 180, 205, 228},
            {15, 25, 44, 64, 90, 115, 142, 168, 196, 222},
            {19, 24, 62, 82, 100, 120, 145, 168, 190, 214},
            {22, 31, 50, 79, 103, 120, 151, 170, 203, 227},
            {21, 29, 45, 65, 106, 124, 150, 171, 196, 224},
            {30, 49, 75, 97, 121, 142, 165, 186, 209, 229},
            {19, 25, 52, 70, 93, 116, 143, 166, 192, 219},
            {26, 34, 62, 75, 97, 118, 145, 167, 194, 217},
            {25, 33, 56, 70, 91, 113, 143, 165, 196, 223},
            {21, 34, 51, 72, 97, 117, 145, 171, 196, 222},
            {20, 29, 50, 67, 90, 117, 144, 168, 197, 221},
            {22, 31, 48, 66, 95, 117, 146, 168, 196, 222},
            {24, 33, 51, 77, 116, 134, 158, 180, 200, 224},
            {21, 28, 70, 87, 106, 124, 149, 170, 194, 217},
            {26, 33, 53, 64, 83, 117, 152, 173, 204, 225},
            {27, 34, 65, 95, 108, 129, 155, 174, 210, 225},
            {20, 26, 72, 99, 113, 131, 154, 176, 200, 219},
            {34, 43, 61, 78, 93, 114, 155, 177, 205, 229},
            {23, 29, 54, 97, 124, 138, 163, 179, 209, 229},
            {30, 38, 56, 89, 118, 129, 158, 178, 200, 231},
            {21, 29, 49, 63, 85, 111, 142, 163, 193, 222},
            {27, 48, 77, 103, 133, 158, 179, 196, 215, 232},
            {29, 47, 74, 99, 124, 151, 176, 198, 220, 237},
            {33, 42, 61, 76, 93, 121, 155, 174, 207, 225},
            {29, 53, 87, 112, 136, 154, 170, 188, 208, 227},
            {24, 30, 52, 84, 131, 150, 166, 186, 203, 229},
            {37, 48, 64, 84, 104, 118, 156, 177, 201, 230}
    };
    /** Table 24 (Q8). */
    static final int[][] CODEBOOK_WIDE = {
            {7, 23, 38, 54, 69, 85, 100, 116, 131, 147, 162, 178, 193, 208, 223, 239},
            {13, 25, 41, 55, 69, 83, 98, 112, 127, 142, 157, 171, 187, 203, 220, 236},
            {15, 21, 34, 51, 61, 78, 92, 106, 126, 136, 152, 167, 185, 205, 225, 240},
            {10, 21, 36, 50, 63, 79, 95, 110, 126, 141, 157, 173, 189, 205, 221, 237},
            {17, 20, 37, 51, 59, 78, 89, 107, 123, 134, 150, 164, 184, 205, 224, 240},
            {10, 15, 32, 51, 67, 81, 96, 112, 129, 142, 158, 173, 189, 204, 220, 236},
            {8, 21, 37, 51, 65, 79, 98, 113, 126, 138, 155, 168, 179, 192, 209, 218},
            {12, 15, 34, 55, 63, 78, 87, 108, 118, 131, 148, 167, 185, 203, 219, 236},
            {16, 19, 32, 36, 56, 79, 91, 108, 118, 136, 154, 171, 186, 204, 220, 237},
            {11, 28, 43, 58, 74, 89, 105, 120, 135, 150, 165, 180, 196, 211, 226, 241},
            {6, 16, 33, 46, 60, 75, 92, 107, 123, 137, 156, 169, 185, 199, 214, 225},
            {11, 19, 30, 44, 57, 74, 89, 105, 121, 135, 152, 169, 186, 202, 218, 234},
            {12, 19, 29, 46, 57, 71, 88, 100, 120, 132, 148, 165, 182, 199, 216, 233},
            {17, 23, 35, 46, 56, 77, 92, 106, 123, 134, 152, 167, 185, 204, 222, 237},
            {14, 17, 45, 53, 63, 75, 89, 107, 115, 132, 151, 171, 188, 206, 221, 240},
            {9, 16, 29, 40, 56, 71, 88, 103, 119, 137, 154, 171, 189, 205, 222, 237},
            {16, 19, 36, 48, 57, 76, 87, 105, 118, 132, 150, 167, 185, 202, 218, 236},
            {12, 17, 29, 54, 71, 81, 94, 104, 126, 136, 149, 164, 182, 201, 221, 237},
            {15, 28, 47, 62, 79, 97, 115, 129, 142, 155, 168, 180, 194, 208, 223, 238},
            {8, 14, 30, 45, 62, 78, 94, 111, 127, 143, 159, 175, 192, 207, 223, 239},
            {17, 30, 49, 62, 79, 92, 107, 119, 132, 145, 160, 174, 190, 204, 220, 235},
            {14, 19, 36, 45, 61, 76, 91, 108, 121, 138, 154, 172, 189, 205, 222, 238},
            {12, 18, 31, 45, 60, 76, 91, 107, 123, 138, 154, 171, 187, 204, 221, 236},
            {13, 17, 31, 43, 53, 70, 83, 103, 114, 131, 149, 167, 185, 203, 220, 237},
            {17, 22, 35, 42, 58, 78, 93, 110, 125, 139, 155, 170, 188, 206, 224, 240},
            {8, 15, 34, 50, 67, 83, 99, 115, 131, 146, 162, 178, 193, 209, 224, 239},
            {13, 16, 41, 66, 73, 86, 95, 111, 128, 137, 150, 163, 183, 206, 225, 241},
            {17, 25, 37, 52, 63, 75, 92, 102, 119, 132, 144, 160, 175, 191, 212, 231},
            {19, 31, 49, 65, 83, 100, 117, 133, 147, 161, 174, 187, 200, 213, 227, 242},
            {18, 31, 52, 68, 88, 103, 117, 126, 138, 149, 163, 177, 192, 207, 223, 239},
            {16, 29, 47, 61, 76, 90, 106, 119, 133, 147, 161, 176, 193, 209, 224, 240},
            {15, 21, 35, 50, 61, 73, 86, 97, 110, 119, 129, 141, 175, 198, 218, 237}
    };

    /** Table 25 (Q15). */
    static final int[] MIN_SPACING_NARROW = {250, 3, 6, 3, 3, 3, 4, 3, 3, 3, 461};
    static final int[] MIN_SPACING_WIDE = {100, 3, 40, 3, 3, 3, 5, 14, 14, 10, 11, 3, 8, 9, 7, 3, 347};

    /** Table 26. */
    static final FrequencyTable INTERPOLATION_FACTOR = FrequencyTable.of(13, 22, 29, 11, 181);

    private LineSpectrumTables() {
    }

}
