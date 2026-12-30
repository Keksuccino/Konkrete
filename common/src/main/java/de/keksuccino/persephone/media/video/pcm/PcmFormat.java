package de.keksuccino.persephone.media.video.pcm;

import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.audio.Speaker;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.ByteBuffer;
import java.util.List;

/**
 * How the samples of audio that isn't compressed (PCM) are stored. One frame has a sample of every channel for the same moment, and all frames follow each other without anything in between.<br><br>
 *
 * Every container describes this in its own way, and nothing in the data itself tells it. So the demuxers turn it into a list of bytes with {@link #toCodecPrivate()}, which is the
 * {@link de.keksuccino.persephone.media.video.container.AudioTrackInfo#codecPrivate()} of the track, and {@link PcmDecoder} reads it with {@link #fromCodecPrivate(byte[])}. These bytes never
 * come from a file and nobody else knows them.
 *
 * @param bigEndian If the first byte of a sample has the highest bits.
 * @param bytes Size of a sample: 1 to 4 for whole numbers, 4 or 8 for {@link Encoding#FLOAT}.
 * @param bits How many of the lowest bits of a sample belong to its value. That's normally all of them, also for samples with 20 bits in 3 bytes: these use the highest bits, and the lowest ones are 0.
 * Only a few QuickTime files have unused bits at the top. All bits for {@link Encoding#FLOAT}.
 * @param speakers What every channel is made for, in the order of the samples in a frame.
 */
@ApiStatus.Internal
public record PcmFormat(@NotNull Encoding encoding, boolean bigEndian, int bytes, int bits, int sampleRate, @NotNull List<Speaker> speakers) {

    /** More channels don't exist in videos. The limit keeps the decoder and its packets small. */
    public static final int MAX_CHANNELS = 32;
    /** Real sound has 8000 to 768000. Everything outside of these limits only exists in broken files, and nobody could hear anything with extremely low rates. */
    private static final int MIN_SAMPLE_RATE = 1000;
    private static final int MAX_SAMPLE_RATE = 1_000_000;
    /**
     * The largest number of samples per channel in one packet, 85 ms for 48000 Hz. Files store PCM in pieces of any size: MP4 files have a sample for every single frame, and a block of a Matroska file
     * can contain several seconds. So the demuxers combine small pieces and split large ones.
     */
    public static final int MAX_SAMPLES_PER_PACKET = 4096;
    /** Everything in front of the speakers, which need one byte each. */
    private static final int HEADER_SIZE = 8;

    public PcmFormat {
        speakers = List.copyOf(speakers);
    }

    /**
     * Creates the format of whole numbers that use all bits of their bytes.
     */
    @NotNull
    public static PcmFormat ofIntegers(@NotNull Encoding encoding, boolean bigEndian, int bytes, int sampleRate, @NotNull Speaker @NotNull ... speakers) {
        return new PcmFormat(encoding, bigEndian, bytes, bytes * 8, sampleRate, List.of(speakers));
    }

    @NotNull
    public static PcmFormat ofFloats(boolean bigEndian, int bytes, int sampleRate, @NotNull Speaker @NotNull ... speakers) {
        return new PcmFormat(Encoding.FLOAT, bigEndian, bytes, bytes * 8, sampleRate, List.of(speakers));
    }

    /**
     * Tells why samples like this can't get decoded, or returns NULL if they can.
     */
    @Nullable
    public VideoFormatException getProblem() {
        if (this.speakers.size() > MAX_CHANNELS) return new VideoFormatException(Problem.AUDIO_CHANNELS, this.speakers.size());
        boolean validSize = (this.encoding == Encoding.FLOAT) ? (((this.bytes == 4) || (this.bytes == 8)) && (this.bits == (this.bytes * 8))) : ((this.bytes >= 1) && (this.bytes <= 4) && (this.bits >= 1) && (this.bits <= (this.bytes * 8)));
        boolean valid = validSize && (this.sampleRate >= MIN_SAMPLE_RATE) && (this.sampleRate <= MAX_SAMPLE_RATE) && !this.speakers.isEmpty();
        return valid ? null : new VideoFormatException(Problem.AUDIO_CODEC, AudioCodec.PCM.getDisplayName());
    }

    /**
     * Size of one frame in bytes.
     */
    public int getFrameSize() {
        return this.bytes * this.speakers.size();
    }

    /**
     * Writes everything into the array that {@link #fromCodecPrivate(byte[])} reads. Only for formats without a {@link #getProblem()}.
     */
    public byte @NotNull [] toCodecPrivate() {
        ByteBuffer data = ByteBuffer.allocate(HEADER_SIZE + this.speakers.size());
        data.put((byte) this.encoding.ordinal()).put((byte) (this.bigEndian ? 1 : 0)).put((byte) this.bytes).put((byte) this.bits).putInt(this.sampleRate);
        for (Speaker speaker : this.speakers) data.put((byte) speaker.ordinal());
        return data.array();
    }

    /**
     * Reads what {@link #toCodecPrivate()} wrote.
     *
     * @throws VideoFormatException If the array contains something else.
     */
    @NotNull
    public static PcmFormat fromCodecPrivate(byte @NotNull [] codecPrivate) throws VideoFormatException {
        try {
            ByteBuffer data = ByteBuffer.wrap(codecPrivate);
            Encoding encoding = Encoding.values()[data.get()];
            boolean bigEndian = data.get() != 0;
            int bytes = data.get();
            int bits = data.get();
            int sampleRate = data.getInt();
            Speaker[] speakers = new Speaker[data.remaining()];
            for (int i = 0; i < speakers.length; i++) speakers[i] = Speaker.values()[data.get()];
            PcmFormat format = new PcmFormat(encoding, bigEndian, bytes, bits, sampleRate, List.of(speakers));
            if (format.getProblem() == null) return format;
        } catch (RuntimeException ignored) {
            // Too short or impossible numbers
        }
        throw new VideoFormatException(Problem.BROKEN_DATA, "PCM format");
    }

    /**
     * What the bits of a sample mean.
     */
    public enum Encoding {

        /** Whole numbers from 0 on. Silence is in the middle, like 128 for 8 bits. */
        UNSIGNED,
        /** Whole numbers in two's complement. */
        SIGNED,
        /** Floating point numbers (IEEE 754) from -1 to 1. */
        FLOAT

    }

}
