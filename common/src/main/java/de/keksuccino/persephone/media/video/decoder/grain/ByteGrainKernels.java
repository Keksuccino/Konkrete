package de.keksuccino.persephone.media.video.decoder.grain;

import org.jetbrains.annotations.NotNull;

import static de.keksuccino.persephone.media.util.ByteAccess.INTS;
import static de.keksuccino.persephone.media.util.ByteAccess.LONGS;

/**
 * The kernels for 8-bit video, which has one byte per pixel, so four pixels in every int.<br>
 * The large loops only do every second pixel, first the ones with even numbers and then the others. All four at once would need more registers than most processors have, and Java stops making SIMD code of such loops.
 */
final class ByteGrainKernels implements GrainKernels {

    /** Every second of the eight pixels in a long. */
    private static final long EVEN = 0x00FF00FF00FF00FFL;
    /** The number 1 for four pixels with 16 bits. */
    private static final long ONES = 0x0001000100010001L;

    /** The finished pixels with odd numbers. */
    private int[] odd = new int[0];

    @Override
    public void average(byte @NotNull [] luma, int position, byte @NotNull [] target, int width) {
        for (int x = 0; x < width; x += 16) {
            long left = averageFour((long) LONGS.get(luma, position + x));
            long right = averageFour((long) LONGS.get(luma, position + x + 8));
            LONGS.set(target, x >> 1, left | (right << 32));
        }
        if ((width & 1) != 0) target[width >> 1] = luma[position + width - 1];
    }

    /**
     * The averages of four pairs of pixels in the lower 4 bytes.
     */
    private static long averageFour(long pixels) {
        long lanes = (((pixels & EVEN) + ((pixels >>> 8) & EVEN) + ONES) >>> 1) & EVEN;
        lanes = (lanes | (lanes >>> 8)) & 0x0000FFFF0000FFFFL;
        return (lanes | (lanes >>> 16)) & 0xFFFFFFFFL;
    }

    @Override
    public void blend(byte @NotNull [] upper, int upperWeight, byte @NotNull [] lower, int lowerWeight, int @NotNull [] scratch, int ints) {
        blendSamples(upper, upperWeight, lower, lowerWeight, scratch, ints);
        for (int i = 0; i < ints; i++) INTS.set(lower, 4 * i, scratch[i]);
    }

    private static void blendSamples(byte[] upper, int upperWeight, byte[] lower, int lowerWeight, int[] target, int ints) {
        ints &= 0xFFFF;
        for (int i = 0; i < ints; i++) {
            int a = (int) INTS.get(upper, 4 * i);
            int b = (int) INTS.get(lower, 4 * i);
            int first = blend((a << 24) >> 24, upperWeight, (b << 24) >> 24, lowerWeight);
            int second = blend((a << 16) >> 24, upperWeight, (b << 16) >> 24, lowerWeight);
            int third = blend((a << 8) >> 24, upperWeight, (b << 8) >> 24, lowerWeight);
            int fourth = blend(a >> 24, upperWeight, b >> 24, lowerWeight);
            target[i] = (first & 0xFF) | ((second & 0xFF) << 8) | ((third & 0xFF) << 16) | (fourth << 24);
        }
    }

    private static int blend(int upper, int upperWeight, int lower, int lowerWeight) {
        return Math.max(-128, Math.min(127, ((upper * upperWeight) + (lower * lowerWeight) + 16) >> 5));
    }

    @Override
    public void lookUp(@NotNull GrainStrength strength, byte @NotNull [] values, int position, int @NotNull [] strengths, int ints) {
        char[] pairs = strength.pairs;
        // The mask changes nothing, but with it, the JIT compiler knows that the indices are always inside of the table
        int mask = pairs.length - 1;
        for (int i = 0; i < ints; i++) {
            int four = (int) INTS.get(values, position + (4 * i));
            strengths[i] = pairs[four & mask] | (pairs[(four >>> 16) & mask] << 16);
        }
    }

    @Override
    public void lookUpMixed(@NotNull PlaneGrain grain, byte @NotNull [] luma, int lumaPosition, byte @NotNull [] pixels, int position, int @NotNull [] strengths, int ints) {
        int[] table = grain.strength.table;
        for (int i = 0; i < ints; i++) {
            int four = 0;
            for (int j = 0; j < 4; j++) {
                int value = grain.mix(luma[lumaPosition + (4 * i) + j] & 0xFF, pixels[position + (4 * i) + j] & 0xFF, 255);
                four |= table[value] << (8 * j);
            }
            strengths[i] = four;
        }
    }

    @Override
    public void add(@NotNull PlaneGrain grain, int @NotNull [] strengths, byte @NotNull [] pixels, int position, byte @NotNull [] noise, int @NotNull [] target, int ints, int bias) {
        int[] odd = this.getOdd(ints);
        addEven(strengths, pixels, position, noise, target, ints, grain.scalingShift, grain.min, grain.max);
        addOdd(strengths, pixels, position, noise, odd, ints, grain.scalingShift, grain.min, grain.max);
        combine(target, odd, ints, bias);
    }

    private static void addEven(int[] strengths, byte[] pixels, int position, byte[] noise, int[] target, int ints, int shift, int min, int max) {
        position &= 0xFFFFFFF;
        ints &= 0xFFFF;
        int half = 1 << (shift - 1);
        for (int i = 0; i < ints; i++) {
            int strength = strengths[i];
            int four = (int) INTS.get(pixels, position + (4 * i));
            int samples = (int) INTS.get(noise, 4 * i);
            int first = (four & 0xFF) + ((((strength & 0xFF) * ((samples << 24) >> 24)) + half) >> shift);
            int third = ((four >>> 16) & 0xFF) + (((((strength >>> 16) & 0xFF) * ((samples << 8) >> 24)) + half) >> shift);
            target[i] = Math.max(min, Math.min(max, first)) | (Math.max(min, Math.min(max, third)) << 16);
        }
    }

    private static void addOdd(int[] strengths, byte[] pixels, int position, byte[] noise, int[] target, int ints, int shift, int min, int max) {
        position &= 0xFFFFFFF;
        ints &= 0xFFFF;
        int half = 1 << (shift - 1);
        for (int i = 0; i < ints; i++) {
            int strength = strengths[i];
            int four = (int) INTS.get(pixels, position + (4 * i));
            int samples = (int) INTS.get(noise, 4 * i);
            int second = ((four >>> 8) & 0xFF) + (((((strength >>> 8) & 0xFF) * ((samples << 16) >> 24)) + half) >> shift);
            int fourth = (four >>> 24) + ((((strength >>> 24) * (samples >> 24)) + half) >> shift);
            target[i] = Math.max(min, Math.min(max, second)) | (Math.max(min, Math.min(max, fourth)) << 16);
        }
    }

    @Override
    public void addStraight(@NotNull PlaneGrain grain, byte @NotNull [] values, int valuePosition, byte @NotNull [] pixels, int position, byte @NotNull [] noise, int @NotNull [] target, int ints, int bias) {
        int[] odd = this.getOdd(ints);
        GrainStrength line = grain.strength;
        addStraightEven(values, valuePosition, pixels, position, noise, target, ints, line.slope, line.start, grain.scalingShift, grain.min, grain.max);
        addStraightOdd(values, valuePosition, pixels, position, noise, odd, ints, line.slope, line.start, grain.scalingShift, grain.min, grain.max);
        combine(target, odd, ints, bias);
    }

    private static void addStraightEven(byte[] values, int valuePosition, byte[] pixels, int position, byte[] noise, int[] target, int ints, int slope, int start, int shift, int min, int max) {
        valuePosition &= 0xFFFFFFF;
        position &= 0xFFFFFFF;
        ints &= 0xFFFF;
        int half = 1 << (shift - 1);
        for (int i = 0; i < ints; i++) {
            int value = (int) INTS.get(values, valuePosition + (4 * i));
            int four = (int) INTS.get(pixels, position + (4 * i));
            int samples = (int) INTS.get(noise, 4 * i);
            int firstStrength = (((value & 0xFF) * slope) + start) >> 16;
            int thirdStrength = ((((value >>> 16) & 0xFF) * slope) + start) >> 16;
            int first = (four & 0xFF) + (((firstStrength * ((samples << 24) >> 24)) + half) >> shift);
            int third = ((four >>> 16) & 0xFF) + (((thirdStrength * ((samples << 8) >> 24)) + half) >> shift);
            target[i] = Math.max(min, Math.min(max, first)) | (Math.max(min, Math.min(max, third)) << 16);
        }
    }

    private static void addStraightOdd(byte[] values, int valuePosition, byte[] pixels, int position, byte[] noise, int[] target, int ints, int slope, int start, int shift, int min, int max) {
        valuePosition &= 0xFFFFFFF;
        position &= 0xFFFFFFF;
        ints &= 0xFFFF;
        int half = 1 << (shift - 1);
        for (int i = 0; i < ints; i++) {
            int value = (int) INTS.get(values, valuePosition + (4 * i));
            int four = (int) INTS.get(pixels, position + (4 * i));
            int samples = (int) INTS.get(noise, 4 * i);
            int secondStrength = ((((value >>> 8) & 0xFF) * slope) + start) >> 16;
            int fourthStrength = (((value >>> 24) * slope) + start) >> 16;
            int second = ((four >>> 8) & 0xFF) + (((secondStrength * ((samples << 16) >> 24)) + half) >> shift);
            int fourth = (four >>> 24) + (((fourthStrength * (samples >> 24)) + half) >> shift);
            target[i] = Math.max(min, Math.min(max, second)) | (Math.max(min, Math.min(max, fourth)) << 16);
        }
    }

    private static void combine(int[] even, int[] odd, int ints, int bias) {
        ints &= 0xFFFF;
        for (int i = 0; i < ints; i++) even[i] = (even[i] | (odd[i] << 8)) + bias;
    }

    private int[] getOdd(int ints) {
        if (this.odd.length < ints) this.odd = new int[ints];
        return this.odd;
    }

}
