package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.Random;

/**
 * Compares the self-guided filter with {@link RestorationReference}, for units of all sizes, with all sets of parameters and their most extreme weights.
 */
class SelfGuidedFilterTest {

    private static final int[][] CHROMA_SHIFTS = {{1, 1}, {1, 0}, {0, 0}};

    @Test
    void hasTheResultOfTheSpecificationWith8Bits() {
        compareWithReference(8);
    }

    @Test
    void hasTheResultOfTheSpecificationWith10Bits() {
        compareWithReference(10);
    }

    @Test
    void hasTheResultOfTheSpecificationWith12Bits() {
        compareWithReference(12);
    }

    private static void compareWithReference(int bitDepth) {
        LoopRestoration restoration = new LoopRestoration(bitDepth);
        // One object for all frames. New ones with 0, 1, 2... as seed would all start with nearly the same numbers, and no frame would be wide enough for two units
        Random random = new Random(bitDepth);
        for (int[] shifts : CHROMA_SHIFTS) {
            PixelFormat format = new PixelFormat(bitDepth, 3, shifts[0], shifts[1]);
            for (int i = 0; i < 8; i++) {
                filterRandomFrame(restoration, random, format, format + ", frame " + i);
            }
        }
    }

    /** Returns the number of changed pixels. */
    static int filterRandomFrame(@NotNull LoopRestoration restoration, @NotNull Random random, @NotNull PixelFormat format, @NotNull String name) {
        TestFrame test = new TestFrame(format, 1 + random.nextInt(random.nextBoolean() ? 60 : 420), 1 + random.nextInt(140));
        test.header.usesLr = true;
        for (int plane = 0; plane < format.numPlanes(); plane++) {
            test.header.frameRestorationType[plane] = Av1Constants.RESTORE_SGRPROJ;
            // Units are never smaller than the height of a stripe, so only chroma planes with half the height can have units of 32 pixels
            test.header.loopRestorationSize[plane] = (64 << random.nextInt(3)) >> format.shiftY(plane);
        }
        test.prepare();
        for (int plane = 0; plane < format.numPlanes(); plane++) {
            for (int unitRow = 0; unitRow < test.frame.restoration.unitRows(plane); unitRow++) {
                for (int unitColumn = 0; unitColumn < test.frame.restoration.unitColumns(plane); unitColumn++) {
                    if (random.nextInt(5) == 0) continue;
                    // The weights are between -96 and 31, and between -32 and 95
                    int xqd0 = (random.nextInt(3) == 0) ? (random.nextBoolean() ? -96 : 31) : (random.nextInt(128) - 96);
                    int xqd1 = (random.nextInt(3) == 0) ? (random.nextBoolean() ? -32 : 95) : (random.nextInt(128) - 32);
                    test.frame.restoration.setSelfGuided(plane, unitRow, unitColumn, random.nextInt(16), xqd0, xqd1);
                }
            }
        }
        // The rows around the stripes come from the frame before CDEF, so they need other pixels
        test.fill(random);
        int[][][] deblocked = new int[format.numPlanes()][][];
        for (int plane = 0; plane < format.numPlanes(); plane++) deblocked[plane] = test.read(plane);
        test.saveBoundaries();
        test.fill(random);
        int[][][] expected = new int[format.numPlanes()][][];
        for (int plane = 0; plane < format.numPlanes(); plane++) expected[plane] = RestorationReference.filter(test, plane, deblocked[plane]);
        test.filterStripes(random, stripe -> restoration.filterStripe(test.frame, stripe));
        int changed = 0;
        for (int plane = 0; plane < format.numPlanes(); plane++) {
            // The last unit of a row may write up to the next multiple of 32 pixels
            changed += test.check(plane, expected[plane], format.planeWidth(plane, test.header.frameWidth), format.planeHeight(plane, test.header.frameHeight), 31, name);
        }
        return changed;
    }

}
