package de.keksuccino.persephone.media.video.mp3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Decodes single frames to exact samples. The docs of the {@link de.keksuccino.persephone.media.video.mp3} package explain all steps and words.<br><br>
 *
 * Every frame gives samples, also if it can't get decoded. Its granules count as silent then, and the sound fades out through the overlap of the filterbanks.
 */
final class FrameDecoder {

    /** Samples per channel in a granule. It's also the number of its lines. */
    static final int GRANULE_SAMPLES = 576;
    static final int MAX_SAMPLES = 2 * GRANULE_SAMPLES;
    static final int MAX_CHANNELS = 2;

    /** The samples of the last frame for every channel, with the range of 16-bit samples but not limited to it. */
    final float[][] samples = new float[MAX_CHANNELS][MAX_SAMPLES];
    private final PacketBitReader reader = new PacketBitReader();
    private final BitReservoir reservoir = new BitReservoir();
    private final SideInfo sideInfo = new SideInfo();
    private final ScaleFactors[] scaleFactors = { new ScaleFactors(), new ScaleFactors() };
    private final QuantizedLines lines = new QuantizedLines();
    private final float[][] spectrums = new float[MAX_CHANNELS][GRANULE_SAMPLES];
    /** For every channel, the index behind the last line that can be different from 0. */
    private final int[] ends = new int[MAX_CHANNELS];
    private final HybridFilterbank[] hybridFilterbanks = { new HybridFilterbank(), new HybridFilterbank() };
    private final PolyphaseFilterbank[] polyphaseFilterbanks = { new PolyphaseFilterbank(), new PolyphaseFilterbank() };
    /** The samples of all subbands in the current granule, between both filterbanks. */
    private final float[] subbands = new float[GRANULE_SAMPLES];
    /** Number of channels of the last frame. */
    private int lastChannels;

    /**
     * Has to be called when a frame got lost, but the sound goes on without a jump. The next frames can't use the main data that is still there, because it isn't the end of the data in front of them.
     */
    void loseMainData() {
        this.reservoir.clear();
    }

    /**
     * Forgets everything about earlier frames.
     */
    void reset() {
        this.reservoir.clear();
        for (int channel = 0; channel < MAX_CHANNELS; channel++) this.resetFilterbanks(channel);
    }

    private void resetFilterbanks(int channel) {
        this.hybridFilterbanks[channel].reset();
        this.polyphaseFilterbanks[channel].reset();
    }

    /**
     * Decodes a frame into {@link #samples}. The header tells how many channels and samples there are.
     *
     * @param offset Array index of the header.
     * @param end Array index of the end of the frame.
     */
    void decode(byte @NotNull [] packet, int offset, int end, int header) {
        int mainData = offset + FrameHeader.getMainDataOffset(header);
        boolean valid = this.sideInfo.read(this.reader, packet, offset, end, header);
        if (valid) {
            valid = this.reservoir.read(this.reader, this.sideInfo.mainDataBegin, packet, mainData, end);
            this.reservoir.add(packet, mainData, end, this.sideInfo.mainDataBegin, this.sideInfo.mainDataSize);
        } else {
            this.reservoir.add(packet, mainData, end);
        }

        int channels = FrameHeader.getChannels(header);
        // Later stereo frames must not continue with the sound that the second channel had before the mono frames
        if (channels < this.lastChannels) this.resetFilterbanks(1);
        this.lastChannels = channels;
        int dataStart = 0;
        for (int granule = 0; granule < FrameHeader.getGranules(header); granule++) {
            GranuleInfo[] infos = this.sideInfo.granules[granule];
            boolean granuleValid = valid && this.readSpectrums(granule, infos, dataStart, header);
            for (int channel = 0; channel < channels; channel++) {
                dataStart += infos[channel].dataLength;
                if (!granuleValid) {
                    Arrays.fill(this.spectrums[channel], 0.0F);
                    this.ends[channel] = 0;
                }
                this.hybridFilterbanks[channel].transform(this.spectrums[channel], this.ends[channel], infos[channel], this.subbands);
                this.polyphaseFilterbanks[channel].transform(this.subbands, this.samples[channel], granule * GRANULE_SAMPLES);
            }
        }
    }

    /**
     * Reads one granule of all channels and calculates their finished spectrums.
     *
     * @param dataStart Position of the granule in the main data.
     * @return False if the granule is broken.
     */
    private boolean readSpectrums(int granule, @NotNull GranuleInfo @NotNull [] infos, int dataStart, int header) {
        boolean mpeg1 = FrameHeader.isMpeg1(header);
        int channels = FrameHeader.getChannels(header);
        int start = dataStart;
        for (int channel = 0; channel < channels; channel++) {
            GranuleInfo info = infos[channel];
            ScaleFactors scaleFactors = this.scaleFactors[channel];
            boolean intensity = (channel == 1) && FrameHeader.isIntensity(header);
            this.reader.setPosition(start);
            if (mpeg1) {
                scaleFactors.readMpeg1(this.reader, info, (granule == 0) ? 0 : this.sideInfo.sharedScaleFactors[channel], intensity);
            } else {
                scaleFactors.readMpeg2(this.reader, info, intensity);
            }
            start += info.dataLength;
            if ((start > (this.reader.size * 8)) || !this.lines.read(this.reader, info, start)) return false;
            this.ends[channel] = Requantizer.apply(this.lines, info, scaleFactors, this.spectrums[channel]);
        }
        boolean midSide = FrameHeader.isMidSide(header);
        if (FrameHeader.isIntensity(header)) {
            JointStereo.applyIntensity(this.spectrums[0], this.spectrums[1], infos[1], this.scaleFactors[1], mpeg1, midSide);
            this.shareEnds();
        } else if (midSide) {
            this.shareEnds();
            JointStereo.applyMidSide(this.spectrums[0], this.spectrums[1], this.ends[0]);
        }
        return true;
    }

    /**
     * After joint stereo, both channels have something in every line that only one of them had before.
     */
    private void shareEnds() {
        this.ends[0] = Math.max(this.ends[0], this.ends[1]);
        this.ends[1] = this.ends[0];
    }

}
