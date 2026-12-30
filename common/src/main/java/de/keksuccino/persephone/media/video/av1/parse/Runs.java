package de.keksuccino.persephone.media.video.av1.parse;

import java.util.Arrays;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;
import static de.keksuccino.persephone.media.util.ByteAccess.SHORTS;

/**
 * Fills short runs of an array with the same value.<br>
 * Every block stores lots of values for the blocks after it, once per 4 pixels along its edges. So nearly all runs have a length of 1, 2, 4, 8 or 16. For them, everything gets written with one or two
 * stores. A loop would need more time for finding its end than for the stores, because the length changes with every block, and the processor can't predict when it ends. All other lengths work
 * too, they are only slower. They are only needed at the edges of the frame and for the largest blocks.
 */
final class Runs {

    /** Repeats the lowest byte of a number in all 8 bytes when it gets multiplied with it. */
    private static final long REPEAT = 0x0101010101010101L;

    private Runs() {
    }

    /**
     * @param value Only the lowest 8 bits count.
     */
    static void fill(byte[] array, int start, int length, int value) {
        long repeated = (value & 0xFF) * REPEAT;
        switch (length) {
            case 1 -> array[start] = (byte) value;
            case 2 -> SHORTS.set(array, start, (short) repeated);
            case 4 -> INTS.set(array, start, (int) repeated);
            case 8 -> LONGS.set(array, start, repeated);
            case 16 -> {
                LONGS.set(array, start, repeated);
                LONGS.set(array, start + 8, repeated);
            }
            default -> Arrays.fill(array, start, start + length, (byte) value);
        }
    }

    static void fill(int[] array, int start, int length, int value) {
        switch (length) {
            case 1 -> array[start] = value;
            case 2 -> {
                array[start] = value;
                array[start + 1] = value;
            }
            case 4 -> {
                array[start] = value;
                array[start + 1] = value;
                array[start + 2] = value;
                array[start + 3] = value;
            }
            default -> Arrays.fill(array, start, start + length, value);
        }
    }

    /**
     * Fills a rectangle of an array that has several rows.
     *
     * @param start Index of the first value of the first row.
     * @param stride Distance between two rows of the array.
     * @param value Only the lowest 8 bits count.
     */
    static void fillRows(byte[] array, int start, int stride, int width, int height, int value) {
        long repeated = (value & 0xFF) * REPEAT;
        int end = start + (height * stride);
        // One loop per width, so the width gets looked at only once
        switch (width) {
            case 1 -> {
                for (int i = start; i < end; i += stride) {
                    array[i] = (byte) value;
                }
            }
            case 2 -> {
                for (int i = start; i < end; i += stride) {
                    SHORTS.set(array, i, (short) repeated);
                }
            }
            case 4 -> {
                for (int i = start; i < end; i += stride) {
                    INTS.set(array, i, (int) repeated);
                }
            }
            case 8 -> {
                for (int i = start; i < end; i += stride) {
                    LONGS.set(array, i, repeated);
                }
            }
            default -> {
                for (int i = start; i < end; i += stride) {
                    Arrays.fill(array, i, i + width, (byte) value);
                }
            }
        }
    }

}
