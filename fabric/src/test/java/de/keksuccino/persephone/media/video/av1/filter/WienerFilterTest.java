package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Compares the Wiener filter with {@link RestorationReference}, for units of all sizes, with the most extreme taps and the pixels that make both of its passes as large and as small as possible.
 */
class WienerFilterTest {

    private static final int[][] CHROMA_SHIFTS = {{1, 1}, {1, 0}, {0, 0}};
    /** The lowest and the highest value of the three taps that a video has (Wiener_Taps_Min and Wiener_Taps_Max). */
    private static final int[][] TAP_LIMITS = {{-5, 10}, {-23, 8}, {-17, 46}};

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
        // One generator for all frames, because generators with similar seeds start with similar numbers. Most of the frames would have the same kind of size then
        Random random = new Random(bitDepth);
        int changed = 0;
        for (int[] shifts : CHROMA_SHIFTS) {
            for (int frame = 0; frame < 16; frame++) {
                PixelFormat format = new PixelFormat(bitDepth, 3, shifts[0], shifts[1]);
                changed += filterRandomFrame(restoration, random, format, format + ", frame " + frame);
            }
        }
        assertTrue(changed > 100_000);
    }

    /** Returns the number of changed pixels. */
    static int filterRandomFrame(@NotNull LoopRestoration restoration, @NotNull Random random, @NotNull PixelFormat format, @NotNull String name) {
        TestFrame test = new TestFrame(format, 1 + random.nextInt(random.nextBoolean() ? 60 : 420), 1 + random.nextInt(140));
        test.header.usesLr = true;
        for (int plane = 0; plane < format.numPlanes(); plane++) {
            test.header.frameRestorationType[plane] = Av1Constants.RESTORE_WIENER;
            test.header.loopRestorationSize[plane] = (64 << random.nextInt(3)) >> format.shiftY(plane);
        }
        test.prepare();
        for (int plane = 0; plane < format.numPlanes(); plane++) {
            for (int unitRow = 0; unitRow < test.frame.restoration.unitRows(plane); unitRow++) {
                for (int unitColumn = 0; unitColumn < test.frame.restoration.unitColumns(plane); unitColumn++) {
                    if (random.nextInt(8) == 0) continue;
                    int[] vertical = randomTaps(random, plane > 0);
                    int[] horizontal = randomTaps(random, plane > 0);
                    test.frame.restoration.setWiener(plane, unitRow, unitColumn, vertical[0], vertical[1], vertical[2], horizontal[0], horizontal[1], horizontal[2]);
                }
            }
        }
        boolean extreme = random.nextBoolean();
        int[][][] deblocked = new int[format.numPlanes()][][];
        fill(test, random, extreme);
        for (int plane = 0; plane < format.numPlanes(); plane++) deblocked[plane] = test.read(plane);
        test.saveBoundaries();
        // The rows around the stripes come from the frame before CDEF, so they normally have other pixels
        if (!extreme) test.fill(random);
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

    /** The three taps of one pass. Chroma planes never have the outermost one. */
    private static int[] randomTaps(Random random, boolean chroma) {
        int[] taps = new int[3];
        int kind = random.nextInt(4);
        for (int i = 0; i < 3; i++) {
            int[] limits = TAP_LIMITS[i];
            taps[i] = (kind < 2) ? limits[kind] : (limits[0] + random.nextInt(limits[1] - limits[0] + 1));
        }
        if (chroma) taps[0] = 0;
        if (kind == 2) {
            // The values between the passes only need the clamp if the negative taps add up to less than -32
            taps[0] = Math.min(taps[0], 0);
            taps[1] = TAP_LIMITS[1][0];
            taps[2] = -32 - random.nextInt(2) - taps[0] - taps[1];
        }
        return taps;
    }

    /**
     * @param extreme If all pixels are the lowest or the highest one, depending on the signs of the taps of the first unit. The pattern repeats after 7 pixels in both directions, so one of 49 neighbor pixels gets
     *                the largest or the smallest result that is possible.
     */
    private static void fill(TestFrame test, Random random, boolean extreme) {
        if (!extreme) {
            test.fill(random);
            return;
        }
        for (int plane = 0; plane < test.format.numPlanes(); plane++) {
            long unit = test.frame.restoration.get(plane, 0, 0);
            int[] vertical = RestorationReference.getFilter(unit, 0);
            int[] horizontal = RestorationReference.getFilter(unit, 3);
            boolean largest = random.nextBoolean();
            test.fill(plane, (x, y) -> (((horizontal[x % 7] > 0) == (vertical[y % 7] > 0)) == largest) ? test.format.maxValue() : 0);
        }
    }

}
