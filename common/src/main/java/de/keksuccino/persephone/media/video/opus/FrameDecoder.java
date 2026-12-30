package de.keksuccino.persephone.media.video.opus;

import de.keksuccino.persephone.media.video.audio.InverseMdct;
import de.keksuccino.persephone.media.video.opus.Configuration.Mode;
import de.keksuccino.persephone.media.video.opus.celt.CeltDecoder;
import de.keksuccino.persephone.media.video.opus.silk.SilkDecoder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Decodes the frames of the packets one after another: gives their parts to SILK and CELT, puts the results together, and makes switches between both smooth (RFC 6716, sections 4.4 and 4.5).<br><br>
 *
 * At a switch, one of the two parts has no samples from before that it could go on with. So the encoder adds a redundant CELT frame with 5 ms to the SILK frame before or after the switch, and that one
 * gets mixed with the SILK frame. Without it, the part that was active before makes up 5 ms to mix with. The figures 18 and 19 of the specification show all kinds of switches, and when a part has to
 * forget its state.
 */
final class FrameDecoder {

    /** 5 ms. */
    private static final int TRANSITION_SAMPLES = 240;
    /** 2.5 ms, the overlap of CELT frames. Two signals get mixed over this length, the rest of a transition is only one of them. */
    private static final int FADE_SAMPLES = 120;
    /** The square of the rising half of the CELT window. The square of its falling half is 1 minus this. */
    private static final float[] FADE = createFade();
    /** There is no CELT frame that is longer. Longer gaps get filled in with several pieces. */
    private static final int MAX_CELT_SAMPLES = 960;
    /** The bands below are the ones that SILK has in hybrid frames. */
    private static final int HYBRID_START_BAND = 17;
    /** A CELT frame that only has the flag for silence. */
    private static final byte[] SILENCE = { -1, -1 };

    private final int channels;
    private final RangeDecoder range = new RangeDecoder();
    /** For redundant frames and {@link #SILENCE}. */
    private final RangeDecoder extraRange = new RangeDecoder();
    private final SilkDecoder silk;
    private final CeltDecoder celt;
    /** What gets added to the output of SILK. */
    private final float[][] celtOutput;
    /** What gets mixed with the start or the end of the frame. */
    private final float[][] transition;

    /** The mode of the last frame, or NULL if there is none. */
    @Nullable
    private Mode previousMode;
    private int previousEndBand;
    /** If the last frame ended with a redundant CELT frame, so CELT can go on from there. */
    private boolean endedWithCelt;
    /** The redundant CELT frame of the current SILK or hybrid frame: its size and where it belongs. Both flags are false if there is none. */
    private int redundantBytes;
    private boolean redundantStart;
    private boolean redundantEnd;
    private int finalRange;

    FrameDecoder(int channels) {
        this.channels = channels;
        this.silk = new SilkDecoder(channels);
        this.celt = new CeltDecoder(channels);
        this.celtOutput = new float[channels][MAX_CELT_SAMPLES];
        this.transition = new float[channels][TRANSITION_SAMPLES];
    }

    private static float @NotNull [] createFade() {
        float[] fade = InverseMdct.createSlope(FADE_SAMPLES);
        for (int i = 0; i < FADE_SAMPLES; i++) fade[i] *= fade[i];
        return fade;
    }

    void reset() {
        this.silk.reset();
        this.celt.reset();
        this.previousMode = null;
        this.endedWithCelt = false;
    }

    /**
     * Decodes one frame.
     *
     * @param codedChannels Channels in the packet, 1 or 2.
     * @param output Gets the samples of every channel, with the range of 16-bit samples.
     * @param start Index of the first sample in the output arrays.
     */
    void decode(byte @NotNull [] data, int offset, int size, @NotNull Configuration configuration, int codedChannels, float @NotNull [] @NotNull [] output, int start) {
        this.finalRange = 0;
        if (size <= 1) {
            // Encoders also use a single byte for frames that they leave out. No frame with content is that small
            this.concealFrame(configuration.samples(), output, start);
            return;
        }
        this.range.start(data, offset, size);
        if (configuration.mode() == Mode.CELT) {
            this.decodeCelt(configuration, codedChannels, output, start);
        } else {
            this.decodeSilk(data, offset, configuration, codedChannels, output, start);
        }
        this.previousMode = configuration.mode();
        this.previousEndBand = configuration.endBand();
    }

    private void decodeCelt(@NotNull Configuration configuration, int codedChannels, float @NotNull [] @NotNull [] output, int start) {
        int samples = configuration.samples();
        int transitionSamples = 0;
        if ((this.previousMode != null) && (this.previousMode != Mode.CELT) && !this.endedWithCelt) {
            transitionSamples = Math.min(samples, TRANSITION_SAMPLES);
            this.conceal(transitionSamples, this.transition, 0);
            this.celt.reset();
        }
        this.celt.decode(this.range, codedChannels, 0, configuration.endBand(), samples, output, start);
        if (transitionSamples > 0) this.startWithTransition(transitionSamples, output, start);
        this.endedWithCelt = false;
        this.finalRange = this.range.getFinalRange();
    }

    /**
     * Decodes SILK and hybrid frames.
     */
    private void decodeSilk(byte @NotNull [] data, int offset, @NotNull Configuration configuration, int codedChannels, float @NotNull [] @NotNull [] output, int start) {
        RangeDecoder range = this.range;
        int samples = configuration.samples();
        boolean afterCelt = this.previousMode == Mode.CELT;
        if (afterCelt) this.silk.reset();
        this.silk.decode(range, codedChannels, configuration.silkSampleRate(), samples, output, start);

        boolean hybrid = configuration.mode() == Mode.HYBRID;
        boolean intact = this.readRedundancy(hybrid);
        int redundantOffset = offset + range.getSize();
        boolean transition = afterCelt;
        if (this.redundantStart) {
            this.decodeRedundantFrame(data, redundantOffset, configuration, codedChannels);
            // Behind a SILK frame without a redundant one, this one has nothing to go on with. That happens when packets are missing
            transition = (this.previousMode != Mode.SILK) || this.endedWithCelt;
        } else if (afterCelt) {
            this.conceal(TRANSITION_SAMPLES, this.transition, 0);
        }

        if (hybrid) {
            if ((this.previousMode != Mode.HYBRID) && !this.endedWithCelt) this.celt.reset();
            if (intact) {
                this.celt.decode(range, codedChannels, HYBRID_START_BAND, configuration.endBand(), samples, this.celtOutput, 0);
            } else {
                this.celt.conceal(HYBRID_START_BAND, configuration.endBand(), samples, this.celtOutput, 0);
            }
            add(this.celtOutput, output, start, samples);
        } else if ((this.previousMode == Mode.HYBRID) && !(this.endedWithCelt && this.redundantStart)) {
            // The high frequencies of the last frame still have to fade out. A redundant frame that goes on from another one already has them
            this.extraRange.start(SILENCE, 0, SILENCE.length);
            this.celt.decode(this.extraRange, codedChannels, 0, configuration.endBand(), FADE_SAMPLES, this.celtOutput, 0);
            add(this.celtOutput, output, start, FADE_SAMPLES);
        }
        if (transition) this.startWithTransition(TRANSITION_SAMPLES, output, start);

        this.endedWithCelt = this.redundantEnd;
        if (this.redundantEnd) {
            this.celt.reset();
            this.decodeRedundantFrame(data, redundantOffset, configuration, codedChannels);
            int fadeStart = (start + samples) - FADE_SAMPLES;
            for (int channel = 0; channel < this.channels; channel++) {
                fade(output[channel], fadeStart, this.transition[channel], TRANSITION_SAMPLES - FADE_SAMPLES, output[channel], fadeStart);
            }
        }
        this.finalRange = intact ? (this.finalRange ^ range.getFinalRange()) : 0;
    }

    /**
     * Finds out if there is a redundant CELT frame behind the SILK part (sections 4.5.1.1 to 4.5.1.3), and separates it from the rest of the frame.
     *
     * @return False if the frame is broken, so that there is nothing useful behind its SILK part.
     */
    private boolean readRedundancy(boolean hybrid) {
        RangeDecoder range = this.range;
        this.redundantStart = false;
        this.redundantEnd = false;
        int freeBits = (range.getSize() * 8) - range.getUsedBits();
        boolean redundant = hybrid ? ((freeBits >= 37) && range.readFlag(12)) : (freeBits >= 17);
        if (!redundant) return true;
        boolean start = range.readFlag(1);
        int bytes = hybrid ? (2 + range.readUniform(256)) : Integer.MAX_VALUE;
        int freeBytes = ((range.getSize() * 8) - range.getUsedBits()) / 8;
        if (hybrid && (bytes > freeBytes)) return false;
        this.redundantBytes = Math.min(bytes, freeBytes);
        this.redundantStart = start;
        this.redundantEnd = !start;
        range.removeEnd(this.redundantBytes);
        return true;
    }

    /**
     * Decodes the redundant CELT frame with 5 ms that {@link #readRedundancy(boolean)} found behind the SILK part, to {@link #transition} (section 4.5.1.4).
     *
     * @param offset Where the redundant frame starts in the data.
     */
    private void decodeRedundantFrame(byte @NotNull [] data, int offset, @NotNull Configuration configuration, int codedChannels) {
        this.extraRange.start(data, offset, this.redundantBytes);
        this.celt.decode(this.extraRange, codedChannels, 0, configuration.endBand(), TRANSITION_SAMPLES, this.transition, 0);
        this.finalRange ^= this.extraRange.getFinalRange();
    }

    /**
     * Replaces the start of the frame with the transition, whose last part gets mixed with the frame.
     */
    private void startWithTransition(int samples, float @NotNull [] @NotNull [] output, int start) {
        int fadeStart = samples - FADE_SAMPLES;
        for (int channel = 0; channel < this.channels; channel++) {
            System.arraycopy(this.transition[channel], 0, output[channel], start, fadeStart);
            fade(this.transition[channel], fadeStart, output[channel], start + fadeStart, output[channel], start + fadeStart);
        }
    }

    /**
     * Fades from one signal to another one.
     */
    private static void fade(float @NotNull [] from, int fromStart, float @NotNull [] to, int toStart, float @NotNull [] output, int outputStart) {
        for (int i = 0; i < FADE_SAMPLES; i++) {
            output[outputStart + i] = ((1.0F - FADE[i]) * from[fromStart + i]) + (FADE[i] * to[toStart + i]);
        }
    }

    private static void add(float @NotNull [] @NotNull [] source, float @NotNull [] @NotNull [] target, int targetStart, int samples) {
        for (int channel = 0; channel < source.length; channel++) {
            float[] from = source[channel];
            float[] to = target[channel];
            for (int i = 0; i < samples; i++) to[targetStart + i] += from[i];
        }
    }

    /**
     * Fills in a frame that is empty. Its own mode doesn't matter, because what was active before goes on.
     */
    private void concealFrame(int samples, float @NotNull [] @NotNull [] output, int start) {
        int position = 0;
        while (position < samples) {
            int length = Math.min(samples - position, MAX_CELT_SAMPLES);
            this.conceal(length, output, start + position);
            position += length;
        }
        if (this.endedWithCelt) this.previousMode = Mode.CELT;
        this.endedWithCelt = false;
    }

    /**
     * Makes up the sound for a missing frame, or for a switch without a redundant frame (section 4.4). What was active last goes on: SILK, CELT, or both after a hybrid frame. Without any frame
     * before, it's silence.
     *
     * @param samples Length of a CELT frame: 120, 240, 480 or 960.
     * @param output Gets the samples. They replace what is there.
     * @param start Where to start in the output arrays.
     */
    private void conceal(int samples, float @NotNull [] @NotNull [] output, int start) {
        if (this.previousMode == null) {
            for (float[] channel : output) Arrays.fill(channel, start, start + samples, 0.0F);
        } else if (this.endedWithCelt || (this.previousMode == Mode.CELT)) {
            this.celt.conceal(0, this.previousEndBand, samples, output, start);
        } else {
            this.silk.conceal(samples, output, start);
            if (this.previousMode == Mode.HYBRID) {
                this.celt.conceal(HYBRID_START_BAND, this.previousEndBand, samples, this.celtOutput, 0);
                add(this.celtOutput, output, start, samples);
            }
        }
    }

    /**
     * The state of the range decoder after the last frame, combined with the one of its redundant frame. It's 0 if the frame was empty. Encoders know this number too, so it's the best check for tests.
     */
    int getFinalRange() {
        return this.finalRange;
    }

}
