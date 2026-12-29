package de.keksuccino.persephone.media.video.opus.silk;

import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Decodes the SILK part of Opus frames (RFC 6716, section 4.2), which is made for speech.<br><br>
 *
 * An Opus frame has one to three SILK frames for every channel. Stereo is stored as a mid and a side channel. This class knows the order of the frames, {@link SilkChannel} decodes them,
 * {@link StereoUnmixer} converts them to left and right, and {@link Resampler} converts the result to the sample rate of the output.
 */
public final class SilkDecoder {

    /** Subframes with 5 ms in a SILK frame. Frames of 10 ms only have 2. */
    static final int MAX_SUBFRAMES = 4;
    /** Samples per channel in a SILK frame: 20 ms with 16 kHz. */
    static final int MAX_FRAME_LENGTH = 320;
    /** SILK frames per channel in an Opus frame. */
    private static final int MAX_FRAMES = 3;
    /** Output samples per channel for a SILK frame with 20 ms. */
    private static final int LONG_FRAME = 960;
    private static final int MID = 0;
    private static final int SIDE = 1;

    /** Channels of the output. */
    private final int channels;
    /** Mid and side. */
    private final SilkChannel[] coded = {new SilkChannel(), new SilkChannel()};
    private final StereoUnmixer unmixer = new StereoUnmixer();
    private final Resampler[] resamplers;
    /** The samples of one SILK frame for every channel of the output, before the resampling. */
    private final short[][] unmixed;
    /** Of the last packet, or null if there wasn't one since the last reset. */
    private Bandwidth bandwidth;
    /** Of the last packet. */
    private int codedChannels;
    /** If the last SILK frame had a side channel. */
    private boolean sideCoded;
    /** For every channel and SILK frame, if the encoder heard a voice in it (VAD flag). */
    private final boolean[][] active = new boolean[2][MAX_FRAMES];
    /** For every channel, one bit for every frame that exists as redundant copy (LBRR). */
    private final int[] redundant = new int[2];

    /**
     * @param channels Channels of the output, 1 or 2.
     */
    public SilkDecoder(int channels) {
        this.channels = channels;
        this.resamplers = new Resampler[channels];
        for (int i = 0; i < channels; i++) this.resamplers[i] = new Resampler();
        this.unmixed = new short[channels][MAX_FRAME_LENGTH];
    }

    /**
     * Forgets all frames so far.
     */
    public void reset() {
        this.bandwidth = null;
        this.codedChannels = 0;
        this.unmixer.reset();
    }

    /**
     * Decodes the SILK part of one Opus frame.
     *
     * @param range Has the frame. It stays right behind the SILK part, where the CELT part or the information about redundant data starts.
     * @param codedChannels Channels in the packet, 1 or 2. Can be different from the channels of the output, and can change with every packet.
     * @param sampleRate The internal sample rate of the bandwidth of the packet: 8000, 12000 or 16000.
     * @param samples Length of the Opus frame in samples per channel of the output: 480, 960, 1920 or 2880.
     * @param output One array per channel of the output, for samples with 48000 Hz and the range of 16-bit samples (-32768 to 32767).
     * @param outputOffset Where to start in the output arrays.
     */
    public void decode(@NotNull RangeDecoder range, int codedChannels, int sampleRate, int samples, float @NotNull [] @NotNull [] output, int outputOffset) {
        boolean wasStereo = this.changeFormat(Bandwidth.of(sampleRate), codedChannels);
        int frames = Math.max(samples / LONG_FRAME, 1);
        int subframes = (samples < LONG_FRAME) ? (MAX_SUBFRAMES / 2) : MAX_SUBFRAMES;
        this.readFlags(range, frames);
        this.skipRedundantFrames(range, frames, subframes);
        int length = subframes * this.bandwidth.subframeLength;
        for (int frame = 0; frame < frames; frame++) {
            this.decodeFrame(range, frame, subframes);
            this.write(length, wasStereo, output, outputOffset + (frame * LONG_FRAME));
        }
    }

    /**
     * Prepares everything for a packet that can have another sample rate or another number of channels than the last one.
     *
     * @return If this is the first mono packet after stereo ones, and the output is stereo.
     */
    private boolean changeFormat(@NotNull Bandwidth bandwidth, int codedChannels) {
        boolean wasStereo = false;
        if (bandwidth != this.bandwidth) {
            for (SilkChannel channel : this.coded) channel.reset();
            for (Resampler resampler : this.resamplers) resampler.reset();
            this.bandwidth = bandwidth;
        } else if ((codedChannels == 1) && (this.codedChannels == 2)) {
            wasStereo = this.channels == 2;
        }
        if ((codedChannels == 2) && (this.codedChannels != 2)) {
            this.sideCoded = false;
            this.unmixer.resetSide();
            // Both had the same input so far
            if (this.channels == 2) this.resamplers[1].copyFrom(this.resamplers[0]);
        }
        this.codedChannels = codedChannels;
        return wasStereo;
    }

    /**
     * Reads the start of the SILK part: which frames have a voice ({@link #active}), and which redundant frames come before them ({@link #redundant}, sections 4.2.3 and 4.2.4).
     */
    private void readFlags(@NotNull RangeDecoder range, int frames) {
        for (int channel = 0; channel < this.codedChannels; channel++) {
            for (int frame = 0; frame < frames; frame++) this.active[channel][frame] = range.readFlag(1);
            this.redundant[channel] = range.readFlag(1) ? 1 : 0;
        }
        if (frames == 1) return;
        for (int channel = 0; channel < this.codedChannels; channel++) {
            if (this.redundant[channel] != 0) this.redundant[channel] = FrameTables.REDUNDANCY_FLAGS[frames - 2].read(range);
        }
    }

    /**
     * Redundant frames are copies of older frames with a lower quality, for the case that a packet gets lost (LBRR, section 4.2.5). Files are complete, so nobody needs them.
     */
    private void skipRedundantFrames(@NotNull RangeDecoder range, int frames, int subframes) {
        for (int frame = 0; frame < frames; frame++) {
            for (int channel = 0; channel < this.codedChannels; channel++) {
                if (((this.redundant[channel] >> frame) & 1) == 0) continue;
                if ((channel == MID) && (this.codedChannels == 2)) {
                    this.unmixer.readWeights(range, true);
                    if (((this.redundant[SIDE] >> frame) & 1) == 0) StereoUnmixer.readMidOnly(range);
                }
                boolean conditional = (frame > 0) && (((this.redundant[channel] >> (frame - 1)) & 1) != 0);
                this.coded[channel].skip(range, this.bandwidth, subframes, true, conditional, !conditional);
            }
        }
    }

    /**
     * Decodes one SILK frame of every coded channel (section 4.2.7).
     */
    private void decodeFrame(@NotNull RangeDecoder range, int frame, int subframes) {
        boolean hasSide = false;
        if (this.codedChannels == 2) {
            this.unmixer.readWeights(range, false);
            // The flag is only there if the side channel is inactive
            hasSide = this.active[SIDE][frame] || !StereoUnmixer.readMidOnly(range);
        }
        this.coded[MID].decode(range, this.bandwidth, subframes, this.active[MID][frame], frame > 0, frame == 0);
        if (hasSide) {
            SilkChannel side = this.coded[SIDE];
            boolean conditional = (frame > 0) && this.sideCoded;
            if (this.channels == 1) {
                side.skip(range, this.bandwidth, subframes, this.active[SIDE][frame], conditional, frame == 0);
            } else {
                if (!this.sideCoded) side.reset();
                side.decode(range, this.bandwidth, subframes, this.active[SIDE][frame], conditional, frame == 0);
            }
        }
        this.sideCoded = hasSide;
    }

    /**
     * Converts the last SILK frame to the output format.
     *
     * @param wasStereo If the last packet was stereo and this one is mono. The state of both resamplers is still different then.
     */
    private void write(int length, boolean wasStereo, float @NotNull [] @NotNull [] output, int outputOffset) {
        short[] mid = this.coded[MID].getSamples();
        short[] left = this.unmixed[0];
        if ((this.codedChannels == 1) || (this.channels == 1)) {
            this.unmixer.delay(mid, SignalSynthesis.HISTORY, length, left);
            this.resamplers[0].resample(this.bandwidth, left, length, output[0], outputOffset);
            if (this.channels == 1) return;
            if (wasStereo) {
                this.resamplers[1].resample(this.bandwidth, left, length, output[1], outputOffset);
            } else {
                System.arraycopy(output[0], outputOffset, output[1], outputOffset, (length * Resampler.OUTPUT_KILOHERTZ) / this.bandwidth.kilohertz);
            }
            return;
        }
        this.unmixer.unmix(mid, this.sideCoded ? this.coded[SIDE].getSamples() : null, SignalSynthesis.HISTORY, length, this.bandwidth.kilohertz, left, this.unmixed[1]);
        for (int channel = 0; channel < 2; channel++) this.resamplers[channel].resample(this.bandwidth, this.unmixed[channel], length, output[channel], outputOffset);
    }

    /**
     * Fills in a frame that is missing or empty (section 4.4). It goes on from the frames before it and gets quieter over time.
     *
     * @param samples Length of the gap in samples per channel of the output, any multiple of 120.
     */
    public void conceal(int samples, float @NotNull [] @NotNull [] output, int outputOffset) {
        if (this.bandwidth == null) {
            for (float[] channel : output) Arrays.fill(channel, outputOffset, outputOffset + samples, 0.0F);
            return;
        }
        for (int start = 0; start < samples; start += LONG_FRAME) {
            int length = (Math.min(samples - start, LONG_FRAME) * this.bandwidth.kilohertz) / Resampler.OUTPUT_KILOHERTZ;
            this.coded[MID].conceal(this.bandwidth, length);
            if (this.sideCoded && (this.channels == 2)) this.coded[SIDE].conceal(this.bandwidth, length);
            this.write(length, false, output, outputOffset + start);
        }
    }

}
