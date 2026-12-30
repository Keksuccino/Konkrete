package de.keksuccino.persephone.media.video.decoder.grain;

import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;
import static de.keksuccino.persephone.media.util.ByteAccess.SHORTS;

/**
 * The kernels for video with 10 or 12 bits, which has two bytes per pixel, so two pixels in every int. No calculation needs more than 25 bits: strengths have 8 bits and noise has up to 12 with its sign.
 */
final class ShortGrainKernels implements GrainKernels {

    /** Every second of the four pixels in a long. */
    private static final long EVEN = 0x0000FFFF0000FFFFL;
    /** The number 1 for four pixels. */
    private static final long ONES = 0x0001000100010001L;

    private final int maxNoise;
    private final int maxValue;

    /**
     * @param bitDepth 10 or 12.
     */
    ShortGrainKernels(int bitDepth) {
        this.maxNoise = (1 << (bitDepth - 1)) - 1;
        this.maxValue = (1 << bitDepth) - 1;
    }

    @Override
    public void average(byte @NotNull [] luma, int position, byte @NotNull [] target, int width) {
        for (int x = 0; x < width; x += 8) {
            long left = (long) LONGS.get(luma, position + (2 * x));
            long right = (long) LONGS.get(luma, position + (2 * x) + 8);
            // The first pixels of the pairs 0, 2, 1, 3 plus the second ones, so the average of pair 1 and 2 have to switch their places afterwards
            long sums = ((left & EVEN) | ((right & EVEN) << 16)) + (((left >>> 16) & EVEN) | (right & ~EVEN)) + ONES;
            long averages = (sums >>> 1) & (ONES * 0x7FFF);
            LONGS.set(target, x, (averages & 0xFFFF00000000FFFFL) | ((averages & 0xFFFF0000L) << 16) | ((averages >>> 16) & 0xFFFF0000L));
        }
        if ((width & 1) != 0) SHORTS.set(target, width - 1, (short) SHORTS.get(luma, position + (2 * width) - 2));
    }

    @Override
    public void blend(byte @NotNull [] upper, int upperWeight, byte @NotNull [] lower, int lowerWeight, int @NotNull [] scratch, int ints) {
        blendSamples(upper, upperWeight, lower, lowerWeight, scratch, ints, -this.maxNoise - 1, this.maxNoise);
        for (int i = 0; i < ints; i++) INTS.set(lower, 4 * i, scratch[i]);
    }

    private static void blendSamples(byte[] upper, int upperWeight, byte[] lower, int lowerWeight, int[] target, int ints, int min, int max) {
        ints &= 0xFFFF;
        for (int i = 0; i < ints; i++) {
            int a = (int) INTS.get(upper, 4 * i);
            int b = (int) INTS.get(lower, 4 * i);
            int first = Math.max(min, Math.min(max, ((((a << 16) >> 16) * upperWeight) + (((b << 16) >> 16) * lowerWeight) + 16) >> 5));
            int second = Math.max(min, Math.min(max, (((a >> 16) * upperWeight) + ((b >> 16) * lowerWeight) + 16) >> 5));
            target[i] = (first & 0xFFFF) | (second << 16);
        }
    }

    @Override
    public void lookUp(@NotNull GrainStrength strength, byte @NotNull [] values, int position, int @NotNull [] strengths, int ints) {
        int[] table = strength.table;
        // The mask changes nothing, but with it, the JIT compiler knows that the indices are always inside of the table
        int mask = table.length - 1;
        for (int i = 0; i < ints; i++) {
            int pair = (int) INTS.get(values, position + (4 * i));
            strengths[i] = table[pair & mask] | (table[(pair >>> 16) & mask] << 16);
        }
    }

    @Override
    public void lookUpMixed(@NotNull PlaneGrain grain, byte @NotNull [] luma, int lumaPosition, byte @NotNull [] pixels, int position, int @NotNull [] strengths, int ints) {
        int[] table = grain.strength.table;
        for (int i = 0; i < ints; i++) {
            int values = (int) INTS.get(luma, lumaPosition + (4 * i));
            int pair = (int) INTS.get(pixels, position + (4 * i));
            int first = table[grain.mix(values & 0xFFFF, pair & 0xFFFF, this.maxValue)];
            int second = table[grain.mix(values >>> 16, pair >>> 16, this.maxValue)];
            strengths[i] = first | (second << 16);
        }
    }

    @Override
    public void add(@NotNull PlaneGrain grain, int @NotNull [] strengths, byte @NotNull [] pixels, int position, byte @NotNull [] noise, int @NotNull [] target, int ints, int bias) {
        add(strengths, pixels, position, noise, target, ints, grain.scalingShift, grain.min, grain.max, bias);
    }

    private static void add(int[] strengths, byte[] pixels, int position, byte[] noise, int[] target, int ints, int shift, int min, int max, int bias) {
        position &= 0xFFFFFFF;
        ints &= 0xFFFF;
        int half = 1 << (shift - 1);
        for (int i = 0; i < ints; i++) {
            int strength = strengths[i];
            int pair = (int) INTS.get(pixels, position + (4 * i));
            int samples = (int) INTS.get(noise, 4 * i);
            int first = (pair & 0xFFFF) + ((((strength & 0xFFFF) * ((samples << 16) >> 16)) + half) >> shift);
            int second = (pair >>> 16) + ((((strength >>> 16) * (samples >> 16)) + half) >> shift);
            target[i] = (Math.max(min, Math.min(max, first)) | (Math.max(min, Math.min(max, second)) << 16)) + bias;
        }
    }

    @Override
    public void addStraight(@NotNull PlaneGrain grain, byte @NotNull [] values, int valuePosition, byte @NotNull [] pixels, int position, byte @NotNull [] noise, int @NotNull [] target, int ints, int bias) {
        GrainStrength line = grain.strength;
        addStraight(values, valuePosition, pixels, position, noise, target, ints, line.rounding, line.extraBits, line.slope, line.start, grain.scalingShift, grain.min, grain.max, bias);
    }

    private static void addStraight(byte[] values, int valuePosition, byte[] pixels, int position, byte[] noise, int[] target, int ints, int rounding, int extraBits, int slope, int start, int shift, int min, int max, int bias) {
        valuePosition &= 0xFFFFFFF;
        position &= 0xFFFFFFF;
        ints &= 0xFFFF;
        int half = 1 << (shift - 1);
        for (int i = 0; i < ints; i++) {
            int value = (int) INTS.get(values, valuePosition + (4 * i));
            int pair = (int) INTS.get(pixels, position + (4 * i));
            int samples = (int) INTS.get(noise, 4 * i);
            int firstStrength = ((((value & 0xFFFF) + rounding) >> extraBits) * slope + start) >> 16;
            int secondStrength = ((((value >>> 16) + rounding) >> extraBits) * slope + start) >> 16;
            int first = (pair & 0xFFFF) + (((firstStrength * ((samples << 16) >> 16)) + half) >> shift);
            int second = (pair >>> 16) + (((secondStrength * (samples >> 16)) + half) >> shift);
            target[i] = (Math.max(min, Math.min(max, first)) | (Math.max(min, Math.min(max, second)) << 16)) + bias;
        }
    }

}
