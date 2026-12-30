package de.keksuccino.persephone.media.video.av1.recon;

import de.keksuccino.persephone.media.video.av1.Av1Constants;
import de.keksuccino.persephone.media.video.av1.Av1Tables;

/**
 * The inverse transforms exactly like section 7.13 of the specification describes them: one row or column after the other, with the array T, and without any shortcuts. The tests compare the kernels with it.
 */
final class ResidualReference {

    private static final int[] ROW_SHIFT = {0, 1, 2, 2, 2, 0, 0, 1, 1, 1, 1, 1, 1, 1, 1, 2, 2, 2, 2};

    /** cos128 for all angles from 0 to 255. */
    private static final int[] COS = new int[256];

    static {
        for (int angle = 0; angle < COS.length; angle++) COS[angle] = (int) Math.round(4096 * Math.cos((angle * Math.PI) / 128));
    }

    private static final int DCT = 0;
    private static final int ADST = 1;
    private static final int IDENTITY = 2;

    private final int bitDepth;
    /** T of the specification. */
    private final long[] t = new long[64];
    /** The highest absolute value that was ever in T, for finding the limits of the kernels. */
    long largest;

    ResidualReference(int bitDepth) {
        this.bitDepth = bitDepth;
    }

    static int rowKind(int txType) {
        return switch (txType) {
            case Av1Constants.DCT_DCT, Av1Constants.ADST_DCT, Av1Constants.FLIPADST_DCT, Av1Constants.H_DCT -> DCT;
            case Av1Constants.IDTX, Av1Constants.V_DCT, Av1Constants.V_ADST, Av1Constants.V_FLIPADST -> IDENTITY;
            default -> ADST;
        };
    }

    static int columnKind(int txType) {
        return switch (txType) {
            case Av1Constants.DCT_DCT, Av1Constants.DCT_ADST, Av1Constants.DCT_FLIPADST, Av1Constants.V_DCT -> DCT;
            case Av1Constants.IDTX, Av1Constants.H_DCT, Av1Constants.H_ADST, Av1Constants.H_FLIPADST -> IDENTITY;
            default -> ADST;
        };
    }

    private static boolean isFlippedUpsideDown(int txType) {
        return (txType == Av1Constants.FLIPADST_DCT) || (txType == Av1Constants.FLIPADST_ADST) || (txType == Av1Constants.V_FLIPADST) || (txType == Av1Constants.FLIPADST_FLIPADST);
    }

    private static boolean isFlippedLeftToRight(int txType) {
        return (txType == Av1Constants.DCT_FLIPADST) || (txType == Av1Constants.ADST_FLIPADST) || (txType == Av1Constants.H_FLIPADST) || (txType == Av1Constants.FLIPADST_FLIPADST);
    }

    /**
     * The 2D inverse transform process (section 7.13.3), and the flipping of section 7.12.3.
     *
     * @param coefficients Dequant: up to 32 rows with up to 32 coefficients each.
     * @return The residual, row by row.
     */
    int[] transform(int[] coefficients, int txSize, int txType, boolean lossless) {
        int log2W = Av1Tables.TX_WIDTH_LOG2[txSize];
        int log2H = Av1Tables.TX_HEIGHT_LOG2[txSize];
        int w = 1 << log2W;
        int h = 1 << log2H;
        int rowShift = lossless ? 0 : ROW_SHIFT[txSize];
        int colShift = lossless ? 0 : 4;
        int rowClampRange = this.bitDepth + 8;
        int colClampRange = Math.max(this.bitDepth + 6, 16);
        long[] residual = new long[w * h];
        for (int i = 0; i < h; i++) {
            for (int j = 0; j < w; j++) this.t[j] = ((i < 32) && (j < 32)) ? coefficients[(i * Math.min(w, 32)) + j] : 0L;
            if (Math.abs(log2W - log2H) == 1) {
                for (int j = 0; j < w; j++) this.t[j] = round2(this.t[j] * 2896, 12);
            }
            if (lossless) this.walshHadamard(2); else this.transform(rowKind(txType), log2W, rowClampRange);
            for (int j = 0; j < w; j++) residual[(i * w) + j] = clip(round2(this.t[j], rowShift), colClampRange);
        }
        int[] result = new int[w * h];
        for (int j = 0; j < w; j++) {
            for (int i = 0; i < h; i++) this.t[i] = residual[(i * w) + j];
            if (lossless) this.walshHadamard(0); else this.transform(columnKind(txType), log2H, colClampRange);
            for (int i = 0; i < h; i++) {
                int x = (!lossless && isFlippedLeftToRight(txType)) ? (w - 1 - j) : j;
                int y = (!lossless && isFlippedUpsideDown(txType)) ? (h - 1 - i) : i;
                result[(y * w) + x] = (int) round2(this.t[i], colShift);
            }
        }
        return result;
    }

    private void transform(int kind, int n, int r) {
        if (kind == DCT) {
            this.dct(n, r);
        } else if (kind == IDENTITY) {
            this.identity(n);
        } else if (n == 2) {
            this.adst4();
        } else {
            this.adst(n, r);
        }
    }

    private static long round2(long value, int bits) {
        return (bits == 0) ? value : ((value + (1L << (bits - 1))) >> bits);
    }

    private static long clip(long value, int bits) {
        return Math.max(-(1L << (bits - 1)), Math.min(value, (1L << (bits - 1)) - 1L));
    }

    private void set(int index, long value) {
        this.t[index] = value;
        this.largest = Math.max(this.largest, Math.abs(value));
    }

    private static int brev(int bits, int x) {
        int t = 0;
        for (int i = 0; i < bits; i++) t += ((x >> i) & 1) << (bits - 1 - i);
        return t;
    }

    private static int cos128(int angle) {
        return COS[angle & 255];
    }

    private static int sin128(int angle) {
        return cos128(angle - 64);
    }

    /** The function B. */
    private void b(int a, int b, int angle, int flip) {
        long x = (this.t[a] * cos128(angle)) - (this.t[b] * sin128(angle));
        long y = (this.t[a] * sin128(angle)) + (this.t[b] * cos128(angle));
        this.set((flip == 0) ? a : b, round2(x, 12));
        this.set((flip == 0) ? b : a, round2(y, 12));
    }

    /** The function H. */
    private void h(int a, int b, int flip, int r) {
        int first = (flip == 0) ? a : b;
        int second = (flip == 0) ? b : a;
        long x = this.t[first];
        long y = this.t[second];
        this.set(first, clip(x + y, r));
        this.set(second, clip(x - y, r));
    }

    /** The inverse DCT process (section 7.13.2.3), with the steps in the same order. */
    private void dct(int n, int r) {
        long[] copy = this.t.clone();
        for (int i = 0; i < (1 << n); i++) this.t[i] = copy[brev(n, i)];
        if (n == 6) for (int i = 0; i < 16; i++) this.b(32 + i, 63 - i, 63 - (4 * brev(4, i)), 0);
        if (n >= 5) for (int i = 0; i < 8; i++) this.b(16 + i, 31 - i, 6 + (brev(3, 7 - i) << 3), 0);
        if (n == 6) for (int i = 0; i < 16; i++) this.h(32 + (i * 2), 33 + (i * 2), i & 1, r);
        if (n >= 4) for (int i = 0; i < 4; i++) this.b(8 + i, 15 - i, 12 + (brev(2, 3 - i) << 4), 0);
        if (n >= 5) for (int i = 0; i < 8; i++) this.h(16 + (2 * i), 17 + (2 * i), i & 1, r);
        if (n == 6) for (int i = 0; i < 4; i++) for (int j = 0; j < 2; j++) this.b(62 - (i * 4) - j, 33 + (i * 4) + j, 60 - (16 * brev(2, i)) + (64 * j), 1);
        if (n >= 3) for (int i = 0; i < 2; i++) this.b(4 + i, 7 - i, 56 - (32 * i), 0);
        if (n >= 4) for (int i = 0; i < 4; i++) this.h(8 + (2 * i), 9 + (2 * i), i & 1, r);
        if (n >= 5) for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) this.b(30 - (4 * i) - j, 17 + (4 * i) + j, 24 + (j << 6) + ((1 - i) << 5), 1);
        if (n == 6) for (int i = 0; i < 8; i++) for (int j = 0; j < 2; j++) this.h(32 + (i * 4) + j, 35 + (i * 4) - j, i & 1, r);
        for (int i = 0; i < 2; i++) this.b(2 * i, (2 * i) + 1, 32 + (16 * i), 1 - i);
        if (n >= 3) for (int i = 0; i < 2; i++) this.h(4 + (2 * i), 5 + (2 * i), i, r);
        if (n >= 4) for (int i = 0; i < 2; i++) this.b(14 - i, 9 + i, 48 + (64 * i), 1);
        if (n >= 5) for (int i = 0; i < 4; i++) for (int j = 0; j < 2; j++) this.h(16 + (4 * i) + j, 19 + (4 * i) - j, i & 1, r);
        if (n == 6) for (int i = 0; i < 2; i++) for (int j = 0; j < 4; j++) this.b(61 - (i * 8) - j, 34 + (i * 8) + j, 56 - (i * 32) + ((j >> 1) * 64), 1);
        for (int i = 0; i < 2; i++) this.h(i, 3 - i, 0, r);
        if (n >= 3) this.b(6, 5, 32, 1);
        if (n >= 4) for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) this.h(8 + (4 * i) + j, 11 + (4 * i) - j, i, r);
        if (n >= 5) for (int i = 0; i < 4; i++) this.b(29 - i, 18 + i, 48 + ((i >> 1) * 64), 1);
        if (n == 6) for (int i = 0; i < 4; i++) for (int j = 0; j < 4; j++) this.h(32 + (8 * i) + j, 39 + (8 * i) - j, i & 1, r);
        if (n >= 3) for (int i = 0; i < 4; i++) this.h(i, 7 - i, 0, r);
        if (n >= 4) for (int i = 0; i < 2; i++) this.b(13 - i, 10 + i, 32, 1);
        if (n >= 5) for (int i = 0; i < 2; i++) for (int j = 0; j < 4; j++) this.h(16 + (i * 8) + j, 23 + (i * 8) - j, i, r);
        if (n == 6) for (int i = 0; i < 8; i++) this.b(59 - i, 36 + i, (i < 4) ? 48 : 112, 1);
        if (n >= 4) for (int i = 0; i < 8; i++) this.h(i, 15 - i, 0, r);
        if (n >= 5) for (int i = 0; i < 4; i++) this.b(27 - i, 20 + i, 32, 1);
        if (n == 6) for (int i = 0; i < 8; i++) {
            this.h(32 + i, 47 - i, 0, r);
            this.h(48 + i, 63 - i, 1, r);
        }
        if (n >= 5) for (int i = 0; i < 16; i++) this.h(i, 31 - i, 0, r);
        if (n == 6) for (int i = 0; i < 8; i++) this.b(55 - i, 40 + i, 32, 1);
        if (n == 6) for (int i = 0; i < 32; i++) this.h(i, 63 - i, 0, r);
    }

    /** The inverse ADST4 process (section 7.13.2.6). */
    private void adst4() {
        long t0 = this.t[0];
        long t1 = this.t[1];
        long t2 = this.t[2];
        long t3 = this.t[3];
        long s0 = (1321 * t0) + (3803 * t2) + (2482 * t3);
        long s1 = (2482 * t0) - (1321 * t2) - (3803 * t3);
        long s2 = 3344 * (t0 - t2 + t3);
        long s3 = 3344 * t1;
        this.set(0, round2(s0 + s3, 12));
        this.set(1, round2(s1 + s3, 12));
        this.set(2, round2(s2, 12));
        this.set(3, round2(s0 + s1 - s3, 12));
    }

    /** The inverse ADST8 and ADST16 processes (sections 7.13.2.7 and 7.13.2.8). */
    private void adst(int n, int r) {
        int n0 = 1 << n;
        long[] copy = this.t.clone();
        for (int i = 0; i < n0; i++) this.t[i] = copy[((i & 1) != 0) ? (i - 1) : (n0 - i - 1)];
        if (n == 3) {
            for (int i = 0; i < 4; i++) this.b(2 * i, (2 * i) + 1, 60 - (16 * i), 1);
            for (int i = 0; i < 4; i++) this.h(i, 4 + i, 0, r);
            for (int i = 0; i < 2; i++) this.b(4 + (3 * i), 5 + i, 48 - (32 * i), 1);
            for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) this.h((4 * j) + i, 2 + (4 * j) + i, 0, r);
            for (int i = 0; i < 2; i++) this.b(2 + (4 * i), 3 + (4 * i), 32, 1);
        } else {
            for (int i = 0; i < 8; i++) this.b(2 * i, (2 * i) + 1, 62 - (8 * i), 1);
            for (int i = 0; i < 8; i++) this.h(i, 8 + i, 0, r);
            for (int i = 0; i < 2; i++) {
                this.b(8 + (2 * i), 9 + (2 * i), 56 - (32 * i), 1);
                this.b(13 + (2 * i), 12 + (2 * i), 8 + (32 * i), 1);
            }
            for (int i = 0; i < 4; i++) for (int j = 0; j < 2; j++) this.h((8 * j) + i, 4 + (8 * j) + i, 0, r);
            for (int i = 0; i < 2; i++) for (int j = 0; j < 2; j++) this.b(4 + (8 * j) + (3 * i), 5 + (8 * j) + i, 48 - (32 * i), 1);
            for (int i = 0; i < 2; i++) for (int j = 0; j < 4; j++) this.h((4 * j) + i, 2 + (4 * j) + i, 0, r);
            for (int i = 0; i < 4; i++) this.b(2 + (4 * i), 3 + (4 * i), 32, 1);
        }
        copy = this.t.clone();
        for (int i = 0; i < n0; i++) {
            int a = (i >> 3) & 1;
            int b = ((i >> 2) & 1) ^ ((i >> 3) & 1);
            int c = ((i >> 1) & 1) ^ ((i >> 2) & 1);
            int d = (i & 1) ^ ((i >> 1) & 1);
            int index = ((d << 3) | (c << 2) | (b << 1) | a) >> (4 - n);
            this.t[i] = ((i & 1) != 0) ? -copy[index] : copy[index];
        }
    }

    /** The inverse Walsh-Hadamard transform process (section 7.13.2.10). */
    private void walshHadamard(int shift) {
        long a = this.t[0] >> shift;
        long c = this.t[1] >> shift;
        long d = this.t[2] >> shift;
        long b = this.t[3] >> shift;
        a += c;
        d -= b;
        long e = (a - d) >> 1;
        b = e - b;
        c = e - c;
        a -= b;
        d += c;
        this.set(0, a);
        this.set(1, b);
        this.set(2, c);
        this.set(3, d);
    }

    /** The inverse identity transform processes (sections 7.13.2.11 to 7.13.2.14). */
    private void identity(int n) {
        for (int i = 0; i < (1 << n); i++) {
            long value = this.t[i];
            this.set(i, switch (n) {
                case 2 -> round2(value * 5793, 12);
                case 3 -> value * 2;
                case 4 -> round2(value * 11586, 12);
                default -> value * 4;
            });
        }
    }

}
