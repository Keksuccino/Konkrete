package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.InverseMdct;
import de.keksuccino.persephone.media.video.audio.KaiserWindow;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Turns the spectrums of the blocks into samples (section 6.9 of the specification).<br><br>
 *
 * A block has 512 samples, and its first half overlaps with the second half of the block before. So every block gives 256 finished samples. It can also consist of two short blocks with 256 samples
 * each, for sudden loud sounds. They are arranged in a way that nothing else has to change: the two halves of a block have the same symmetry in both cases. In the first half, the samples from the
 * end to the middle are the negated ones from the start to the middle, and in the second half, they are the same ones. That's exactly what {@link InverseMdct} leaves out. Its result has the inner
 * parts of both halves for a long block, and each of the short blocks gives one of them.
 */
final class BlockSynthesis {

    /** The number of new samples in every block. */
    static final int BLOCK_SAMPLES = 256;

    private static final int HALF = BLOCK_SAMPLES / 2;
    /** A factor of 2 belongs to the format. The rest is for the range of 16-bit samples. */
    private static final double SCALE = 2.0D * 32768.0D;
    /**
     * The first half of the window, the second one is the same backwards. All of it is negated, because the transform of AC-3 has the opposite sign of the one in {@link InverseMdct} (section
     * 7.2.3.2).
     */
    private static final float[] WINDOW = createWindow();

    private final InverseMdct longMdct = new InverseMdct(BLOCK_SAMPLES, SCALE);
    private final InverseMdct shortMdct = new InverseMdct(HALF, SCALE);
    /** The inner part of the second half of the last block, for every channel. */
    private final float[][] previous = new float[BlockDecoder.MAX_CHANNELS][HALF];
    private final float[] block = new float[BLOCK_SAMPLES];
    private final float[] work = new float[BLOCK_SAMPLES];

    /**
     * The specification has a table (6.33) with only 5 decimal places. The formula behind it is a Kaiser-Bessel derived window with an alpha of 5, which gives all values of the table when they get
     * rounded.
     */
    private static float @NotNull [] createWindow() {
        double[] sums = new double[BLOCK_SAMPLES + 1];
        double sum = 0.0D;
        for (int i = 0; i <= BLOCK_SAMPLES; i++) {
            sum += KaiserWindow.getValue(((2.0D * i) / BLOCK_SAMPLES) - 1.0D, 5.0D * Math.PI);
            sums[i] = sum;
        }
        float[] window = new float[BLOCK_SAMPLES];
        for (int i = 0; i < BLOCK_SAMPLES; i++) window[i] = (float) -Math.sqrt(sums[i] / sum);
        return window;
    }

    /**
     * Forgets the last block. The next one fades in then.
     */
    void reset() {
        for (float[] half : this.previous) Arrays.fill(half, 0.0F);
    }

    /**
     * Calculates the samples of the next block of a channel.
     *
     * @param shortBlocks If the spectrum has two short blocks, with their bins interleaved.
     * @param output Gets {@link #BLOCK_SAMPLES} samples, with the range of 16-bit samples.
     * @param start Index of the first sample in the output.
     */
    void write(int channel, float @NotNull [] spectrum, boolean shortBlocks, float @NotNull [] output, int start) {
        if (shortBlocks) {
            this.shortMdct.transform(spectrum, 0, 2, this.block, 0, this.work);
            this.shortMdct.transform(spectrum, 1, 2, this.block, HALF, this.work);
        } else {
            this.longMdct.transform(spectrum, 0, 1, this.block, 0, this.work);
        }
        InverseMdct.overlap(this.previous[channel], 0, this.block, WINDOW, output, start);
        System.arraycopy(this.block, HALF, this.previous[channel], 0, HALF);
    }

}
