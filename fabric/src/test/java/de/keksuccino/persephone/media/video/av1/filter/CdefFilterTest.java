package de.keksuccino.persephone.media.video.av1.filter;

import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Compares CDEF with {@link CdefReference}. Blocks take different ways through the filter, depending on their contrast, their strengths, the damping and their neighbors, and all of them need the same result.
 */
class CdefFilterTest {

    /** Every format that AV1 has, except for the ones that only differ in the number of planes. */
    private static final int[][] CHROMA_SHIFTS = {{1, 1}, {1, 0}, {0, 0}};
    private static final int[] SECONDARY_STRENGTHS = {0, 1, 2, 4};

    @Test
    void allWaysHaveTheResultOfTheSpecificationWith8Bits() {
        compareWithReference(8, 10);
    }

    @Test
    void allWaysHaveTheResultOfTheSpecificationWith10Bits() {
        compareWithReference(10, 14);
    }

    @Test
    void allWaysHaveTheResultOfTheSpecificationWith12Bits() {
        compareWithReference(12, 8);
    }

    private static void compareWithReference(int bitDepth, int frames) {
        // One object for all frames. New ones with 0, 1, 2... as seed would all start with nearly the same numbers, so all frames would have a similar size
        Random random = new Random(bitDepth);
        for (int[] shifts : CHROMA_SHIFTS) {
            CdefFilter filter = new CdefFilter(bitDepth);
            PixelFormat format = new PixelFormat(bitDepth, 3, shifts[0], shifts[1]);
            for (int i = 0; i < frames; i++) {
                filterRandomFrame(filter, random, format, format + ", frame " + i);
            }
        }
    }

    /** Fills a frame with random blocks, filters it and compares it with the reference. */
    static int filterRandomFrame(@NotNull CdefFilter filter, @NotNull Random random, @NotNull PixelFormat format, @NotNull String name) {
        // Runs of blocks need some width before they get filtered together
        TestFrame test = new TestFrame(format, 8 + random.nextInt(random.nextBoolean() ? 60 : 300), 8 + random.nextInt(140));
        FrameHeader header = test.header;
        header.cdefDamping = 3 + random.nextInt(4);
        header.cdefBits = random.nextInt(3);
        int maxPrimary = random.nextBoolean() ? 15 : random.nextInt(6);
        for (int i = 0; i < (1 << header.cdefBits); i++) {
            header.cdefYPriStrength[i] = (random.nextInt(3) == 0) ? 0 : random.nextInt(maxPrimary + 1);
            header.cdefYSecStrength[i] = SECONDARY_STRENGTHS[random.nextInt(4)];
            // The header of monochrome video doesn't have them
            if (format.numPlanes() == 1) continue;
            header.cdefUvPriStrength[i] = (random.nextInt(3) == 0) ? 0 : random.nextInt(maxPrimary + 1);
            header.cdefUvSecStrength[i] = SECONDARY_STRENGTHS[random.nextInt(4)];
        }
        test.prepare();
        int codedPercent = random.nextBoolean() ? 100 : random.nextInt(101);
        for (int miRow = 0; miRow < header.miRows; miRow += 2) {
            for (int miCol = 0; miCol < header.miCols; miCol += 2) {
                if ((((miRow | miCol) & 15) == 0) && (random.nextInt(8) != 0)) test.frame.cdef.setIndex(miRow, miCol, random.nextInt(1 << header.cdefBits));
                if (random.nextInt(100) < codedPercent) test.frame.cdef.markCoded(miRow, miCol, 2, 2);
            }
        }
        test.fill(random);
        return filterFrame(filter, test, random, name);
    }

    /** Returns the number of changed pixels. */
    private static int filterFrame(CdefFilter filter, TestFrame test, Random random, String name) {
        int[][][] expected = CdefReference.filter(test);
        test.saveBoundaries();
        test.filterStripes(random, stripe -> filter.filterStripe(test.frame, stripe));
        int changed = 0;
        for (int plane = 0; plane < test.format.numPlanes(); plane++) {
            changed += test.check(plane, expected[plane], test.codedWidth(plane), test.codedHeight(plane), 0, name);
        }
        return changed;
    }

    /** Every combination of strengths once, for smooth areas with steps between them. Smooth blocks take other ways through the filter than noisy ones. */
    @Test
    void allStrengthsHaveTheResultOfTheSpecification() {
        for (int bitDepth = 8; bitDepth <= 12; bitDepth += 2) {
            CdefFilter filter = new CdefFilter(bitDepth);
            for (int first = 0; first < 64; first += 8) {
                int[] primary = new int[8];
                int[] secondary = new int[8];
                for (int i = 0; i < 8; i++) {
                    primary[i] = (first + i) & 15;
                    secondary[i] = SECONDARY_STRENGTHS[first >> 4];
                }
                filterSmoothFrame(filter, bitDepth, primary, secondary, 3 + ((first >> 3) & 3), first);
            }
        }
    }

    /** Runs of blocks without a primary strength use values of the row of blocks above them. That must not happen if it has another strength. */
    @Test
    void runsOfBlocksDoNotMixTheirStrengths() {
        for (int bitDepth = 8; bitDepth <= 12; bitDepth += 2) {
            CdefFilter filter = new CdefFilter(bitDepth);
            for (int damping = 3; damping <= 6; damping++) {
                filterSmoothFrame(filter, bitDepth, new int[8], new int[]{1, 2, 4, 1, 2, 4, 1, 2}, damping, damping);
            }
        }
    }

    /**
     * Filters a frame with 8 blocks of 64x64 pixels, and different strengths for each of them. The frame has nearly the same pixels in every 8 rows, and large steps between some of these areas. So many blocks only have
     * large differences to the pixels above or below them.
     */
    private static void filterSmoothFrame(CdefFilter filter, int bitDepth, int[] primary, int[] secondary, int damping, int seed) {
        TestFrame test = new TestFrame(new PixelFormat(bitDepth, 3, 1, 1), 256, 128);
        FrameHeader header = test.header;
        header.cdefDamping = damping;
        header.cdefBits = 3;
        for (int i = 0; i < 8; i++) {
            header.cdefYPriStrength[i] = primary[i];
            header.cdefUvPriStrength[i] = primary[i];
            header.cdefYSecStrength[i] = secondary[i];
            header.cdefUvSecStrength[i] = secondary[i];
        }
        test.prepare();
        for (int i = 0; i < 8; i++) test.frame.cdef.setIndex((i >> 2) * 16, (i & 3) * 16, i);
        test.frame.cdef.markCoded(0, 0, header.miCols, header.miRows);
        Random random = new Random(seed);
        int amplitude = (2 + random.nextInt(6)) << (bitDepth - 8);
        for (int plane = 0; plane < 3; plane++) {
            int[] levels = random.ints(16, 0, test.format.maxValue() + 1).toArray();
            int blockRowShift = 3 - test.format.shiftY(plane);
            test.fill(plane, (x, y) -> levels[(y >> blockRowShift) & ((x < (test.codedWidth(0) >> 2)) ? 15 : 12)] + random.nextInt(amplitude));
        }
        filterFrame(filter, test, random, bitDepth + " bits, primary " + Arrays.toString(primary) + ", secondary " + Arrays.toString(secondary) + ", damping " + damping);
    }

    /**
     * Smooth areas with a few pixels that are black or white. So a block can have only small differences itself, but the largest possible ones to single pixels that its filter reads on any side.
     */
    @Test
    void smoothBlocksCanHaveExtremePixelsNextToThem() {
        for (int bitDepth = 8; bitDepth <= 12; bitDepth += 2) {
            CdefFilter filter = new CdefFilter(bitDepth);
            Random random = new Random(bitDepth);
            for (int i = 0; i < 36; i++) {
                int[] shifts = CHROMA_SHIFTS[i % 3];
                TestFrame test = new TestFrame(new PixelFormat(bitDepth, 3, shifts[0], shifts[1]), 256, 72);
                FrameHeader header = test.header;
                header.cdefDamping = 3 + (i & 3);
                header.cdefBits = 2;
                for (int j = 0; j < 4; j++) {
                    header.cdefYPriStrength[j] = random.nextInt(16);
                    header.cdefYSecStrength[j] = SECONDARY_STRENGTHS[random.nextInt(4)];
                    header.cdefUvPriStrength[j] = random.nextInt(16);
                    header.cdefUvSecStrength[j] = SECONDARY_STRENGTHS[random.nextInt(4)];
                }
                test.prepare();
                for (int j = 0; j < 8; j++) test.frame.cdef.setIndex((j >> 2) * 16, (j & 3) * 16, j & 3);
                test.frame.cdef.markCoded(0, 0, header.miCols, header.miRows);
                for (int plane = 0; plane < 3; plane++) {
                    int max = test.format.maxValue();
                    int amplitude = (1 + random.nextInt(4)) << random.nextInt(bitDepth - 7);
                    // Differences between black and white are only possible if most of the pixels are close to one of them
                    int level = random.nextInt(3) * ((max - amplitude) >> 1);
                    // The filter for smooth blocks doesn't use its result if a change is too large. With only a few different pixels, the changes are small, so its mistakes can't stay hidden that way.
                    int gap = 1 << random.nextInt(6);
                    test.fill(plane, (x, y) -> (random.nextInt(400) == 0) ? (random.nextInt(2) * max) : (level + ((random.nextInt(gap) == 0) ? random.nextInt(amplitude + 1) : 0)));
                }
                filterFrame(filter, test, random, test.format + ", frame " + i);
            }
        }
    }

    @Test
    void monochromeVideoHasNoChroma() {
        for (int bitDepth = 8; bitDepth <= 12; bitDepth += 2) {
            CdefFilter filter = new CdefFilter(bitDepth);
            Random random = new Random(bitDepth);
            for (int i = 0; i < 6; i++) {
                filterRandomFrame(filter, random, new PixelFormat(bitDepth, 1, 1, 1), "monochrome with " + bitDepth + " bits, frame " + i);
            }
        }
    }

    /**
     * The primary strength of a block without a clear direction gets lower. With more than 8 bits, strength 1 stays above 0 then, because it first gets multiplied by 4 or 16.
     */
    @Test
    void lowStrengthsStillFilterBlocksWithoutADirectionIfPixelsHaveMoreBits() {
        for (int bitDepth = 8; bitDepth <= 12; bitDepth += 2) {
            TestFrame test = new TestFrame(new PixelFormat(bitDepth, 3, 1, 1), 64, 64);
            test.header.cdefDamping = 3;
            test.header.cdefYPriStrength[0] = 1;
            test.prepare();
            test.frame.cdef.setIndex(0, 0, 0);
            test.frame.cdef.markCoded(0, 0, 16, 16);
            Random random = new Random(1);
            int amplitude = 8 << (bitDepth - 8);
            test.fill(0, (x, y) -> (test.format.maxValue() / 2) + random.nextInt(amplitude));
            int changed = filterFrame(new CdefFilter(bitDepth), test, random, bitDepth + " bits");
            assertTrue((changed != 0) == (bitDepth > 8), bitDepth + " bits: " + changed + " pixels changed");
        }
    }

    /** Another stripe can fail with an exception at any time. Its blocks must not show up in the next one. */
    @Test
    void aFailedStripeDoesNotChangeTheNextOne() {
        for (int bitDepth = 8; bitDepth <= 12; bitDepth += 2) {
            CdefFilter filter = new CdefFilter(bitDepth);
            PixelFormat format = new PixelFormat(bitDepth, 3, 1, 1);
            Random random = new Random(bitDepth);
            for (int i = 0; i < 4; i++) {
                TestFrame broken = new TestFrame(format, 200, 60);
                broken.header.cdefDamping = 6;
                broken.header.cdefBits = 1;
                broken.header.cdefYPriStrength[0] = 9;
                broken.header.cdefYSecStrength[0] = 2;
                // There is no such strength, so the filter fails after it already knows some blocks
                broken.header.cdefYPriStrength[1] = 1000;
                broken.header.cdefYSecStrength[1] = 2;
                broken.prepare();
                broken.fill(random);
                broken.frame.cdef.setIndex(0, 0, 0);
                broken.frame.cdef.setIndex(0, 16, 1);
                broken.frame.cdef.markCoded(0, 0, broken.header.miCols, broken.header.miRows);
                broken.saveBoundaries();
                assertThrows(IndexOutOfBoundsException.class, () -> filter.filterStripe(broken.frame, 0));
                filterRandomFrame(filter, random, format, bitDepth + " bits after a failed stripe, frame " + i);
            }
        }
    }

}
