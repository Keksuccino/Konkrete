package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.ShortLanes;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.parse.BlockCommands;
import java.util.Arrays;

/**
 * The inverse transforms exactly like in section 8.7 of the specification, one row or column after the other and with products of 64 bits. That's slow, so it's only for the rare blocks of 12-bit video whose
 * coefficients are too large for {@link InverseTransform}. One object per thread, because it has scratch memory.<br><br>
 *
 * The methods have the names of the specification in their comments, and the variables of the loops are called the same.
 */
final class WideInverseTransform {

    /** cos64_lookup: {@code 16384 * cos(index * pi / 64)}. */
    private static final int[] COS = {
            16384, 16364, 16305, 16207, 16069, 15893, 15679, 15426, 15137, 14811, 14449, 14053, 13623, 13160, 12665, 12140, 11585, 11003, 10394, 9760, 9102, 8423, 7723, 7005, 6270, 5520, 4756, 3981,
            3196, 2404, 1606, 804, 0
    };

    /** The highest value of a pixel. */
    private final int maximum;
    /** The coefficients, and then the output of the transforms, row by row. */
    private final int[] block = new int[32 * 32];
    /** The array T of the specification: the row or column that gets transformed. */
    private final int[] t = new int[32];
    /** The array S of the specification: values with 14 more bits. */
    private final long[] s = new long[16];
    /** For {@link #permuteAdstOutput}. */
    private final int[] copy = new int[16];

    WideInverseTransform(int maximum) {
        this.maximum = maximum;
    }

    /**
     * Transforms a block and adds the result to the prediction. The parameters are the ones of {@link ResidualKernels#add}.
     */
    void add(int[] commands, int position, int count, int txSize, int txType, byte[] pixels, int offset, int stride) {
        int sizeLog2 = txSize + 2;
        int size = 1 << sizeLog2;
        int shift = InverseTransform.shift(txSize);
        int[] block = this.block;
        Arrays.fill(block, 0, size * size, 0);
        for (int n = position; n < (position + count); n++) block[commands[n] >>> BlockCommands.COEFFICIENT_POSITION_SHIFT] = BlockCommands.coefficient(commands[n]);
        for (int row = 0; row < size; row++) this.transform((txType & Vp9Constants.DCT_ADST) != 0, sizeLog2, row << sizeLog2, 1);
        for (int column = 0; column < size; column++) this.transform((txType & Vp9Constants.ADST_DCT) != 0, sizeLog2, column, size);
        for (int y = 0, n = 0; y < size; y++) {
            for (int x = 0, p = offset + (y * stride); x < size; x++, n++, p += 2) {
                ShortLanes.setPixel(pixels, p, Math.max(0, Math.min(ShortLanes.getPixel(pixels, p) + InverseTransform.round(block[n], shift), this.maximum)));
            }
        }
    }

    /**
     * Transforms a row or a column of the block, together with the permutations of the inputs (sections 8.7.1.2 and 8.7.1.4).
     *
     * @param n The base 2 logarithm of the size.
     * @param step Distance between two values in {@link #block}.
     */
    private void transform(boolean adst, int n, int first, int step) {
        int size = 1 << n;
        for (int i = 0; i < size; i++) {
            this.t[i] = this.block[first + (findInput(adst, n, i) * step)];
        }
        if (!adst) {
            this.dct(n);
        } else {
            switch (n) {
                case 2 -> this.adst4();
                case 3 -> this.adst8();
                default -> this.adst16();
            }
        }
        for (int i = 0; i < size; i++) this.block[first + (i * step)] = this.t[i];
    }

    /** Which input goes to the position {@code i} of T. */
    private static int findInput(boolean adst, int n, int i) {
        if (!adst) return reverseBits(n, i);
        if (n == 2) return i;
        return ((i & 1) == 0) ? ((1 << n) - 1 - i) : (i - 1);
    }

    /** brev( bits, x ) */
    private static int reverseBits(int bits, int x) {
        return Integer.reverse(x) >>> (32 - bits);
    }

    /** Round2( value, 14 ) */
    private static int round(long value) {
        return (int) ((value + 8192L) >> 14);
    }

    /** sin64( angle ) is {@code cos64(angle - 32)}. */
    private static long cos64(int angle) {
        int half = angle & 63;
        int cos = (half <= 32) ? COS[half] : -COS[64 - half];
        return ((angle & 64) != 0) ? -cos : cos;
    }

    /** B( a, b, angle, flip ) */
    private void rotate(int a, int b, int angle, boolean flip) {
        int x = round((this.t[a] * cos64(angle)) - (this.t[b] * cos64(angle - 32)));
        int y = round((this.t[a] * cos64(angle - 32)) + (this.t[b] * cos64(angle)));
        this.t[a] = flip ? y : x;
        this.t[b] = flip ? x : y;
    }

    /** H( a, b, flip ) */
    private void add(int a, int b, boolean flip) {
        int first = flip ? b : a;
        int second = flip ? a : b;
        int x = this.t[first];
        int y = this.t[second];
        this.t[first] = x + y;
        this.t[second] = x - y;
    }

    /** SB( a, b, angle, 1 ) */
    private void rotateWide(int a, int b, int angle) {
        this.s[b] = (this.t[a] * cos64(angle)) - (this.t[b] * cos64(angle - 32));
        this.s[a] = (this.t[a] * cos64(angle - 32)) + (this.t[b] * cos64(angle));
    }

    /** SH( a, b ) */
    private void addWide(int a, int b) {
        this.t[a] = round(this.s[a] + this.s[b]);
        this.t[b] = round(this.s[a] - this.s[b]);
    }

    /** Section 8.7.1.3: a DCT consists of one with half the size for the even inputs, and some more steps for the odd ones. */
    private void dct(int n) {
        int n0 = 1 << n;
        int n1 = n0 >> 1;
        int n2 = n0 >> 2;
        int n3 = n0 >> 3;
        if (n == 2) this.rotate(0, 1, 16, true); else this.dct(n - 1);
        for (int i = 0; i < n2; i++) this.rotate(n1 + i, n0 - 1 - i, 32 - reverseBits(5, n1 + i), false);
        if (n >= 3) for (int i = 0; i < n3; i++) for (int j = 0; j < 2; j++) this.add(n1 + (4 * i) + (2 * j), n1 + 1 + (4 * i) + (2 * j), j != 0);
        if (n == 5) {
            for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) this.rotate(n0 - n + 3 - (n2 * j) - (4 * i), n1 + n - 4 + (n2 * j) + (4 * i), 28 - (16 * i) + (56 * j), true);
            for (int i = 0; i < 2; i++) for (int j = 0; j < 4; j++) this.add(n1 + (n3 * j) + i, n1 + n2 - 5 + (n3 * j) - i, (j & 1) != 0);
        }
        if (n >= 4) {
            for (int i = 0; i <= ((n == 5) ? 1 : 0); i++) for (int j = 0; j < 2; j++) this.rotate(n0 - n + 2 - i - (n2 * j), n1 + n - 3 + i + (n2 * j), 24 + (48 * j), true);
            for (int i = 0; i < ((2 * n) - 6); i++) for (int j = 0; j < 2; j++) this.add(n1 + (n2 * j) + i, n1 + n2 - 1 + (n2 * j) - i, (j & 1) != 0);
        }
        if (n >= 3) for (int i = 0; i < n3; i++) this.rotate(n0 - n3 - 1 - i, n1 + n3 + i, 16, true);
        for (int i = 0; i < n1; i++) this.add(i, n0 - 1 - i, false);
    }

    /** Section 8.7.1.6. */
    private void adst4() {
        long t0 = this.t[0];
        long t1 = this.t[1] * 13377L;
        long t2 = this.t[2];
        long t3 = this.t[3];
        long x0 = (t0 * 5283) + (t2 * 15212) + (t3 * 9929);
        long x1 = (t0 * 9929) - (t2 * 5283) - (t3 * 15212);
        this.t[0] = round(x0 + t1);
        this.t[1] = round(x1 + t1);
        this.t[2] = round((t0 - t2 + t3) * 13377);
        this.t[3] = round(x0 + x1 - t1);
    }

    /** Section 8.7.1.7. */
    private void adst8() {
        for (int i = 0; i < 4; i++) this.rotateWide(2 * i, 1 + (2 * i), 30 - (8 * i));
        for (int i = 0; i < 4; i++) this.addWide(i, 4 + i);
        for (int i = 0; i < 2; i++) this.rotateWide(4 + (3 * i), 5 + i, 24 - (16 * i));
        for (int i = 0; i < 2; i++) this.addWide(4 + i, 6 + i);
        for (int i = 0; i < 2; i++) this.add(i, 2 + i, false);
        for (int i = 0; i < 2; i++) this.rotate(2 + (4 * i), 3 + (4 * i), 16, true);
        this.permuteAdstOutput(3);
        for (int i = 1; i < 8; i += 2) this.t[i] = -this.t[i];
    }

    /** Section 8.7.1.8. */
    private void adst16() {
        for (int i = 0; i < 8; i++) this.rotateWide(2 * i, 1 + (2 * i), 31 - (4 * i));
        for (int i = 0; i < 8; i++) this.addWide(i, 8 + i);
        for (int i = 0; i < 4; i++) this.rotateWide(8 + (2 * i), 9 + (2 * i), 28 - (16 * i));
        for (int i = 0; i < 4; i++) this.addWide(8 + i, 12 + i);
        for (int i = 0; i < 4; i++) this.add(i, 4 + i, false);
        for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) this.rotateWide(4 + (8 * i) + (3 * j), 5 + (8 * i) + j, 24 - (16 * j));
        for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) this.addWide(4 + (8 * j) + i, 6 + (8 * j) + i);
        for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) this.add((8 * j) + i, 2 + (8 * j) + i, false);
        for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) this.rotate(2 + (4 * j) + (8 * i), 3 + (4 * j) + (8 * i), 48 + (64 * (i ^ j)), false);
        this.permuteAdstOutput(4);
        for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) this.t[1 + (12 * j) + (2 * i)] = -this.t[1 + (12 * j) + (2 * i)];
    }

    /** Section 8.7.1.5: the bits of the index are the ones of the Gray code of the position in reversed order. */
    private void permuteAdstOutput(int n) {
        System.arraycopy(this.t, 0, this.copy, 0, 1 << n);
        for (int i = 0; i < (1 << n); i++) this.t[i] = this.copy[reverseBits(n, i ^ (i >> 1))];
    }

}
