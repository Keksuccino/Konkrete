package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;

/**
 * Brings pixels with 10 or 12 bits to the GPU. The natural texture format would have 16-bit integers from 0 to 1, but Vulkan doesn't guarantee that every GPU has it. 16-bit floats (half floats) work everywhere, also with
 * a linear filter. They have 10 bits behind the point, so between 1 and 2 there is exactly one number for each of the 1024 values of a 10-bit pixel, and all of them have the same distance:
 * {@code 1 + pixel / 1024}. That number has the bits {@code 0x3C00 | pixel}, so there is nearly nothing to calculate.<br>
 * With 12 bits, {@code (pixel - 2048) / 1024} is exact for all pixels. These numbers go from -2 to 2.
 */
final class HalfFloatPixels {

    /** The distance between two pixel values is one of this. */
    static final float SCALE = 1024.0F;
    /** Turns two 10-bit pixels in an int into half floats when it gets added to the int. */
    static final int PAIR_BIAS_10_BIT = 0x3C003C00;
    private static final int ONE = 0x3C00;
    /** {@link #ONE} for four pixels. */
    private static final long ONES = 0x3C003C003C003C00L;
    private static final int MIDDLE_12_BIT = 2048;
    /** The half floats of all 12-bit pixels. */
    private static final short[] TABLE_12_BIT = createTable();

    private HalfFloatPixels() {
    }

    private static short[] createTable() {
        short[] table = new short[2 * MIDDLE_12_BIT];
        for (int pixel = 0; pixel < table.length; pixel++) {
            int distance = Math.abs(pixel - MIDDLE_12_BIT);
            if (distance == 0) continue;
            // The number is distance / 1024. A float has the same bits as a half float, only more of them, and another zero point for the exponent
            int bits = Float.floatToRawIntBits(distance / SCALE);
            int halfFloat = (bits >> 13) - ((127 - 15) << 10);
            table[pixel] = (short) ((pixel < MIDDLE_12_BIT) ? (halfFloat | 0x8000) : halfFloat);
        }
        return table;
    }

    /**
     * The number that the shader reads for a pixel with the value 0.
     */
    static float getZero(int bitDepth) {
        return (bitDepth == 10) ? 1.0F : (-MIDDLE_12_BIT / SCALE);
    }

    /**
     * Copies the pixels of a row and turns them into half floats.
     *
     * @param bitDepth 10 or 12.
     * @param pixels In the format of {@link de.keksuccino.persephone.media.video.decoder.frame.VideoFrame}.
     * @param index Of the first byte.
     * @param count Number of pixels.
     */
    static void copyRow(int bitDepth, byte @NotNull [] pixels, int index, @NotNull ByteBuffer target, int position, int count) {
        int x = 0;
        if (bitDepth == 10) {
            for (; x <= (count - 4); x += 4) target.putLong(position + (2 * x), (long) ByteAccess.LONGS.get(pixels, index + (2 * x)) | ONES);
            for (; x < count; x++) target.putShort(position + (2 * x), (short) ((short) ByteAccess.SHORTS.get(pixels, index + (2 * x)) | ONE));
        } else {
            // Broken values can't happen, but reading behind the table would crash the player
            for (; x < count; x++) target.putShort(position + (2 * x), TABLE_12_BIT[(short) ByteAccess.SHORTS.get(pixels, index + (2 * x)) & 0xFFF]);
        }
    }

    /**
     * Turns 12-bit pixels into half floats.
     *
     * @param pixels Two pixels in every int, which get replaced.
     */
    static void convertPairs12Bit(int @NotNull [] pixels, int ints) {
        for (int i = 0; i < ints; i++) {
            int pair = pixels[i];
            pixels[i] = (TABLE_12_BIT[pair & 0xFFF] & 0xFFFF) | (TABLE_12_BIT[(pair >>> 16) & 0xFFF] << 16);
        }
    }

}
