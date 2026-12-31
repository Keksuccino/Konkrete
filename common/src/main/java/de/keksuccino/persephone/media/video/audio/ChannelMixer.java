package de.keksuccino.persephone.media.video.audio;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * The last step of every audio decoder: turns the decoded channels into the mono or stereo sound with 16-bit samples that gets played. Not thread-safe, every decoder needs its own one.<br><br>
 *
 * Mono and stereo sound only gets rounded. Everything with more channels gets mixed to stereo with the factors of ITU-R BS.775 (annex 4):
 * <ul>
 *     <li>The left and the right speaker stay like they are.</li>
 *     <li>The center has 0.707 in both sides, so it's as loud as from a single speaker.</li>
 *     <li>The speakers at the side and in the back have 0.707 in their own side. If there is only one in the back, it has 0.5 in both sides, which is as loud as 0.707 in one of them.</li>
 *     <li>The low frequency channel gets left out. It's made for subwoofers, normal speakers couldn't play it well, and the standard demands that nothing important is only in there. Only E-AC-3 can
 *     tell that it should be audible, and how loud.</li>
 * </ul>
 * All of that together can be louder than 16-bit samples allow. Making everything quieter because of that would also make speech too quiet, so a {@link PeakLimiter} only does it for the short moments
 * that need it. It never touches sound that only gets rounded.<br><br>
 *
 * The player asks a decoder only once for its channels and its sample rate. But in files that got joined, both can change in the middle. {@link #setFormat(int, Speaker...)} is made for these: the
 * output stays like it was at the start, and everything else gets converted. The same happens to sound with an extremely high sample rate, see {@link #getSampleRate()}.
 */
@ApiStatus.Internal
public final class ChannelMixer {

    /** Half of the power, or -3 dB. Two speakers with this factor are as loud as a single one without it. */
    private static final float HALF_POWER = (float) Math.sqrt(0.5D);
    /**
     * OpenAL can't play sound with more than 10 times the sample rate of the sound card, it just gets too slow then. Fast playback counts like a higher rate. With the highest speed of the player and a
     * sound card with 44100 Hz, everything up to 220500 Hz still works.
     */
    private static final int MAX_SAMPLE_RATE = 192_000;

    /** The one of the output. */
    private final int sampleRate;
    private final int outputChannels;
    private final PeakLimiter limiter;
    private Speaker[] speakers;
    private float centerLevel = HALF_POWER;
    private float surroundLevel = HALF_POWER;
    private float lowFrequencyLevel;
    /** The factor of every input channel for every output channel. */
    private float[][] factors;
    /** If every output channel is just the input channel with the same number. */
    private boolean direct;
    /** The mixed samples of every output channel. */
    private final float[][] mix;
    /** For input with another sample rate than the output. It stays here when the rate is the normal one again, because some files change it often. */
    @Nullable
    private SampleRateConverter converter;
    private boolean converting;
    /** The mixed samples with the sample rate of the output. */
    private final float[][] converted;

    /**
     * The output is mono if there is only one audible channel, otherwise it's stereo. That and its sample rate never change, also not with {@link #setFormat(int, Speaker...)}.
     *
     * @param sampleRate Samples per second and channel of the input, at least 1. The output has the same, see {@link #getSampleRate()} for the exception.
     * @param speakers The speakers of the channels, in the order in which the decoder gives them. At least one.
     */
    public ChannelMixer(int sampleRate, @NotNull Speaker @NotNull ... speakers) {
        int audible = 0;
        for (Speaker speaker : speakers) {
            if (isAudible(speaker)) audible++;
        }
        this.sampleRate = getOutputRate(sampleRate);
        this.outputChannels = (audible <= 1) ? 1 : 2;
        this.limiter = new PeakLimiter(this.sampleRate);
        this.mix = new float[this.outputChannels][0];
        this.converted = new float[this.outputChannels][0];
        this.setFormat(sampleRate, speakers);
    }

    private static boolean isAudible(@NotNull Speaker speaker) {
        return (speaker != Speaker.LOW_FREQUENCY) && (speaker != Speaker.UNKNOWN);
    }

    private static int getOutputRate(int sampleRate) {
        int divisor = ((sampleRate - 1) / MAX_SAMPLE_RATE) + 1;
        return sampleRate / divisor;
    }

    /**
     * 1 or 2. It never changes.
     */
    public int getOutputChannels() {
        return this.outputChannels;
    }

    /**
     * Samples per second and channel of the output. It never changes. It's the one from the constructor, except if that has more than 192000. Then it's a part of it, like 192000 for sound with 768000.
     */
    public int getSampleRate() {
        return this.sampleRate;
    }

    /**
     * Returns the largest number of samples per channel that a call of {@link #write(float[][], int, int, short[], int)} can give.
     *
     * @param frames The largest number of samples per channel that get written with one call.
     * @param minSampleRate The lowest sample rate that ever gets passed to {@link #setFormat(int, Speaker...)}. With lower rates, more samples come out than go in.
     */
    public int getMaxFrames(int frames, int minSampleRate) {
        return SampleRateConverter.getMaxOutput(frames, Math.min(minSampleRate, this.sampleRate), this.sampleRate);
    }

    /**
     * For tracks whose format can change in the middle. It counts for everything that gets written afterwards. Decoders can call it for every packet, because it does nothing if the format is the same.
     * <br><br>
     *
     * The output keeps its format: mono sound gets played on both sides if it's stereo, stereo sound gets mixed to mono if it's mono, and another sample rate gets converted. The converted sound
     * comes less than a millisecond later than the other one, or a few milliseconds with very low rates.
     *
     * @param sampleRate Samples per second and channel of the input, at least 1.
     * @param speakers The same as for the constructor.
     */
    public void setFormat(int sampleRate, @NotNull Speaker @NotNull ... speakers) {
        boolean converting = sampleRate != this.sampleRate;
        if (converting && ((this.converter == null) || (this.converter.inputRate != sampleRate))) {
            this.converter = new SampleRateConverter(sampleRate, this.sampleRate, this.outputChannels);
        } else if (converting && !this.converting) {
            this.converter.reset();
        }
        this.converting = converting;
        if (Arrays.equals(speakers, this.speakers)) return;
        this.speakers = speakers.clone();
        this.factors = new float[this.outputChannels][speakers.length];
        if (this.outputChannels == 2) {
            this.direct = (speakers.length == 2) && (speakers[0] == Speaker.FRONT_LEFT) && (speakers[1] == Speaker.FRONT_RIGHT);
        } else {
            this.direct = speakers.length == 1;
        }
        this.updateFactors();
    }

    /**
     * Changes the factors of some speakers, for codecs that send their own ones. They count for everything that gets written afterwards.<br><br>
     *
     * <b>This has to stay that simple for legal reasons</b>: never compare the new factors with the old ones, and never fade between them. Fading that depends on whether the factors of an AC-3 track
     * changed is patented.
     *
     * @param center 0.707 if this never gets called.
     * @param surround The one for the speakers at the side and in the back, 0.707 if this never gets called. A single speaker in the back has 0.707 times this in both sides.
     * @param lowFrequency 0 if this never gets called.
     */
    public void setLevels(float center, float surround, float lowFrequency) {
        this.centerLevel = center;
        this.surroundLevel = surround;
        this.lowFrequencyLevel = lowFrequency;
        this.updateFactors();
    }

    private void updateFactors() {
        for (int channel = 0; channel < this.speakers.length; channel++) {
            float left = this.getLeftFactor(this.speakers[channel]);
            float right = this.getLeftFactor(getMirrored(this.speakers[channel]));
            if (this.outputChannels == 2) {
                this.factors[0][channel] = left;
                this.factors[1][channel] = right;
            } else {
                this.factors[0][channel] = this.direct ? 1.0F : ((left + right) * HALF_POWER);
            }
        }
    }

    private float getLeftFactor(@NotNull Speaker speaker) {
        return switch (speaker) {
            case FRONT_LEFT, FRONT_LEFT_OF_CENTER, TOP_FRONT_LEFT -> 1.0F;
            case FRONT_CENTER, TOP_FRONT_CENTER -> this.centerLevel;
            case LOW_FREQUENCY -> this.lowFrequencyLevel;
            case SIDE_LEFT, BACK_LEFT, TOP_BACK_LEFT -> this.surroundLevel;
            case BACK_CENTER, TOP_CENTER, TOP_BACK_CENTER -> this.surroundLevel * HALF_POWER;
            default -> 0.0F;
        };
    }

    /**
     * Returns the speaker on the other side.
     */
    @NotNull
    private static Speaker getMirrored(@NotNull Speaker speaker) {
        return switch (speaker) {
            case FRONT_LEFT -> Speaker.FRONT_RIGHT;
            case FRONT_RIGHT -> Speaker.FRONT_LEFT;
            case FRONT_LEFT_OF_CENTER -> Speaker.FRONT_RIGHT_OF_CENTER;
            case FRONT_RIGHT_OF_CENTER -> Speaker.FRONT_LEFT_OF_CENTER;
            case SIDE_LEFT -> Speaker.SIDE_RIGHT;
            case SIDE_RIGHT -> Speaker.SIDE_LEFT;
            case BACK_LEFT -> Speaker.BACK_RIGHT;
            case BACK_RIGHT -> Speaker.BACK_LEFT;
            case TOP_FRONT_LEFT -> Speaker.TOP_FRONT_RIGHT;
            case TOP_FRONT_RIGHT -> Speaker.TOP_FRONT_LEFT;
            case TOP_BACK_LEFT -> Speaker.TOP_BACK_RIGHT;
            case TOP_BACK_RIGHT -> Speaker.TOP_BACK_LEFT;
            default -> speaker;
        };
    }

    /**
     * Forgets the sound so far. Has to be called after a jump to another position.
     */
    public void reset() {
        this.limiter.reset();
        if (this.converter != null) this.converter.reset();
    }

    /**
     * Mixes the next decoded samples.
     *
     * @param channels The samples of every channel, with the range of 16-bit samples: full scale is 32768 and not 1. They don't change.
     * @param start Index of the first sample in every channel.
     * @param frames Number of samples per channel. Best is a whole packet at once, because the mixer can react better to loud peaks when it sees what comes before them.
     * @param output Gets the samples, interleaved if the output is stereo.
     * @param outputOffset Array index of the first value that gets written.
     * @return The number of samples per channel that got written. It's only different from the ones that went in if the sample rate gets converted, see {@link #getMaxFrames(int, int)}.
     */
    public int write(float @NotNull [] @NotNull [] channels, int start, int frames, short @NotNull [] output, int outputOffset) {
        if (this.direct && !this.converting) {
            this.round(channels, start, frames, output, outputOffset);
            return frames;
        }
        this.clearMix(frames);
        for (int side = 0; side < this.outputChannels; side++) {
            for (int channel = 0; channel < this.speakers.length; channel++) {
                float factor = this.factors[side][channel];
                if (factor != 0.0F) add(channels[channel], start, frames, factor, this.mix[side]);
            }
        }
        return this.writeMix(frames, output, outputOffset);
    }

    /**
     * The same for decoders with whole numbers. If the sound doesn't have to be mixed, samples with 16 bits come out exactly like they are, and the ones with more bits get rounded.
     *
     * @param channels The samples of every channel as normal signed numbers.
     * @param bits The size of the samples, 1 to 32.
     * @return The number of samples per channel that got written.
     */
    public int write(int @NotNull [] @NotNull [] channels, int bits, int start, int frames, short @NotNull [] output, int outputOffset) {
        if (this.direct && !this.converting) {
            this.convert(channels, bits, start, frames, output, outputOffset);
            return frames;
        }
        this.clearMix(frames);
        float scale = (float) Math.scalb(1.0D, 16 - bits);
        for (int side = 0; side < this.outputChannels; side++) {
            for (int channel = 0; channel < this.speakers.length; channel++) {
                float factor = this.factors[side][channel];
                if (factor != 0.0F) add(channels[channel], start, frames, factor * scale, this.mix[side]);
            }
        }
        return this.writeMix(frames, output, outputOffset);
    }

    private void clearMix(int frames) {
        for (int side = 0; side < this.outputChannels; side++) {
            if (this.mix[side].length < frames) {
                this.mix[side] = new float[frames];
            } else {
                Arrays.fill(this.mix[side], 0, frames, 0.0F);
            }
        }
    }

    private int writeMix(int frames, short @NotNull [] output, int outputOffset) {
        float[][] samples = this.mix;
        int count = frames;
        if (this.converting) {
            int maxCount = SampleRateConverter.getMaxOutput(frames, this.converter.inputRate, this.sampleRate);
            for (int side = 0; side < this.outputChannels; side++) {
                if (this.converted[side].length < maxCount) this.converted[side] = new float[maxCount];
            }
            samples = this.converted;
            count = this.converter.convert(this.mix, frames, samples);
        }
        this.limiter.process(samples, count);
        this.round(samples, 0, count, output, outputOffset);
        return count;
    }

    private static void add(float @NotNull [] samples, int start, int frames, float factor, float @NotNull [] target) {
        if (start == 0) {
            // The same, but three to four times as fast. Both arrays could be the same one, so the JIT compiler only calculates several values at once if they also have the same index
            for (int i = 0; i < frames; i++) target[i] += samples[i] * factor;
        } else {
            for (int i = 0; i < frames; i++) target[i] += samples[start + i] * factor;
        }
    }

    private static void add(int @NotNull [] samples, int start, int frames, float factor, float @NotNull [] target) {
        for (int i = 0; i < frames; i++) target[i] += samples[start + i] * factor;
    }

    /**
     * Writes the samples of all output channels.
     */
    private void round(float @NotNull [] @NotNull [] channels, int start, int frames, short @NotNull [] output, int outputOffset) {
        float[] left = channels[0];
        if (this.outputChannels == 1) {
            for (int i = 0; i < frames; i++) output[outputOffset + i] = PcmSamples.toSample(left[start + i]);
            return;
        }
        float[] right = channels[1];
        for (int i = 0; i < frames; i++) {
            output[outputOffset + (2 * i)] = PcmSamples.toSample(left[start + i]);
            output[outputOffset + (2 * i) + 1] = PcmSamples.toSample(right[start + i]);
        }
    }

    /**
     * The same for whole numbers.
     */
    private void convert(int @NotNull [] @NotNull [] channels, int bits, int start, int frames, short @NotNull [] output, int outputOffset) {
        int[] left = channels[0];
        if (this.outputChannels == 1) {
            for (int i = 0; i < frames; i++) output[outputOffset + i] = PcmSamples.toSample(left[start + i], bits);
            return;
        }
        int[] right = channels[1];
        for (int i = 0; i < frames; i++) {
            output[outputOffset + (2 * i)] = PcmSamples.toSample(left[start + i], bits);
            output[outputOffset + (2 * i) + 1] = PcmSamples.toSample(right[start + i], bits);
        }
    }

}
