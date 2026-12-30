package de.keksuccino.persephone.media.video.decoder.pixel;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.EnumSet;
import java.util.Random;
import java.util.Set;

import static de.keksuccino.persephone.media.util.ByteAccess.SHORTS;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Compares the deblocking filters for video with 10 and 12 bits with {@link DeblockReference}.
 */
class ShortDeblockFilterTest {

    private static final VarHandle BYTES = MethodHandles.arrayElementVarHandle(byte[].class);
    private static final Set<DeblockType> TYPES = EnumSet.complementOf(EnumSet.of(DeblockType.VP8_MACROBLOCK));
    private static final int ROUNDS = 3000;
    /** Pixels along the edge: up to 4 pieces, and some more on both sides that nothing may change. */
    private static final int LINES = 40;
    private static final int FIRST_LINE = 4;
    /** Pixels across the edge, with some more on both sides that nothing may change. */
    private static final int LINE_LENGTH = 24;
    private static final int EDGE = 12;

    @Test
    void filters10Bits() {
        for (DeblockType type : TYPES) compareWithReference(type, 10, ROUNDS, new Random(type.ordinal()));
    }

    @Test
    void filters12Bits() {
        for (DeblockType type : TYPES) compareWithReference(type, 12, ROUNDS, new Random(type.ordinal()));
    }

    static void compareWithReference(@NotNull DeblockType type, int bitDepth, int rounds, @NotNull Random random) {
        ShortDeblockFilter filter = new ShortDeblockFilter(bitDepth);
        DeblockReference reference = new DeblockReference(bitDepth);
        int changedLines = 0;
        for (int round = 0; round < rounds; round++) {
            int sharpness = Math.max(0, random.nextInt(12) - 4);
            int count = 1 + random.nextInt(4);
            int[] levels = {random.nextInt(random.nextBoolean() ? 64 : 12), 0};
            levels[1] = random.nextInt(3) == 0 ? random.nextInt(64) : levels[0];
            int[][] lines = new int[LINES][LINE_LENGTH];
            for (int line = 0; line < LINES; line++) {
                for (int i = 0; i < LINE_LENGTH; i++) lines[line][i] = random.nextInt(1 << bitDepth);
                // Similar lines next to each other are common, and some code only runs if nothing is special about any of them
                if (((line & 3) != 0) && (random.nextInt(4) != 0)) {
                    lines[line] = lines[line & ~3].clone();
                    if (random.nextBoolean()) changeOuterPixel(random, lines[line], bitDepth);
                } else createLine(random, lines[line], bitDepth, sharpness, levels[((line - FIRST_LINE) >> 2) & 1]);
            }
            boolean vertical = random.nextBoolean();
            byte[] pixels = write(lines, vertical);
            int stride = getStride(vertical);
            int first = DeblockLimits.getIndex(sharpness, levels[0]);
            int second = DeblockLimits.getIndex(sharpness, levels[1]);
            if (vertical) filter.filterColumns(pixels, (FIRST_LINE * stride) + (2 * EDGE), stride, count, type, first, second);
            else filter.filterRows(pixels, (EDGE * stride) + (2 * FIRST_LINE), stride, count, type, first, second);
            for (int i = 0; i < (8 * count); i++) {
                int level = levels[(i >> 2) & 1];
                if (level == 0) continue;
                int[] line = lines[FIRST_LINE + i];
                int[] before = new int[DeblockReference.LENGTH];
                System.arraycopy(line, EDGE - 8, before, 0, before.length);
                int limit = DeblockReference.getLimit(sharpness, level);
                int[] after = reference.filter(type, before, limit, (2 * (level + 2)) + limit, level >> 4);
                if (after != before) changedLines++;
                System.arraycopy(after, 0, line, EDGE - 8, after.length);
            }
            String name = type + ", " + bitDepth + " bits, vertical " + vertical + ", sharpness " + sharpness + ", levels " + levels[0] + " and " + levels[1] + ", round " + round;
            assertArrayEquals(write(lines, vertical), pixels, name);
        }
        assertTrue(changedLines > rounds);
    }

    private static int getStride(boolean vertical) {
        return 2 * (vertical ? LINE_LENGTH : LINES);
    }

    private static byte[] write(int[][] lines, boolean vertical) {
        int stride = getStride(vertical);
        byte[] pixels = new byte[2 * LINES * LINE_LENGTH];
        for (int line = 0; line < LINES; line++) {
            for (int i = 0; i < LINE_LENGTH; i++) SHORTS.set(pixels, vertical ? ((line * stride) + (2 * i)) : ((i * stride) + (2 * line)), (short) lines[line][i]);
        }
        return pixels;
    }

    /**
     * Creates pixels whose differences are close to the limits where the filters start to do something else: the limits of the level, of flat pixels and of the narrow filter, and the lowest and the highest pixel.
     */
    private static void createLine(Random random, int[] line, int bitDepth, int sharpness, int level) {
        int scale = 1 << (bitDepth - 8);
        int max = (1 << bitDepth) - 1;
        int limit = DeblockReference.getLimit(sharpness, level);
        int edgeLimit = ((2 * (level + 2)) + limit) * scale;
        int p0 = switch (random.nextInt(4)) {
            case 0 -> random.nextInt(4 * scale);
            case 1 -> max - random.nextInt(4 * scale);
            default -> random.nextInt(max + 1);
        };
        int step = switch (random.nextInt(5)) {
            case 0 -> 0;
            case 1 -> random.nextInt(max + 1);
            // Three steps are half of the range of a pixel here, where the filter value gets limited
            case 2 -> ((max + 1) / 6) + random.nextInt(9) - 4;
            case 3 -> (edgeLimit / 2) - random.nextInt(4);
            default -> random.nextInt(4 * scale);
        };
        line[EDGE - 1] = p0;
        line[EDGE] = clamp(random.nextBoolean() ? (p0 + step) : (p0 - step), max);
        for (int side = 0; side < 2; side++) {
            int position = EDGE - 1 + side;
            int direction = (side == 0) ? -1 : 1;
            int kind = random.nextInt(4);
            // The outer pixels can be different from the ones next to the edge
            int flatPixels = random.nextBoolean() ? 8 : (1 + random.nextInt(7));
            int sameSign = random.nextInt(3) - 1;
            for (int i = 1; i < 8; i++) {
                int previous = line[position + ((i - 1) * direction)];
                int value;
                if ((kind < 2) && (i < flatPixels)) value = line[position] + ((sameSign == 0) ? (random.nextInt((2 * scale) + 1) - scale) : (sameSign * scale));
                else if (kind == 3) value = random.nextBoolean() ? 0 : max;
                else value = previous + ((random.nextBoolean() ? 1 : -1) * ((limit * scale) + random.nextInt(4) - 2));
                line[position + (i * direction)] = clamp(value, max);
            }
        }
    }

    /**
     * Sets one of the 4 outer pixels of a side to a value that's still flat, or that's just not flat anymore. So the lines of a group often need different filters only because of a single pixel.
     */
    private static void changeOuterPixel(Random random, int[] line, int bitDepth) {
        boolean right = random.nextBoolean();
        int distance = 4 + random.nextInt(4);
        int scale = 1 << (bitDepth - 8);
        int value = line[right ? EDGE : (EDGE - 1)] + ((random.nextBoolean() ? 1 : -1) * (scale + random.nextInt(2)));
        line[right ? (EDGE + distance) : (EDGE - 1 - distance)] = clamp(value, (1 << bitDepth) - 1);
    }

    private static int clamp(int value, int max) {
        return Math.max(0, Math.min(max, value));
    }

    /**
     * Other threads already work on the rows behind the ones that a type can change. So writing them with their old values would be wrong too, and that only shows up if something changes them at the same time.
     */
    @Test
    void doesNotWriteRowsOfOtherThreads() throws InterruptedException {
        for (DeblockType type : TYPES) {
            int changedRows = switch (type) {
                case AV1_14 -> 6;
                case VP9_16 -> 7;
                case WIDE_8 -> 3;
                default -> 2;
            };
            byte[] pixels = new byte[32 * 64];
            ShortDeblockFilter filter = new ShortDeblockFilter(10);
            Thread other = new Thread(() -> {
                int limits = DeblockLimits.getIndex(0, 20);
                Random random = new Random(1);
                while (!Thread.currentThread().isInterrupted()) {
                    // A small step between flat pixels, or a larger one between pixels that aren't
                    for (int row = 16 - changedRows; row < (16 + changedRows); row++) {
                        for (int x = 0; x < 32; x++) pixels[(row * 64) + (2 * x)] = (byte) (100 + ((row < 16) ? 0 : 3) + ((x < 16) ? 0 : (random.nextInt(2) * 8)));
                    }
                    filter.filterRows(pixels, 16 * 64, 64, 4, type, limits, limits);
                }
            });
            int above = (15 - changedRows) * 64;
            int below = (16 + changedRows) * 64;
            other.start();
            int lost = 0;
            // Every pixel gets the number of the round, and still has to have it in the next round
            for (int round = 1; round < 3000; round++) {
                for (int x = 0; x < 64; x += 2) {
                    byte before = (byte) (100 + ((round - 1) & 3));
                    if ((round > 1) && (((byte) BYTES.getVolatile(pixels, above + x) != before) || ((byte) BYTES.getVolatile(pixels, below + x) != before))) lost++;
                    BYTES.setVolatile(pixels, above + x, (byte) (100 + (round & 3)));
                    BYTES.setVolatile(pixels, below + x, (byte) (100 + (round & 3)));
                }
            }
            other.interrupt();
            other.join();
            assertEquals(0, lost, type.name());
        }
    }

}
