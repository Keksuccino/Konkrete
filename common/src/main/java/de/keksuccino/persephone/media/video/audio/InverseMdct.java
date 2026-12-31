package de.keksuccino.persephone.media.video.audio;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * The inverse MDCT of Vorbis, AC-3, E-AC-3 and the CELT part of Opus, for one block size. It never changes after it was created, so several decoders can share it.<br><br>
 *
 * For a spectrum X with N bins, the full result has 2 N samples: {@code y[i] = sum of X[k] * cos(pi / N * (i + 0.5 + N / 2) * (k + 0.5))}. Only N of them are different, the others are mirrored copies.
 * With the DCT-IV {@code u[i] = sum of X[k] * cos(pi / N * (i + 0.5) * (k + 0.5))}, the samples from N / 2 to 3 N / 2 are {@code -u[N - 1]} to {@code -u[0]}. So this class only calculates these ones,
 * through a complex FFT with N / 2 points. The first half of them, backwards and negated, is what comes before them, and the second half backwards is what comes behind them.
 */
@ApiStatus.Internal
public final class InverseMdct {

    /** N. */
    private final int length;
    /** cos and sin of -pi / N * (k + 1/8) for every FFT point k, both multiplied with the root of the scale, because they get used before and after the FFT. */
    private final float[] twiddles;
    private final ComplexFft fft;

    /**
     * @param length N, half of the block size: a power of 2 from 8 on, or 30, 60, 120, 240...
     * @param scale Factor for all samples.
     */
    public InverseMdct(int length, double scale) {
        this.length = length;
        this.twiddles = new float[length];
        double root = Math.sqrt(scale);
        for (int i = 0; i < length; i += 2) {
            double angle = (-Math.PI / length) * ((i / 2) + 0.125D);
            this.twiddles[i] = (float) (root * Math.cos(angle));
            this.twiddles[i + 1] = (float) (root * Math.sin(angle));
        }
        this.fft = new ComplexFft(length / 2);
    }

    /**
     * Calculates the rising half of the window that belongs to this transform in Vorbis and Opus. The falling half is the same backwards.
     *
     * @param length How many samples of two blocks overlap.
     */
    public static float @NotNull [] createSlope(int length) {
        float[] slope = new float[length];
        for (int i = 0; i < length; i++) {
            double sine = Math.sin(((i + 0.5D) / length) * (Math.PI / 2.0D));
            slope[i] = (float) Math.sin((Math.PI / 2.0D) * sine * sine);
        }
        return slope;
    }

    /**
     * Turns a spectrum into the samples in the middle of its block. With N as the length from the constructor, N bins go in and N samples come out. The block also has N / 2 samples before and N / 2
     * samples behind them, but those are only mirrored copies. The caller has to make them on its own while it overlaps the blocks, see the description of this class.<br>
     * Several threads can use the same object at the same time, if each of them has its own work array.
     *
     * @param first Index of the first bin in the spectrum.
     * @param step Distance between two bins, for blocks that are interleaved. Otherwise 1.
     * @param output Gets the N samples. Can be the array of the spectrum.
     * @param outputStart Index of the first sample in the output.
     * @param work Scratch memory with at least N values. It must be another array than the spectrum and the output, otherwise values get overwritten before they are used.
     */
    public void transform(float @NotNull [] spectrum, int first, int step, float @NotNull [] output, int outputStart, float @NotNull [] work) {
        if (step == 1) {
            // The same, but much faster. With a constant step, the loop doesn't have to check every single index of the spectrum
            this.rotateInput(spectrum, first, 1, work);
        } else {
            this.rotateInput(spectrum, first, step, work);
        }
        this.fft.transform(work);
        this.rotateOutput(work, output, outputStart);
    }

    /**
     * Overlaps two blocks: applies the windows to the parts that both of them have, and adds them. The mirrored copies, which {@link #transform} leaves out, get made in here. The output can't be one of
     * the inputs.
     *
     * @param previous The result of the transform for the block before.
     * @param previousStart Index of the first of the samples in there that overlap, half as many as the slope has. They end where the block ends.
     * @param current The result of the transform for the current block. The samples that overlap start at index 0 and are also half as many.
     * @param slope The rising half of the window, for example from {@link #createSlope(int)}. Its length is how many samples come out.
     */
    public static void overlap(float @NotNull [] previous, int previousStart, float @NotNull [] current, float @NotNull [] slope, float @NotNull [] output, int outputStart) {
        // From both ends to the middle, because two mirrored samples need the same values
        int last = slope.length - 1;
        int half = slope.length / 2;
        for (int i = 0; i < half; i++) {
            float falling = previous[previousStart + i];
            float rising = current[half - 1 - i];
            float low = slope[i];
            float high = slope[last - i];
            output[outputStart + i] = (falling * high) - (rising * low);
            output[(outputStart + last) - i] = (falling * low) + (rising * high);
        }
    }

    private void rotateInput(float @NotNull [] spectrum, int first, int step, float @NotNull [] work) {
        float[] twiddles = this.twiddles;
        short[] positions = this.fft.inputPositions;
        int low = first;
        int high = first + ((this.length - 1) * step);
        for (int k = 0; k < positions.length; k++) {
            float real = spectrum[low];
            float imaginary = spectrum[high];
            low += 2 * step;
            high -= 2 * step;
            float cos = twiddles[2 * k];
            float sin = twiddles[(2 * k) + 1];
            int position = positions[k];
            work[position] = (real * cos) - (imaginary * sin);
            work[position + 1] = (real * sin) + (imaginary * cos);
        }
    }

    private void rotateOutput(float @NotNull [] work, float @NotNull [] output, int start) {
        float[] twiddles = this.twiddles;
        int last = this.length - 1;
        for (int i = 0; i < last; i += 2) {
            float real = work[i];
            float imaginary = work[i + 1];
            float cos = twiddles[i];
            float sin = twiddles[i + 1];
            // The even values of u are the real parts and the odd ones, backwards, the negated imaginary parts
            output[(start + last) - i] = (imaginary * sin) - (real * cos);
            output[start + i] = (real * sin) + (imaginary * cos);
        }
    }

}
