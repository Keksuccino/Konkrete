package de.keksuccino.persephone.media.video.decoder.grain;

import org.jetbrains.annotations.NotNull;

/**
 * The calculations for whole rows of pixels. There is one implementation per size of a pixel in the memory.<br><br>
 *
 * They are all plain loops with one int of every array per round, and with nothing else inside, so Java can turn them into SIMD code that does 4 to 16 ints at once. An int has 4 pixels with 8 bits, or 2 with more.
 * That only works as long as everything that a loop reads as bytes gets written to an int array, because Java has to know that the arrays don't overlap. And it stops working if there is too much inside of a loop.
 * That's why some of them start with lines like {@code position &= 0xFFFFFFF}. They change nothing, because all positions are smaller, but they prove that calculating indices can't overflow. Then these
 * calculations need less space in the loop. <b>Always measure 8 and 10 bits after changing a loop.</b> If it falls back to normal code, it takes about 5 times as long.<br>
 * All rows get handled in whole ints. The number of ints is always the number of bytes divided by 4, rounded up, so up to 3 bytes behind a row get read and written too.
 */
interface GrainKernels {

    /**
     * Writes the average of every pair of luma pixels, in the format of the pixels. That's the luma value for a chroma plane with half the width. The last pixel of an odd width has no neighbor, so it stays as it is.
     *
     * @param position Index of the first byte of the luma row. Up to 16 bytes behind the row get read.
     * @param target Up to 8 bytes behind the averages get written.
     * @param width Number of luma pixels.
     */
    void average(byte @NotNull [] luma, int position, byte @NotNull [] target, int width);

    /**
     * Mixes two rows of noise, and writes the result into the second one: {@code (upper * upperWeight + lower * lowerWeight + 16) >> 5}, inside of the range of the noise.
     *
     * @param scratch Space for one row.
     */
    void blend(byte @NotNull [] upper, int upperWeight, byte @NotNull [] lower, int lowerWeight, int @NotNull [] scratch, int ints);

    /**
     * Looks up how strong the noise of every pixel is.
     *
     * @param values The values that the strengths belong to, in the format of the pixels.
     * @param strengths Gets the strengths in the format of the pixels.
     */
    void lookUp(@NotNull GrainStrength strength, byte @NotNull [] values, int position, int @NotNull [] strengths, int ints);

    /**
     * The same for chroma planes whose strengths depend on a mix of the luma and the chroma pixels, see {@link PlaneGrain#mixed}.
     */
    void lookUpMixed(@NotNull PlaneGrain grain, byte @NotNull [] luma, int lumaPosition, byte @NotNull [] pixels, int position, int @NotNull [] strengths, int ints);

    /**
     * Adds noise to a row of pixels: {@code pixel + ((strength * noise + half) >> scalingShift)}, inside of the limits of the plane.
     *
     * @param strengths From one of the methods above.
     * @param noise Has a sign, but the same size as the pixels.
     * @param bias Gets added to every finished int.
     */
    void add(@NotNull PlaneGrain grain, int @NotNull [] strengths, byte @NotNull [] pixels, int position, byte @NotNull [] noise, int @NotNull [] target, int ints, int bias);

    /**
     * Does the same without a table, for {@link GrainStrength#straight}.
     *
     * @param values The values that the strengths belong to. For luma, that's the same as the pixels.
     */
    void addStraight(@NotNull PlaneGrain grain, byte @NotNull [] values, int valuePosition, byte @NotNull [] pixels, int position, byte @NotNull [] noise, int @NotNull [] target, int ints, int bias);

}
