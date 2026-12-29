package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.decoder.pixel.Lanes;

/**
 * The inverse ADST (section 8.7.1 of the specification), two rows or columns at once in the format of {@link Lanes}. Like in {@link InverseDct}, there are shorter versions for inputs that end
 * with zeros.<br><br>
 *
 * The variables x are values of 16 bits. The variables s are sums of products that didn't get rounded yet. A sum of two of them still fits into 32 bits.
 */
final class InverseAdst {

    private InverseAdst() {
    }

    /**
     * Transforms up to four pairs of rows or columns. The parameters that aren't in here are the same as the ones of {@link InverseDct#transform}.
     *
     * @param sizeLog2 3 for 8 values, or 4 for 16 values. Everything else gets handled like 16 values, without an error. {@link InverseTransform4x4} has its own version for 4 values, and there is no
     * ADST for 32.
     * @param inputs Number of inputs that can be something else than zero, a power of two. This always reads at least 4 of them.
     */
    static void transform(long[] in, int i, long[] out, int o, int pairs, int sizeLog2, int inputs) {
        if (sizeLog2 == 3) {
            if (inputs <= 4) {
                for (int pair = 0; pair < pairs; pair++) adst8With4(in, i + pair, out, o + pair);
            } else {
                for (int pair = 0; pair < pairs; pair++) adst8(in, i + pair, out, o + pair);
            }
        } else if (inputs <= 4) {
            for (int pair = 0; pair < pairs; pair++) adst16With4(in, i + pair, out, o + pair);
        } else if (inputs == 8) {
            for (int pair = 0; pair < pairs; pair++) adst16With8(in, i + pair, out, o + pair);
        } else {
            for (int pair = 0; pair < pairs; pair++) adst16(in, i + pair, out, o + pair);
        }
    }

    /** ADST8 with all 8 inputs. */
    private static void adst8(long[] in, int i, long[] out, int o) {
        long x0 = in[i + 28];
        long x1 = in[i];
        long x2 = in[i + 20];
        long x3 = in[i + 8];
        long x4 = in[i + 12];
        long x5 = in[i + 16];
        long x6 = in[i + 4];
        long x7 = in[i + 24];

        long s0 = (x0 * 16305) + (x1 * 1606);
        long s1 = (x0 * 1606) - (x1 * 16305);
        long s2 = (x2 * 14449) + (x3 * 7723);
        long s3 = (x2 * 7723) - (x3 * 14449);
        long s4 = (x4 * 10394) + (x5 * 12665);
        long s5 = (x4 * 12665) - (x5 * 10394);
        long s6 = (x6 * 4756) + (x7 * 15679);
        long s7 = (x6 * 15679) - (x7 * 4756);
        x0 = Lanes.round14(s0 + s4);
        x4 = Lanes.round14(s0 - s4);
        x1 = Lanes.round14(s1 + s5);
        x5 = Lanes.round14(s1 - s5);
        x2 = Lanes.round14(s2 + s6);
        x6 = Lanes.round14(s2 - s6);
        x3 = Lanes.round14(s3 + s7);
        x7 = Lanes.round14(s3 - s7);

        s4 = (x4 * 15137) + (x5 * 6270);
        s5 = (x4 * 6270) - (x5 * 15137);
        s6 = (x7 * 15137) - (x6 * 6270);
        s7 = (x6 * 15137) + (x7 * 6270);
        long t = x0; x0 = t + x2; x2 = t - x2;
        t = x1; x1 = t + x3; x3 = t - x3;
        x4 = Lanes.round14(s4 + s6);
        x6 = Lanes.round14(s4 - s6);
        x5 = Lanes.round14(s5 + s7);
        x7 = Lanes.round14(s5 - s7);

        t = x2; x2 = Lanes.round14((t + x3) * 11585); x3 = Lanes.round14((t - x3) * 11585);
        t = x6; x6 = Lanes.round14((t + x7) * 11585); x7 = Lanes.round14((t - x7) * 11585);

        out[o] = x0;
        out[o + 4] = -x4;
        out[o + 8] = x6;
        out[o + 12] = -x2;
        out[o + 16] = x3;
        out[o + 20] = -x7;
        out[o + 24] = x5;
        out[o + 28] = -x1;
    }

    /** ADST8 with the first 4 inputs, the others are 0. */
    private static void adst8With4(long[] in, int i, long[] out, int o) {
        long x1 = in[i];
        long x3 = in[i + 8];
        long x4 = in[i + 12];
        long x6 = in[i + 4];

        long s0 = x1 * 1606;
        long s1 = x1 * -16305;
        long s2 = x3 * 7723;
        long s3 = x3 * -14449;
        long s4 = x4 * 10394;
        long s5 = x4 * 12665;
        long s6 = x6 * 4756;
        long s7 = x6 * 15679;
        long x0 = Lanes.round14(s0 + s4);
        x4 = Lanes.round14(s0 - s4);
        x1 = Lanes.round14(s1 + s5);
        long x5 = Lanes.round14(s1 - s5);
        long x2 = Lanes.round14(s2 + s6);
        x6 = Lanes.round14(s2 - s6);
        x3 = Lanes.round14(s3 + s7);
        long x7 = Lanes.round14(s3 - s7);

        s4 = (x4 * 15137) + (x5 * 6270);
        s5 = (x4 * 6270) - (x5 * 15137);
        s6 = (x7 * 15137) - (x6 * 6270);
        s7 = (x6 * 15137) + (x7 * 6270);
        long t = x0; x0 = t + x2; x2 = t - x2;
        t = x1; x1 = t + x3; x3 = t - x3;
        x4 = Lanes.round14(s4 + s6);
        x6 = Lanes.round14(s4 - s6);
        x5 = Lanes.round14(s5 + s7);
        x7 = Lanes.round14(s5 - s7);

        t = x2; x2 = Lanes.round14((t + x3) * 11585); x3 = Lanes.round14((t - x3) * 11585);
        t = x6; x6 = Lanes.round14((t + x7) * 11585); x7 = Lanes.round14((t - x7) * 11585);

        out[o] = x0;
        out[o + 4] = -x4;
        out[o + 8] = x6;
        out[o + 12] = -x2;
        out[o + 16] = x3;
        out[o + 20] = -x7;
        out[o + 24] = x5;
        out[o + 28] = -x1;
    }

    /** ADST16 with all 16 inputs. */
    private static void adst16(long[] in, int i, long[] out, int o) {
        long x0 = in[i + 60];
        long x1 = in[i];
        long x2 = in[i + 52];
        long x3 = in[i + 8];
        long x4 = in[i + 44];
        long x5 = in[i + 16];
        long x6 = in[i + 36];
        long x7 = in[i + 24];
        long x8 = in[i + 28];
        long x9 = in[i + 32];
        long x10 = in[i + 20];
        long x11 = in[i + 40];
        long x12 = in[i + 12];
        long x13 = in[i + 48];
        long x14 = in[i + 4];
        long x15 = in[i + 56];

        long s0 = (x0 * 16364) + (x1 * 804);
        long s1 = (x0 * 804) - (x1 * 16364);
        long s2 = (x2 * 15893) + (x3 * 3981);
        long s3 = (x2 * 3981) - (x3 * 15893);
        long s4 = (x4 * 14811) + (x5 * 7005);
        long s5 = (x4 * 7005) - (x5 * 14811);
        long s6 = (x6 * 13160) + (x7 * 9760);
        long s7 = (x6 * 9760) - (x7 * 13160);
        long s8 = (x8 * 11003) + (x9 * 12140);
        long s9 = (x8 * 12140) - (x9 * 11003);
        long s10 = (x10 * 8423) + (x11 * 14053);
        long s11 = (x10 * 14053) - (x11 * 8423);
        long s12 = (x12 * 5520) + (x13 * 15426);
        long s13 = (x12 * 15426) - (x13 * 5520);
        long s14 = (x14 * 2404) + (x15 * 16207);
        long s15 = (x14 * 16207) - (x15 * 2404);
        x0 = Lanes.round14(s0 + s8);
        x8 = Lanes.round14(s0 - s8);
        x1 = Lanes.round14(s1 + s9);
        x9 = Lanes.round14(s1 - s9);
        x2 = Lanes.round14(s2 + s10);
        x10 = Lanes.round14(s2 - s10);
        x3 = Lanes.round14(s3 + s11);
        x11 = Lanes.round14(s3 - s11);
        x4 = Lanes.round14(s4 + s12);
        x12 = Lanes.round14(s4 - s12);
        x5 = Lanes.round14(s5 + s13);
        x13 = Lanes.round14(s5 - s13);
        x6 = Lanes.round14(s6 + s14);
        x14 = Lanes.round14(s6 - s14);
        x7 = Lanes.round14(s7 + s15);
        x15 = Lanes.round14(s7 - s15);

        s8 = (x8 * 16069) + (x9 * 3196);
        s9 = (x8 * 3196) - (x9 * 16069);
        s10 = (x10 * 9102) + (x11 * 13623);
        s11 = (x10 * 13623) - (x11 * 9102);
        s12 = (x13 * 16069) - (x12 * 3196);
        s13 = (x12 * 16069) + (x13 * 3196);
        s14 = (x15 * 9102) - (x14 * 13623);
        s15 = (x14 * 9102) + (x15 * 13623);
        long t = x0; x0 = t + x4; x4 = t - x4;
        t = x1; x1 = t + x5; x5 = t - x5;
        t = x2; x2 = t + x6; x6 = t - x6;
        t = x3; x3 = t + x7; x7 = t - x7;
        x8 = Lanes.round14(s8 + s12);
        x12 = Lanes.round14(s8 - s12);
        x9 = Lanes.round14(s9 + s13);
        x13 = Lanes.round14(s9 - s13);
        x10 = Lanes.round14(s10 + s14);
        x14 = Lanes.round14(s10 - s14);
        x11 = Lanes.round14(s11 + s15);
        x15 = Lanes.round14(s11 - s15);

        s4 = (x4 * 15137) + (x5 * 6270);
        s5 = (x4 * 6270) - (x5 * 15137);
        s6 = (x7 * 15137) - (x6 * 6270);
        s7 = (x6 * 15137) + (x7 * 6270);
        s12 = (x12 * 15137) + (x13 * 6270);
        s13 = (x12 * 6270) - (x13 * 15137);
        s14 = (x15 * 15137) - (x14 * 6270);
        s15 = (x14 * 15137) + (x15 * 6270);
        t = x0; x0 = t + x2; x2 = t - x2;
        t = x1; x1 = t + x3; x3 = t - x3;
        x4 = Lanes.round14(s4 + s6);
        x6 = Lanes.round14(s4 - s6);
        x5 = Lanes.round14(s5 + s7);
        x7 = Lanes.round14(s5 - s7);
        t = x8; x8 = t + x10; x10 = t - x10;
        t = x9; x9 = t + x11; x11 = t - x11;
        x12 = Lanes.round14(s12 + s14);
        x14 = Lanes.round14(s12 - s14);
        x13 = Lanes.round14(s13 + s15);
        x15 = Lanes.round14(s13 - s15);

        t = x2; x2 = Lanes.round14((t + x3) * -11585); x3 = Lanes.round14((t - x3) * 11585);
        t = x6; x6 = Lanes.round14((t + x7) * 11585); x7 = Lanes.round14((x7 - t) * 11585);
        t = x10; x10 = Lanes.round14((t + x11) * 11585); x11 = Lanes.round14((x11 - t) * 11585);
        t = x14; x14 = Lanes.round14((t + x15) * -11585); x15 = Lanes.round14((t - x15) * 11585);

        out[o] = x0;
        out[o + 4] = -x8;
        out[o + 8] = x12;
        out[o + 12] = -x4;
        out[o + 16] = x6;
        out[o + 20] = x14;
        out[o + 24] = x10;
        out[o + 28] = x2;
        out[o + 32] = x3;
        out[o + 36] = x11;
        out[o + 40] = x15;
        out[o + 44] = x7;
        out[o + 48] = x5;
        out[o + 52] = -x13;
        out[o + 56] = x9;
        out[o + 60] = -x1;
    }

    /** ADST16 with the first 8 inputs, the others are 0. */
    private static void adst16With8(long[] in, int i, long[] out, int o) {
        long x1 = in[i];
        long x3 = in[i + 8];
        long x5 = in[i + 16];
        long x7 = in[i + 24];
        long x8 = in[i + 28];
        long x10 = in[i + 20];
        long x12 = in[i + 12];
        long x14 = in[i + 4];

        long s0 = x1 * 804;
        long s1 = x1 * -16364;
        long s2 = x3 * 3981;
        long s3 = x3 * -15893;
        long s4 = x5 * 7005;
        long s5 = x5 * -14811;
        long s6 = x7 * 9760;
        long s7 = x7 * -13160;
        long s8 = x8 * 11003;
        long s9 = x8 * 12140;
        long s10 = x10 * 8423;
        long s11 = x10 * 14053;
        long s12 = x12 * 5520;
        long s13 = x12 * 15426;
        long s14 = x14 * 2404;
        long s15 = x14 * 16207;
        long x0 = Lanes.round14(s0 + s8);
        x8 = Lanes.round14(s0 - s8);
        x1 = Lanes.round14(s1 + s9);
        long x9 = Lanes.round14(s1 - s9);
        long x2 = Lanes.round14(s2 + s10);
        x10 = Lanes.round14(s2 - s10);
        x3 = Lanes.round14(s3 + s11);
        long x11 = Lanes.round14(s3 - s11);
        long x4 = Lanes.round14(s4 + s12);
        x12 = Lanes.round14(s4 - s12);
        x5 = Lanes.round14(s5 + s13);
        long x13 = Lanes.round14(s5 - s13);
        long x6 = Lanes.round14(s6 + s14);
        x14 = Lanes.round14(s6 - s14);
        x7 = Lanes.round14(s7 + s15);
        long x15 = Lanes.round14(s7 - s15);

        s8 = (x8 * 16069) + (x9 * 3196);
        s9 = (x8 * 3196) - (x9 * 16069);
        s10 = (x10 * 9102) + (x11 * 13623);
        s11 = (x10 * 13623) - (x11 * 9102);
        s12 = (x13 * 16069) - (x12 * 3196);
        s13 = (x12 * 16069) + (x13 * 3196);
        s14 = (x15 * 9102) - (x14 * 13623);
        s15 = (x14 * 9102) + (x15 * 13623);
        long t = x0; x0 = t + x4; x4 = t - x4;
        t = x1; x1 = t + x5; x5 = t - x5;
        t = x2; x2 = t + x6; x6 = t - x6;
        t = x3; x3 = t + x7; x7 = t - x7;
        x8 = Lanes.round14(s8 + s12);
        x12 = Lanes.round14(s8 - s12);
        x9 = Lanes.round14(s9 + s13);
        x13 = Lanes.round14(s9 - s13);
        x10 = Lanes.round14(s10 + s14);
        x14 = Lanes.round14(s10 - s14);
        x11 = Lanes.round14(s11 + s15);
        x15 = Lanes.round14(s11 - s15);

        s4 = (x4 * 15137) + (x5 * 6270);
        s5 = (x4 * 6270) - (x5 * 15137);
        s6 = (x7 * 15137) - (x6 * 6270);
        s7 = (x6 * 15137) + (x7 * 6270);
        s12 = (x12 * 15137) + (x13 * 6270);
        s13 = (x12 * 6270) - (x13 * 15137);
        s14 = (x15 * 15137) - (x14 * 6270);
        s15 = (x14 * 15137) + (x15 * 6270);
        t = x0; x0 = t + x2; x2 = t - x2;
        t = x1; x1 = t + x3; x3 = t - x3;
        x4 = Lanes.round14(s4 + s6);
        x6 = Lanes.round14(s4 - s6);
        x5 = Lanes.round14(s5 + s7);
        x7 = Lanes.round14(s5 - s7);
        t = x8; x8 = t + x10; x10 = t - x10;
        t = x9; x9 = t + x11; x11 = t - x11;
        x12 = Lanes.round14(s12 + s14);
        x14 = Lanes.round14(s12 - s14);
        x13 = Lanes.round14(s13 + s15);
        x15 = Lanes.round14(s13 - s15);

        t = x2; x2 = Lanes.round14((t + x3) * -11585); x3 = Lanes.round14((t - x3) * 11585);
        t = x6; x6 = Lanes.round14((t + x7) * 11585); x7 = Lanes.round14((x7 - t) * 11585);
        t = x10; x10 = Lanes.round14((t + x11) * 11585); x11 = Lanes.round14((x11 - t) * 11585);
        t = x14; x14 = Lanes.round14((t + x15) * -11585); x15 = Lanes.round14((t - x15) * 11585);

        out[o] = x0;
        out[o + 4] = -x8;
        out[o + 8] = x12;
        out[o + 12] = -x4;
        out[o + 16] = x6;
        out[o + 20] = x14;
        out[o + 24] = x10;
        out[o + 28] = x2;
        out[o + 32] = x3;
        out[o + 36] = x11;
        out[o + 40] = x15;
        out[o + 44] = x7;
        out[o + 48] = x5;
        out[o + 52] = -x13;
        out[o + 56] = x9;
        out[o + 60] = -x1;
    }

    /** ADST16 with the first 4 inputs, the others are 0. */
    private static void adst16With4(long[] in, int i, long[] out, int o) {
        long x1 = in[i];
        long x3 = in[i + 8];
        long x12 = in[i + 12];
        long x14 = in[i + 4];

        long s0 = x1 * 804;
        long s1 = x1 * -16364;
        long s2 = x3 * 3981;
        long s3 = x3 * -15893;
        long s12 = x12 * 5520;
        long s13 = x12 * 15426;
        long s14 = x14 * 2404;
        long s15 = x14 * 16207;
        long x0 = Lanes.round14(s0);
        long x8 = x0;
        x1 = Lanes.round14(s1);
        long x9 = x1;
        long x2 = Lanes.round14(s2);
        long x10 = x2;
        x3 = Lanes.round14(s3);
        long x11 = x3;
        long x4 = Lanes.round14(s12);
        x12 = Lanes.round14(-s12);
        long x5 = Lanes.round14(s13);
        long x13 = Lanes.round14(-s13);
        long x6 = Lanes.round14(s14);
        x14 = Lanes.round14(-s14);
        long x7 = Lanes.round14(s15);
        long x15 = Lanes.round14(-s15);

        long s8 = (x8 * 16069) + (x9 * 3196);
        long s9 = (x8 * 3196) - (x9 * 16069);
        long s10 = (x10 * 9102) + (x11 * 13623);
        long s11 = (x10 * 13623) - (x11 * 9102);
        s12 = (x13 * 16069) - (x12 * 3196);
        s13 = (x12 * 16069) + (x13 * 3196);
        s14 = (x15 * 9102) - (x14 * 13623);
        s15 = (x14 * 9102) + (x15 * 13623);
        long t = x0; x0 = t + x4; x4 = t - x4;
        t = x1; x1 = t + x5; x5 = t - x5;
        t = x2; x2 = t + x6; x6 = t - x6;
        t = x3; x3 = t + x7; x7 = t - x7;
        x8 = Lanes.round14(s8 + s12);
        x12 = Lanes.round14(s8 - s12);
        x9 = Lanes.round14(s9 + s13);
        x13 = Lanes.round14(s9 - s13);
        x10 = Lanes.round14(s10 + s14);
        x14 = Lanes.round14(s10 - s14);
        x11 = Lanes.round14(s11 + s15);
        x15 = Lanes.round14(s11 - s15);

        long s4 = (x4 * 15137) + (x5 * 6270);
        long s5 = (x4 * 6270) - (x5 * 15137);
        long s6 = (x7 * 15137) - (x6 * 6270);
        long s7 = (x6 * 15137) + (x7 * 6270);
        s12 = (x12 * 15137) + (x13 * 6270);
        s13 = (x12 * 6270) - (x13 * 15137);
        s14 = (x15 * 15137) - (x14 * 6270);
        s15 = (x14 * 15137) + (x15 * 6270);
        t = x0; x0 = t + x2; x2 = t - x2;
        t = x1; x1 = t + x3; x3 = t - x3;
        x4 = Lanes.round14(s4 + s6);
        x6 = Lanes.round14(s4 - s6);
        x5 = Lanes.round14(s5 + s7);
        x7 = Lanes.round14(s5 - s7);
        t = x8; x8 = t + x10; x10 = t - x10;
        t = x9; x9 = t + x11; x11 = t - x11;
        x12 = Lanes.round14(s12 + s14);
        x14 = Lanes.round14(s12 - s14);
        x13 = Lanes.round14(s13 + s15);
        x15 = Lanes.round14(s13 - s15);

        t = x2; x2 = Lanes.round14((t + x3) * -11585); x3 = Lanes.round14((t - x3) * 11585);
        t = x6; x6 = Lanes.round14((t + x7) * 11585); x7 = Lanes.round14((x7 - t) * 11585);
        t = x10; x10 = Lanes.round14((t + x11) * 11585); x11 = Lanes.round14((x11 - t) * 11585);
        t = x14; x14 = Lanes.round14((t + x15) * -11585); x15 = Lanes.round14((t - x15) * 11585);

        out[o] = x0;
        out[o + 4] = -x8;
        out[o + 8] = x12;
        out[o + 12] = -x4;
        out[o + 16] = x6;
        out[o + 20] = x14;
        out[o + 24] = x10;
        out[o + 28] = x2;
        out[o + 32] = x3;
        out[o + 36] = x11;
        out[o + 40] = x15;
        out[o + 44] = x7;
        out[o + 48] = x5;
        out[o + 52] = -x13;
        out[o + 56] = x9;
        out[o + 60] = -x1;
    }

}
