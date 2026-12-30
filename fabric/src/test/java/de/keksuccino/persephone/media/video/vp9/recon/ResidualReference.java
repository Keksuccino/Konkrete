package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.vp9.Vp9Constants;

/**
 * The inverse transforms exactly like section 8.7 of the specification describes them: one row or column after the other, with the arrays T and S, and without any shortcuts. The tests compare the kernels with it.
 */
final class ResidualReference {

    private static final int[] COS64_LOOKUP = {
            16384, 16364, 16305, 16207, 16069, 15893, 15679, 15426, 15137, 14811, 14449, 14053, 13623, 13160, 12665, 12140, 11585, 11003, 10394, 9760, 9102, 8423, 7723, 7005, 6270, 5520, 4756, 3981,
            3196, 2404, 1606, 804, 0
    };

    // T and S of the specification
    private final long[] t = new long[32];
    private final long[] s = new long[32];
    /** The highest absolute value of the block that the specification limits: the ones in T, and v and w in the rotations. They must not need more than 8 bits more than the pixels have, with the sign. */
    long largest;

    /**
     * The 2D inverse transform process (section 8.7.2).
     *
     * @param coefficients Dequant, row by row.
     * @param n The base 2 logarithm of the size.
     * @return The residual, row by row.
     */
    long[] transform(int[] coefficients, int n, int txType, boolean lossless) {
        int size = 1 << n;
        long[] block = new long[size * size];
        this.largest = 0L;
        for (int i = 0; i < size; i++) {
            for (int j = 0; j < size; j++) this.t[j] = coefficients[(i * size) + j];
            this.transform(n, (txType == Vp9Constants.DCT_ADST) || (txType == Vp9Constants.ADST_ADST), lossless, 2);
            for (int j = 0; j < size; j++) block[(i * size) + j] = this.t[j];
        }
        for (int j = 0; j < size; j++) {
            for (int i = 0; i < size; i++) this.t[i] = block[(i * size) + j];
            this.transform(n, (txType == Vp9Constants.ADST_DCT) || (txType == Vp9Constants.ADST_ADST), lossless, 0);
            for (int i = 0; i < size; i++) block[(i * size) + j] = lossless ? this.t[i] : round2(this.t[i], Math.min(6, n + 2));
        }
        return block;
    }

    private void transform(int n, boolean adst, boolean lossless, int shift) {
        for (int i = 0; i < (1 << n); i++) this.set(i, this.t[i]);
        if (lossless) {
            this.walshHadamard(shift);
        } else if (!adst) {
            this.permute(n, false);
            this.dct(n);
        } else if (n == 2) {
            this.adst4();
        } else if (n == 3) {
            this.adst8();
        } else {
            this.adst16();
        }
    }

    private static long round2(long value, int bits) {
        return (value + (1L << (bits - 1))) >> bits;
    }

    private static int brev(int bits, int x) {
        int result = 0;
        for (int i = 0; i < bits; i++) result += ((x >> i) & 1) << (bits - 1 - i);
        return result;
    }

    private static long cos64(int angle) {
        int angle2 = angle & 127;
        if (angle2 <= 32) return COS64_LOOKUP[angle2];
        if (angle2 <= 64) return -COS64_LOOKUP[64 - angle2];
        return (angle2 <= 96) ? -COS64_LOOKUP[angle2 - 64] : COS64_LOOKUP[128 - angle2];
    }

    private static long sin64(int angle) {
        return cos64(angle - 32);
    }

    private void set(int index, long value) {
        this.t[index] = value;
        this.largest = Math.max(this.largest, Math.abs(value));
    }

    // The butterfly functions (section 8.7.1.1)

    private void b(int a, int b, int angle, int flip) {
        if ((angle & 31) == 16) this.largest = Math.max(this.largest, Math.abs(this.t[a]) + Math.abs(this.t[b]));
        long x = (this.t[a] * cos64(angle)) - (this.t[b] * sin64(angle));
        long y = (this.t[a] * sin64(angle)) + (this.t[b] * cos64(angle));
        this.set(a, round2((flip == 0) ? x : y, 14));
        this.set(b, round2((flip == 0) ? y : x, 14));
    }

    private void h(int a, int b, int flip) {
        long x = this.t[(flip == 0) ? a : b];
        long y = this.t[(flip == 0) ? b : a];
        this.set((flip == 0) ? a : b, x + y);
        this.set((flip == 0) ? b : a, x - y);
    }

    private void sb(int a, int b, int angle) {
        // All callers use flip = 1
        this.s[b] = (this.t[a] * cos64(angle)) - (this.t[b] * sin64(angle));
        this.s[a] = (this.t[a] * sin64(angle)) + (this.t[b] * cos64(angle));
    }

    private void sh(int a, int b) {
        this.set(a, round2(this.s[a] + this.s[b], 14));
        this.set(b, round2(this.s[a] - this.s[b], 14));
    }

    /** The array permutations of the DCT input (section 8.7.1.2), and the ADST input (section 8.7.1.4). */
    private void permute(int n, boolean adst) {
        long[] copy = this.t.clone();
        for (int i = 0; i < (1 << n); i++) {
            this.t[i] = copy[!adst ? brev(n, i) : ((i & 1) == 0) ? ((1 << n) - 1 - i) : (i - 1)];
        }
    }

    /** Section 8.7.1.3. */
    private void dct(int n) {
        int n0 = 1 << n;
        int n1 = n0 >> 1;
        int n2 = n0 >> 2;
        int n3 = n0 >> 3;
        if (n == 2) this.b(0, 1, 16, 1);
        else this.dct(n - 1);
        for (int i = 0; i < n2; i++) this.b(n1 + i, n0 - 1 - i, 32 - brev(5, n1 + i), 0);
        for (int i = 0; i < n3; i++) {
            for (int j = 0; j < 2; j++) this.h(n1 + (4 * i) + (2 * j), n1 + 1 + (4 * i) + (2 * j), j);
        }
        if (n == 5) {
            for (int i = 0; i < 2; i++) {
                for (int j = 0; j < 2; j++) this.b(n0 - n + 3 - (n2 * j) - (4 * i), n1 + n - 4 + (n2 * j) + (4 * i), 28 - (16 * i) + (56 * j), 1);
            }
            for (int i = 0; i < 2; i++) {
                for (int j = 0; j < 4; j++) this.h(n1 + (n3 * j) + i, n1 + n2 - 5 + (n3 * j) - i, j & 1);
            }
        }
        if (n >= 4) {
            for (int i = 0; i <= ((n == 5) ? 1 : 0); i++) {
                for (int j = 0; j < 2; j++) this.b(n0 - n + 2 - i - (n2 * j), n1 + n - 3 + i + (n2 * j), 24 + (48 * j), 1);
            }
            for (int i = 0; i < ((2 * n) - 6); i++) {
                for (int j = 0; j < 2; j++) this.h(n1 + (n2 * j) + i, n1 + n2 - 1 + (n2 * j) - i, j & 1);
            }
        }
        for (int i = 0; i < n3; i++) this.b(n0 - n3 - 1 - i, n1 + n3 + i, 16, 1);
        for (int i = 0; i < n1; i++) this.h(i, n0 - 1 - i, 0);
    }

    /** The inverse ADST output array permutation process (section 8.7.1.5). */
    private void permuteOutput(int n) {
        long[] copy = this.t.clone();
        for (int i = 0; i < (1 << n); i++) {
            int a = (i >> 3) & 1;
            int b = (i >> 2) & 1;
            int c = (i >> 1) & 1;
            int d = i & 1;
            this.t[i] = copy[(n == 4) ? (((d ^ c) << 3) | ((c ^ b) << 2) | ((b ^ a) << 1) | a) : (((d ^ c) << 2) | ((c ^ b) << 1) | b)];
        }
    }

    /** Section 8.7.1.6. */
    private void adst4() {
        long s0 = 5283 * this.t[0];
        long s1 = 9929 * this.t[0];
        long s2 = 13377 * this.t[1];
        long s3 = 15212 * this.t[2];
        long s4 = 5283 * this.t[2];
        long s5 = 9929 * this.t[3];
        long s6 = 15212 * this.t[3];
        long v = this.t[0] - this.t[2] + this.t[3];
        long s7 = 13377 * v;
        long x0 = s0 + s3 + s5;
        long x1 = s1 - s4 - s6;
        this.largest = Math.max(this.largest, Math.abs(v));
        this.set(0, round2(x0 + s2, 14));
        this.set(1, round2(x1 + s2, 14));
        this.set(2, round2(s7, 14));
        this.set(3, round2(x0 + x1 - s2, 14));
    }

    /** Section 8.7.1.7. */
    private void adst8() {
        this.permute(3, true);
        for (int i = 0; i < 4; i++) this.sb(2 * i, 1 + (2 * i), 30 - (8 * i));
        for (int i = 0; i < 4; i++) this.sh(i, 4 + i);
        for (int i = 0; i < 2; i++) this.sb(4 + (3 * i), 5 + i, 24 - (16 * i));
        for (int i = 0; i < 2; i++) this.sh(4 + i, 6 + i);
        for (int i = 0; i < 2; i++) this.h(i, 2 + i, 0);
        for (int i = 0; i < 2; i++) this.b(2 + (4 * i), 3 + (4 * i), 16, 1);
        this.permuteOutput(3);
        for (int i = 0; i < 4; i++) this.t[1 + (2 * i)] = -this.t[1 + (2 * i)];
    }

    /** Section 8.7.1.8. */
    private void adst16() {
        this.permute(4, true);
        for (int i = 0; i < 8; i++) this.sb(2 * i, 1 + (2 * i), 31 - (4 * i));
        for (int i = 0; i < 8; i++) this.sh(i, 8 + i);
        for (int i = 0; i < 4; i++) this.sb(8 + (2 * i), 9 + (2 * i), 28 - (16 * i));
        for (int i = 0; i < 4; i++) this.sh(8 + i, 12 + i);
        for (int i = 0; i < 4; i++) this.h(i, 4 + i, 0);
        for (int i = 0; i < 2; i++) {
            for (int j = 0; j < 2; j++) this.sb(4 + (8 * i) + (3 * j), 5 + (8 * i) + j, 24 - (16 * j));
        }
        for (int i = 0; i < 2; i++) {
            for (int j = 0; j < 2; j++) this.sh(4 + (8 * j) + i, 6 + (8 * j) + i);
        }
        for (int i = 0; i < 2; i++) {
            for (int j = 0; j < 2; j++) this.h((8 * j) + i, 2 + (8 * j) + i, 0);
        }
        for (int i = 0; i < 2; i++) {
            for (int j = 0; j < 2; j++) this.b(2 + (4 * j) + (8 * i), 3 + (4 * j) + (8 * i), 48 + (64 * (i ^ j)), 0);
        }
        this.permuteOutput(4);
        for (int i = 0; i < 2; i++) {
            for (int j = 0; j < 2; j++) this.t[1 + (12 * j) + (2 * i)] = -this.t[1 + (12 * j) + (2 * i)];
        }
    }

    /** Section 8.7.1.10. */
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

}
