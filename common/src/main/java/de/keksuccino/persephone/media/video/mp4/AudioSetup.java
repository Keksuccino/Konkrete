package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.audio.Speaker;
import de.keksuccino.persephone.media.video.container.AudioFormat;
import de.keksuccino.persephone.media.video.flac.FlacPackets;
import de.keksuccino.persephone.media.video.pcm.PcmFormat;
import de.keksuccino.persephone.media.video.pcm.PcmFormat.Encoding;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * The codec of an audio track and everything that its decoder needs, from a sample entry (ISO/IEC 14496-12, section 12.2.3).<br><br>
 *
 * The fields of the entry are often wrong or too small for the real value. So everything that the setup data of a codec, a box inside of the entry or the first sample also tells replaces them. There are
 * four forms of the entry: version 0 is the same everywhere, the ISO standard has its own version 1, and QuickTime has other versions 1 and 2 with more fields. PCM has a lot of different types for the
 * same thing, because QuickTime got one for every new format.
 */
final class AudioSetup {

    /** Everything that all versions have. */
    private static final int FIELDS_SIZE = 28;
    private static final int VERSION_1_SIZE = 16;
    private static final int VERSION_2_SIZE = 36;
    private static final int MAX_BOX_SIZE = 1024 * 1024;
    /** More than what can get played. */
    private static final int MAX_LISTED_CHANNELS = 1000;
    /** Version and flags, which many boxes start with. */
    private static final int BOX_FIELDS_SIZE = 4;

    // Object types of the "esds" box. The first two of MP3 stand for all layers of MPEG audio. Only the samples tell which one it is
    private static final int MPEG_2_AUDIO_OBJECT_TYPE = 0x69;
    private static final int MPEG_1_AUDIO_OBJECT_TYPE = 0x6B;
    private static final int AC3_OBJECT_TYPE = 0xA5;
    private static final int EAC3_OBJECT_TYPE = 0xA6;

    // Flags of "lpcm" entries with version 2, the ones of Core Audio (kAudioFormatFlag...)
    private static final int LPCM_FLOAT = 1;
    private static final int LPCM_BIG_ENDIAN = 2;
    private static final int LPCM_SIGNED = 4;
    private static final int LPCM_PACKED = 8;
    private static final int LPCM_ALIGNED_HIGH = 16;
    /** Flag of the "pcmC" box. */
    private static final int PCMC_LITTLE_ENDIAN = 1;

    private final int entryType;
    /** NULL if it isn't supported. */
    @Nullable
    private AudioCodec codec;
    /** Only for codecs that aren't supported. */
    @NotNull
    private String codecName;
    private byte @NotNull [] codecPrivate = CodecSetup.NONE;
    private int channels;
    private double sampleRate;

    // Only for PCM
    @NotNull
    private Encoding encoding = Encoding.SIGNED;
    private boolean bigEndian = true;
    /** Size of a sample in the file. 0 if nobody knows it, then the track can't get played. */
    private int bytes;
    /** See {@link PcmFormat#bits()}. */
    private int bits;
    private Speaker @Nullable [] speakers;

    private AudioSetup(int entryType) {
        this.entryType = entryType;
        this.codecName = CodecNames.ofSampleEntry(entryType);
        this.codec = switch (entryType) {
            case BoxTypes.OPUS -> AudioCodec.OPUS;
            case BoxTypes.MP3, BoxTypes.MS_MP3 -> AudioCodec.MP3;
            case BoxTypes.FLAC -> AudioCodec.FLAC;
            case BoxTypes.AC_3 -> AudioCodec.AC3;
            case BoxTypes.EC_3 -> AudioCodec.EAC3;
            case BoxTypes.RAW, BoxTypes.NONE, BoxTypes.TWOS, BoxTypes.SOWT, BoxTypes.IN24, BoxTypes.IN32, BoxTypes.FL32, BoxTypes.FL64, BoxTypes.LPCM, BoxTypes.IPCM, BoxTypes.FPCM -> AudioCodec.PCM;
            default -> null;
        };
    }

    /**
     * Reads the sample entry that the reader is at.
     *
     * @param extended If the box around it has the version 1. An entry with version 1 is the one of the ISO standard then, and not the one of QuickTime.
     * @param timeScale Ticks per second of the track. For audio, that's normally the sample rate.
     */
    @NotNull
    static AudioSetup read(@NotNull BoxReader reader, boolean extended, long timeScale) throws IOException {
        AudioSetup setup = new AudioSetup(reader.getType());
        long position = reader.getDataPosition();
        long end = reader.getDataEnd();
        if (!reader.loadData(FIELDS_SIZE)) return setup;
        int version = reader.getShort(8);
        setup.channels = reader.getShort(16);
        setup.setPcmType(reader.getShort(18));
        setup.sampleRate = reader.getUnsignedInt(24) / 65536.0;
        long boxes = position + FIELDS_SIZE;
        if (version == 1 && !extended) {
            boxes += VERSION_1_SIZE;
        } else if (version == 2 && reader.loadData(FIELDS_SIZE + VERSION_2_SIZE)) {
            setup.readVersion2(reader);
            boxes += VERSION_2_SIZE;
        }
        setup.readBoxes(reader, boxes, end, false);
        // The field can't have more than 65535, so it's 0 for higher sample rates
        if (setup.sampleRate < 1) setup.sampleRate = timeScale;
        return setup;
    }

    /**
     * What the type of the entry tells about PCM (QuickTime File Format, sound sample descriptions). Without anything else, the highest byte comes first.
     *
     * @param sampleBits Bits per sample in the entry. It's always 16 for newer types.
     */
    private void setPcmType(int sampleBits) {
        switch (this.entryType) {
            case BoxTypes.RAW, BoxTypes.NONE -> {
                // These two are only defined for 8 bits, but there are files with 16
                this.encoding = (sampleBits == 16) ? Encoding.SIGNED : Encoding.UNSIGNED;
                this.setSampleBytes((sampleBits == 16) ? 2 : 1);
            }
            case BoxTypes.TWOS, BoxTypes.LPCM -> this.setSampleBytes((sampleBits == 0) ? 2 : (sampleBits + 7) / 8);
            case BoxTypes.SOWT -> {
                this.bigEndian = false;
                this.setSampleBytes((sampleBits == 0) ? 2 : (sampleBits + 7) / 8);
            }
            case BoxTypes.IN24 -> this.setSampleBytes(3);
            case BoxTypes.IN32 -> this.setSampleBytes(4);
            case BoxTypes.FL32, BoxTypes.FL64 -> {
                this.encoding = Encoding.FLOAT;
                this.setSampleBytes((this.entryType == BoxTypes.FL32) ? 4 : 8);
            }
            case BoxTypes.FPCM -> this.encoding = Encoding.FLOAT;
            default -> {
            }
        }
    }

    private void setSampleBytes(int bytes) {
        this.bytes = bytes;
        this.bits = bytes * 8;
    }

    /**
     * QuickTime version 2 has large enough fields for all sample rates and numbers of channels, and the exact format of "lpcm".
     */
    private void readVersion2(BoxReader reader) {
        this.sampleRate = Double.longBitsToDouble(reader.getLong(FIELDS_SIZE + 4));
        this.channels = reader.getInt(FIELDS_SIZE + 12);
        if (this.entryType != BoxTypes.LPCM) return;
        int usedBits = reader.getInt(FIELDS_SIZE + 20);
        int flags = reader.getInt(FIELDS_SIZE + 24);
        long packetSize = reader.getUnsignedInt(FIELDS_SIZE + 28);
        long samplesPerPacket = this.channels * Math.max(1, reader.getUnsignedInt(FIELDS_SIZE + 32));
        this.encoding = ((flags & LPCM_FLOAT) != 0) ? Encoding.FLOAT : ((flags & LPCM_SIGNED) != 0) ? Encoding.SIGNED : Encoding.UNSIGNED;
        this.bigEndian = (flags & LPCM_BIG_ENDIAN) != 0;
        this.setSampleBytes((samplesPerPacket > 0) ? (int) Math.min(Integer.MAX_VALUE / 8, packetSize / samplesPerPacket) : 0);
        // Samples with 20 bits in 3 bytes, for example, can use the upper or the lower ones
        if ((flags & (LPCM_PACKED | LPCM_ALIGNED_HIGH)) == 0) this.bits = Math.min(this.bits, usedBits);
    }

    private void readBoxes(BoxReader reader, long position, long end, boolean nested) throws IOException {
        long next;
        for (long child = position; reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            // QuickTime files put some of the boxes into this one
            if (reader.getType() == BoxTypes.WAVE && !nested) {
                this.readBoxes(reader, reader.getDataPosition(), next, true);
            } else {
                this.readBox(reader.getType(), reader);
            }
        }
    }

    private void readBox(int type, BoxReader reader) throws IOException {
        switch (type) {
            case BoxTypes.DOPS -> this.readOpusSetup(reader.readContent(MAX_BOX_SIZE));
            case BoxTypes.DFLA -> this.readFlacSetup(reader.readContent(MAX_BOX_SIZE));
            case BoxTypes.DAC3, BoxTypes.DEC3 -> this.readAc3Setup(type, reader.readContent(MAX_BOX_SIZE));
            case BoxTypes.ESDS -> this.readElementaryStream(reader.readContent(MAX_BOX_SIZE));
            case BoxTypes.CHNL, BoxTypes.CHAN -> {
                // The other codecs have a fixed order
                if (this.codec != AudioCodec.PCM || this.channels < 1 || this.channels > PcmFormat.MAX_CHANNELS) return;
                byte[] content = reader.readContent(MAX_BOX_SIZE);
                this.speakers = (type == BoxTypes.CHNL) ? ChannelLayouts.readIso(content, this.channels) : ChannelLayouts.readQuickTime(content, this.channels);
            }
            // Only the types without a fixed order have it
            case BoxTypes.ENDA -> {
                if (reader.loadData(2)) this.bigEndian = reader.getShort(0) == 0;
            }
            // ISO/IEC 23003-5
            case BoxTypes.PCMC -> {
                if (!reader.loadData(BOX_FIELDS_SIZE + 2)) return;
                this.bigEndian = (reader.getByte(BOX_FIELDS_SIZE) & PCMC_LITTLE_ENDIAN) == 0;
                this.setSampleBytes((reader.getByte(BOX_FIELDS_SIZE + 1) + 7) / 8);
            }
            case BoxTypes.SRAT -> {
                if (reader.loadData(BOX_FIELDS_SIZE + 4)) this.sampleRate = reader.getUnsignedInt(BOX_FIELDS_SIZE);
            }
            default -> {
            }
        }
    }

    private void readOpusSetup(byte[] content) {
        if (this.codec != AudioCodec.OPUS) return;
        this.codecPrivate = CodecSetup.toOpusHead(content);
        if (this.codecPrivate.length > 0) this.channels = CodecSetup.getOpusChannels(this.codecPrivate);
    }

    private void readFlacSetup(byte[] content) {
        if (this.codec != AudioCodec.FLAC) return;
        this.codecPrivate = CodecSetup.toFlacHeaders(content);
        int channels = FlacPackets.getChannels(this.codecPrivate);
        if (channels == 0) return;
        this.channels = channels;
        this.sampleRate = FlacPackets.getSampleRate(this.codecPrivate);
    }

    /**
     * The first sample has the same information, but in a video that still gets downloaded, it can be missing.
     */
    private void readAc3Setup(int type, byte[] content) {
        if (this.codec != ((type == BoxTypes.DAC3) ? AudioCodec.AC3 : AudioCodec.EAC3)) return;
        AudioFormat format = (type == BoxTypes.DAC3) ? CodecSetup.toAc3Format(content) : CodecSetup.toExtendedAc3Format(content);
        if (format != null) this.setFormat(format);
    }

    private void readElementaryStream(byte[] content) {
        ElementaryStream stream = ElementaryStream.parse(content);
        if (stream == null || this.entryType != BoxTypes.MP4A) return;
        switch (stream.objectType()) {
            case CodecSetup.VORBIS_OBJECT_TYPE -> {
                this.codec = AudioCodec.VORBIS;
                this.codecPrivate = CodecSetup.toXiphLacing(stream.setupData());
                // The sample entry of "mp4a" can always claim to have 2 channels
                int channels = CodecSetup.getVorbisChannels(this.codecPrivate);
                if (channels > 0) this.channels = channels;
            }
            case MPEG_2_AUDIO_OBJECT_TYPE, MPEG_1_AUDIO_OBJECT_TYPE -> this.codec = AudioCodec.MP3;
            case AC3_OBJECT_TYPE -> this.codec = AudioCodec.AC3;
            case EAC3_OBJECT_TYPE -> this.codec = AudioCodec.EAC3;
            default -> this.codecName = CodecNames.ofObjectType(stream.objectType());
        }
    }

    /**
     * Why samples with this entry can't get played, or NULL if they can.
     */
    @Nullable
    VideoFormatException getProblem() {
        if (this.codec == null) return new VideoFormatException(Problem.AUDIO_CODEC, this.codecName);
        return (this.codec == AudioCodec.PCM) ? this.createPcmFormat().getProblem() : null;
    }

    private PcmFormat createPcmFormat() {
        // Broken files can claim to have millions of channels
        int channels = Math.max(0, Math.min(MAX_LISTED_CHANNELS, this.channels));
        List<Speaker> speakers = (channels == 0) ? List.of() : List.of((this.speakers != null) ? this.speakers : Speaker.getDefaults(channels));
        return new PcmFormat(this.encoding, this.bigEndian, this.bytes, this.bits, (int) Math.round(this.sampleRate), speakers);
    }

    /**
     * If the decoder of the other entry can go on with samples of this one. Only for entries without a {@link #getProblem()}.
     */
    boolean isCompatible(@NotNull AudioSetup other) {
        // The same decoder plays AC-3 and E-AC-3
        if (this.isAc3() ? !other.isAc3() : (this.codec != other.codec)) return false;
        return switch (this.codec) {
            case VORBIS -> Arrays.equals(this.codecPrivate, other.codecPrivate);
            // The packets contain everything that matters, except for which channel is where
            case OPUS -> CodecSetup.hasSameOpusChannels(this.codecPrivate, other.codecPrivate);
            case PCM -> this.createPcmFormat().equals(other.createPcmFormat());
            case FLAC -> this.sampleRate == other.sampleRate && this.channels == other.channels;
            // The decoders can handle a change of the channels
            case MP3, AC3, EAC3 -> this.sampleRate == other.sampleRate;
        };
    }

    private boolean isAc3() {
        return this.codec == AudioCodec.AC3 || this.codec == AudioCodec.EAC3;
    }

    /**
     * Replaces what the entry says with what the samples say.
     */
    void setFormat(@NotNull AudioFormat format) {
        this.sampleRate = format.sampleRate();
        this.channels = format.channels();
    }

    /**
     * For samples that turn out to have something else than what the entry says.
     *
     * @param codecName Name of the real codec, which isn't supported.
     */
    void setUnsupported(@NotNull String codecName) {
        this.codec = null;
        this.codecName = codecName;
    }

    /**
     * Returns NULL if the codec isn't supported.
     */
    @Nullable
    AudioCodec getCodec() {
        return this.codec;
    }

    /**
     * The name of the codec like people know it.
     */
    @NotNull
    String getCodecName() {
        return (this.codec != null) ? this.codec.getDisplayName() : this.codecName;
    }

    /**
     * Setup data of the codec, see {@link de.keksuccino.persephone.media.video.container.AudioTrackInfo#codecPrivate()}. Only for entries without a {@link #getProblem()}.
     */
    byte @NotNull [] getCodecPrivate() {
        return (this.codec == AudioCodec.PCM) ? this.createPcmFormat().toCodecPrivate() : this.codecPrivate;
    }

    int getChannels() {
        return this.channels;
    }

    double getSampleRate() {
        return this.sampleRate;
    }

    /**
     * How many bytes of PCM belong to the same moment, or 0 for all other codecs.
     */
    int getPcmFrameSize() {
        return (this.codec == AudioCodec.PCM) ? this.bytes * this.channels : 0;
    }

}
