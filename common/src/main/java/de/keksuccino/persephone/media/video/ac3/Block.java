package de.keksuccino.persephone.media.video.ac3;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * What the last steps of decoding need to know about a block, except for its spectrums. {@link FrameReader} reads it, and {@link FrameSynthesis} uses it when the whole frame is read.
 */
final class Block {

    /** The bands for rematrixing (table 6.25): the first bin of every band, and the end of the last one. */
    static final int[] REMATRIXING_BANDS = { 13, 25, 37, 61, 253 };

    /** blksw, if the block of a channel consists of two short ones, with their bins interleaved. Always false for low frequencies. */
    final boolean[] shortBlocks = new boolean[FrameReader.MAX_CHANNELS];
    /** dithflag, if bins without a mantissa get filled with noise. Always false for low frequencies. */
    final boolean[] noisy = new boolean[FrameReader.MAX_CHANNELS];
    /** The volume from the dynamic range control. Only the two programs of {@link ChannelMode#TWO_PROGRAMS} have different ones. */
    final float[] gains = new float[2];
    /** In which bands the two channels of a stereo frame are the sum and the difference of left and right. */
    final boolean[] rematrixed = new boolean[REMATRIXING_BANDS.length - 1];
    /** How many of these bands the block has. The flags of the others can be old. */
    int rematrixingBands;
    /** The bin behind the last one that both channels of a stereo frame have on their own. */
    int rematrixingEnd;
    final Coupling coupling = new Coupling();
    final SpectralExtension extension = new SpectralExtension();

    /**
     * For the first block of a frame. Frames don't depend on each other.
     */
    void reset() {
        Arrays.fill(this.gains, 1.0F);
        Arrays.fill(this.rematrixed, false);
        this.coupling.reset();
        this.extension.reset();
    }

    /**
     * For all other blocks. They only have what is different from the block before.
     */
    void copyFrom(@NotNull Block previous) {
        System.arraycopy(previous.gains, 0, this.gains, 0, this.gains.length);
        System.arraycopy(previous.rematrixed, 0, this.rematrixed, 0, this.rematrixed.length);
        this.coupling.copyFrom(previous.coupling);
        this.extension.copyFrom(previous.extension);
    }

}
