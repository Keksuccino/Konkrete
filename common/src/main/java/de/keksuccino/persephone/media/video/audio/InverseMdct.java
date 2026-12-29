package de.keksuccino.persephone.media.video.audio;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * The inverse MDCT of Vorbis and of the CELT part of Opus, for one block size. It never changes after it was created, so several decoders can share it.<br><br>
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
     * Calculates the rising half of the window that belongs to this transform in both codecs. The falling half is the same backwards.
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
     * Writes the N samples from N / 2 to 3 N / 2.
     *
     * @param first The first bin in the spectrum.
     * @param step Distance between two bins, for blocks that are interleaved.
     * @param output Can be the array of the spectrum.
     * @param work Scratch memory with at least N values.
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
