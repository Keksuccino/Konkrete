package de.keksuccino.persephone.media.video.av1.filter;

import static de.keksuccino.persephone.media.video.av1.filter.CdefLanes.*;

/**
 * The constrain function of CDEF (section 7.15.3 of the specification) for long rows of pixels. It decides how much a neighbor changes a pixel:
 * {@code min(|difference|, max(0, strength - (|difference| >> shift)))} with the sign of the difference. So small differences count completely, and larger ones less and
 * less until they don't count at all. That keeps real edges sharp.<br><br>
 *
 * The JIT compiler turns these loops into vector instructions, like all other loops over long arrays in the CDEF classes. That only works while the loops are long enough,
 * don't get much larger than they are, use few arrays, and the same index for all of them. Even {@code array[i + 1]} or a second tap in the same loop stops it, and every
 * Java version gives up at another point. So check the machine code of Java 17, 21 and 25 on x86 and ARM after changing any of them.<br>
 * Differences are {@code neighbor - pixel + 127}, so the highest bit of a lane tells if the neighbor is higher.
 */
final class CdefTaps {

    private CdefTaps() {
    }

    /**
     * Calculates the shift in {@code strength - (|difference| >> shift)}, see {@link CdefTaps} (dampingAdj of the specification). The higher it is, the larger the
     * differences are that still count.
     *
     * @param strength Must not be 0, because the calculation needs its logarithm. Taps with a strength of 0 have to be left out.
     */
    static int shift(int strength, int damping) {
        return Math.max(0, damping - (31 - Integer.numberOfLeadingZeros(strength)));
    }

    /**
     * The part of {@code strength - (|difference| >> shift)} that is the same for all pixels, in all lanes: {@code 128 + strength - (255 >> shift)}. {@link #constrain}
     * and {@link #add} have to get called with the same shift, otherwise their results are wrong.
     */
    static long bias(int strength, int shift) {
        return ONES * (128 + strength - (255 >> shift));
    }

    /**
     * {@code target = constrain(differences) + offset}, see {@link CdefTaps} for the formula. The results are signed lanes, so the offset has to be large enough if
     * anything else than + and - happens to them afterwards.
     *
     * @param biases {@link #bias} for every long.
     * @param shift The result of {@link #shift}.
     */
    static void constrain(long[] differences, long[] biases, long[] target, int start, int end, int shift, long offset) {
        long shiftMask = ONES * (255 >> shift);
        for (int i = start; i < end; i++) {
            long difference = differences[i];
            long positive = (difference >>> 7) & ONES;
            // 127 in lanes with a positive difference, otherwise 128
            long side = HIGH - positive;
            // 255 - |difference|
            long inverted = (difference ^ side) - positive;
            // max(0, strength - (|difference| >> shift))
            long limit = above128(biases[i] + ((inverted >>> shift) & shiftMask));
            // The smaller one of |difference| and limit
            long result = limit - above128(limit + inverted - LOW);
            // With the sign of the difference
            target[i] = offset + side - (result ^ side);
        }
    }

    /** {@code sums += constrain(differences)}, the same as {@link #constrain} for the other taps of a sum. */
    static void add(long[] differences, long[] biases, long[] sums, int start, int end, int shift) {
        long shiftMask = ONES * (255 >> shift);
        for (int i = start; i < end; i++) {
            long difference = differences[i];
            long positive = (difference >>> 7) & ONES;
            long side = HIGH - positive;
            long inverted = (difference ^ side) - positive;
            long limit = above128(biases[i] + ((inverted >>> shift) & shiftMask));
            long result = limit - above128(limit + inverted - LOW);
            sums[i] += side - (result ^ side);
        }
    }

    /**
     * Calculates the differences between any two rows of pixels. Differences that don't fit into 8 bits become 0 or 128. That's fine, because constrain is 0 for all
     * differences above 120.
     */
    static void subtract(long[] neighbors, long[] pixels, long[] target, int start, int end) {
        for (int i = start; i < end; i++) {
            long neighbor = neighbors[i];
            long pixel = pixels[i];
            long differentHighBits = (neighbor ^ pixel) & HIGH;
            long difference = ((neighbor & LOW) + (LOW - (pixel & LOW))) ^ differentHighBits;
            // If the highest bits differ, the one of the neighbor tells the sign. The difference is too large if it has the wrong sign.
            long tooLarge = differentHighBits & (difference ^ neighbor);
            target[i] = difference | (tooLarge - (tooLarge >>> 7));
        }
    }

}
