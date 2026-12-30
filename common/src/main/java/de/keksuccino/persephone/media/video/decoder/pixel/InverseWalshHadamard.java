package de.keksuccino.persephone.media.video.decoder.pixel;

/**
 * The inverse Walsh-Hadamard transform, which lossless blocks of VP9 (section 8.7.1 of the specification) and AV1 (section 7.13.2.10) use. It only exists for 4x4 pixels.
 */
public final class InverseWalshHadamard {

    private InverseWalshHadamard() {
    }

    /**
     * Transforms a block and adds it to the prediction, for pixels with one byte.
     *
     * @param block Scratch memory with at least 16 values. It doesn't matter what's in there.
     * @param commands Contains the coefficients of the block: {@code place << 22 | (value & 0x3FFFFF)} for every one that isn't 0. The place of a coefficient in the block is {@code row * 4 + column},
     *                 and only the lowest 16 bits of the value count.
     * @param position Index of the first coefficient of the block in {@code commands}.
     * @param count Number of coefficients of the block in {@code commands}.
     * @param pixels Contains the prediction, and gets the result.
     * @param offset Index of the first pixel of the block.
     */
    public static void add(int[] block, int[] commands, int position, int count, byte[] pixels, int offset, int stride) {
        for (int n = 0; n < 16; n++) block[n] = 0;
        for (int n = position; n < (position + count); n++) block[commands[n] >>> 22] = (short) commands[n] >> 2;
        // The values are too small for the limit between the rows and the columns, see addShorts
        for (int row = 0; row < 16; row += 4) transform(block, row, 1);
        for (int column = 0; column < 4; column++) transform(block, column, 4);
        for (int y = 0, n = 0; y < 4; y++) {
            for (int p = offset + (y * stride), end = p + 4; p < end; p++, n++) pixels[p] = (byte) Math.max(0, Math.min((pixels[p] & 0xFF) + block[n], 255));
        }
    }

    /**
     * Transforms a block and adds it to the prediction, for pixels with 10 to 12 bits, which have two bytes. The parameters are the same as the ones of {@link #add}, but all 22 bits of the coefficients
     * count, and {@code offset} is the index of the first byte of the first pixel.
     *
     * @param bitDepth Bits per pixel.
     */
    public static void addShorts(int[] block, int[] commands, int position, int count, byte[] pixels, int offset, int stride, int bitDepth) {
        for (int n = 0; n < 16; n++) block[n] = 0;
        for (int n = position; n < (position + count); n++) block[commands[n] >>> 22] = (commands[n] << 10) >> 12;
        for (int row = 0; row < 16; row += 4) transform(block, row, 1);
        // AV1 limits the values between the rows and the columns. In VP9 and in all valid videos, they never get that large.
        int limit = 1 << Math.max(bitDepth + 5, 15);
        for (int n = 0; n < 16; n++) block[n] = Math.max(-limit, Math.min(block[n], limit - 1));
        for (int column = 0; column < 4; column++) transform(block, column, 4);
        int maximum = (1 << bitDepth) - 1;
        for (int y = 0, n = 0; y < 4; y++) {
            for (int p = offset + (y * stride), end = p + 8; p < end; p += 2, n++) ShortLanes.setPixel(pixels, p, Math.max(0, Math.min(ShortLanes.getPixel(pixels, p) + block[n], maximum)));
        }
    }

    private static void transform(int[] block, int first, int step) {
        int a = block[first];
        int c = block[first + step];
        int d = block[first + (2 * step)];
        int b = block[first + (3 * step)];
        a += c;
        d -= b;
        int e = (a - d) >> 1;
        b = e - b;
        c = e - c;
        block[first] = a - b;
        block[first + step] = b;
        block[first + (2 * step)] = c;
        block[first + (3 * step)] = d + c;
    }

}
