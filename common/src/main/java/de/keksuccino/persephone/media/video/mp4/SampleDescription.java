package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.Arrays;

/**
 * One sample entry of the Sample Description Box (stsd, ISO/IEC 14496-12, section 8.5.2): the codec of a track and everything it needs. Tracks can have several ones and switch between them.
 */
final class SampleDescription {

    /** Every sample entry starts with 6 unused bytes and the number of the data reference. */
    private static final int COMMON_SIZE = 8;
    private static final int VIDEO_FIELDS_SIZE = COMMON_SIZE + 70;
    private static final int AUDIO_FIELDS_SIZE = COMMON_SIZE + 20;
    /** QuickTime files can have more fields for audio, depending on the version of the entry. */
    private static final int AUDIO_VERSION_1_SIZE = 16;
    private static final int AUDIO_VERSION_2_SIZE = 36;
    private static final int MAX_CODEC_PRIVATE_SIZE = 1024 * 1024;

    private final TrackType type;
    private final int entryType;
    @Nullable
    private VideoCodec videoCodec;
    @Nullable
    private AudioCodec audioCodec;
    @NotNull
    private String codecName;
    private byte @NotNull [] codecPrivate = CodecSetup.NONE;
    private int width;
    private int height;
    private long pixelWidth = 1;
    private long pixelHeight = 1;
    @NotNull
    private ColorInfo colorInfo = ColorInfo.UNKNOWN;
    /** If the colors come from a "colr" box, which counts more than what the setup data of the codec says. */
    private boolean colorsFound;
    private int channels;
    private double sampleRate;

    private SampleDescription(@NotNull TrackType type, int entryType) {
        this.type = type;
        this.entryType = entryType;
        this.codecName = CodecNames.ofSampleEntry(entryType);
        switch (entryType) {
            case BoxTypes.AV01 -> this.videoCodec = VideoCodec.AV1;
            case BoxTypes.VP09 -> this.videoCodec = VideoCodec.VP9;
            case BoxTypes.VP08 -> this.videoCodec = VideoCodec.VP8;
            case BoxTypes.OPUS -> this.audioCodec = AudioCodec.OPUS;
            default -> {
            }
        }
    }

    /**
     * Reads the sample entry that the reader is at.
     *
     * @param extendedAudio If the box around it has the version 1. An audio entry with version 1 is the one of the ISO standard then, and not the one of QuickTime, which has other fields.
     */
    @NotNull
    static SampleDescription read(@NotNull BoxReader reader, @NotNull TrackType type, boolean extendedAudio) throws IOException {
        SampleDescription description = new SampleDescription(type, reader.getType());
        long position = reader.getDataPosition();
        long end = reader.getDataEnd();
        if (type == TrackType.VIDEO && reader.loadData(VIDEO_FIELDS_SIZE)) {
            description.width = reader.getShort(24);
            description.height = reader.getShort(26);
            description.readBoxes(reader, position + VIDEO_FIELDS_SIZE, end, false);
        } else if (type == TrackType.AUDIO && reader.loadData(AUDIO_FIELDS_SIZE)) {
            int version = reader.getShort(8);
            description.channels = reader.getShort(16);
            description.sampleRate = reader.getUnsignedInt(24) / 65536.0;
            int extension = switch (version) {
                case 1 -> extendedAudio ? 0 : AUDIO_VERSION_1_SIZE;
                case 2 -> AUDIO_VERSION_2_SIZE;
                default -> 0;
            };
            description.readBoxes(reader, position + AUDIO_FIELDS_SIZE + extension, end, false);
        }
        return description;
    }

    private void readBoxes(BoxReader reader, long position, long end, boolean nested) throws IOException {
        long next;
        for (long child = position; reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            switch (reader.getType()) {
                case BoxTypes.AV1C -> this.readAv1Setup(readContent(reader));
                case BoxTypes.VPCC -> this.readVpxSetup(readContent(reader));
                case BoxTypes.DOPS -> this.readOpusSetup(readContent(reader));
                case BoxTypes.ESDS -> this.readElementaryStream(readContent(reader));
                case BoxTypes.COLR -> this.readColors(reader);
                case BoxTypes.PASP -> {
                    if (reader.loadData(8) && reader.getInt(0) != 0 && reader.getInt(4) != 0) {
                        this.pixelWidth = reader.getUnsignedInt(0);
                        this.pixelHeight = reader.getUnsignedInt(4);
                    }
                }
                // QuickTime files put some of the boxes into this one
                case BoxTypes.WAVE -> {
                    if (!nested) this.readBoxes(reader, reader.getDataPosition(), next, true);
                }
                default -> {
                }
            }
        }
    }

    private static byte[] readContent(BoxReader reader) throws IOException {
        if (reader.getDataSize() > MAX_CODEC_PRIVATE_SIZE) return CodecSetup.NONE;
        byte[] content = reader.readBytes(reader.getDataPosition(), (int) reader.getDataSize());
        return (content == null) ? CodecSetup.NONE : content;
    }

    private void readAv1Setup(byte[] content) {
        if (this.videoCodec == VideoCodec.AV1) this.codecPrivate = content;
    }

    private void readVpxSetup(byte[] content) {
        if (this.videoCodec == VideoCodec.VP9) this.codecPrivate = CodecSetup.toVp9Features(content);
        if (!this.colorsFound) this.colorInfo = CodecSetup.toColorInfo(content);
    }

    private void readOpusSetup(byte[] content) {
        if (this.audioCodec != AudioCodec.OPUS) return;
        this.codecPrivate = CodecSetup.toOpusHead(content);
        if (this.codecPrivate.length > 0) this.channels = CodecSetup.getOpusChannels(this.codecPrivate);
    }

    private void readElementaryStream(byte[] content) {
        ElementaryStream stream = ElementaryStream.parse(content);
        if (stream == null || (this.entryType != BoxTypes.MP4A && this.entryType != BoxTypes.MP4V)) return;
        if (stream.objectType() == CodecSetup.VORBIS_OBJECT_TYPE && this.type == TrackType.AUDIO) {
            this.audioCodec = AudioCodec.VORBIS;
            this.codecPrivate = CodecSetup.toXiphLacing(stream.setupData());
            // The sample entry of "mp4a" can always claim to have 2 channels
            int channels = CodecSetup.getVorbisChannels(this.codecPrivate);
            if (channels > 0) this.channels = channels;
        } else {
            this.codecName = CodecNames.ofObjectType(stream.objectType());
        }
    }

    /**
     * Section 12.1.5. The version of QuickTime has no flag for the range. Color profiles (ICC) can't be used here.
     */
    private void readColors(BoxReader reader) throws IOException {
        if (!reader.loadData(10)) return;
        int colorType = reader.getInt(0);
        if (colorType != BoxTypes.NCLX && colorType != BoxTypes.NCLC) return;
        int primaries = reader.getShort(4);
        int transferCharacteristics = reader.getShort(6);
        int matrixCoefficients = reader.getShort(8);
        int range = 0;
        if (colorType == BoxTypes.NCLX && reader.loadData(11)) range = ((reader.getByte(10) & 0x80) != 0) ? 2 : 1;
        this.colorInfo = new ColorInfo(primaries, transferCharacteristics, matrixCoefficients, range, this.colorInfo.bitsPerChannel());
        this.colorsFound = true;
    }

    /**
     * Why samples with this entry can't get played, or NULL if they can.
     */
    @Nullable
    VideoFormatException getProblem() {
        if (this.entryType == BoxTypes.ENCV || this.entryType == BoxTypes.ENCA) return new VideoFormatException(Problem.ENCRYPTED);
        return switch (this.type) {
            case VIDEO -> (this.videoCodec != null) ? null : new VideoFormatException(Problem.VIDEO_CODEC, this.codecName);
            case AUDIO -> {
                if (this.audioCodec == null) yield new VideoFormatException(Problem.AUDIO_CODEC, this.codecName);
                yield (this.channels <= AudioDecoder.MAX_CHANNELS) ? null : new VideoFormatException(Problem.AUDIO_CHANNELS, this.channels);
            }
            case SUBTITLES -> new VideoFormatException(Problem.SUBTITLE_FORMAT, this.codecName);
        };
    }

    /**
     * If the decoder of the other entry can go on with samples of this one. Video and Opus packets contain everything that matters, Vorbis needs the same headers.
     */
    boolean isCompatible(@NotNull SampleDescription other) {
        if (this.getProblem() != null || this.videoCodec != other.videoCodec || this.audioCodec != other.audioCodec) return false;
        return this.audioCodec != AudioCodec.VORBIS || Arrays.equals(this.codecPrivate, other.codecPrivate);
    }

    /**
     * The name of the codec like people know it.
     */
    @NotNull
    String getCodecName() {
        if (this.videoCodec != null) return this.videoCodec.getDisplayName();
        return (this.audioCodec != null) ? this.audioCodec.getDisplayName() : this.codecName;
    }

    @Nullable
    VideoCodec getVideoCodec() {
        return this.videoCodec;
    }

    @Nullable
    AudioCodec getAudioCodec() {
        return this.audioCodec;
    }

    /**
     * Setup data of the codec in the format of Matroska files.
     */
    byte @NotNull [] getCodecPrivate() {
        return this.codecPrivate;
    }

    int getWidth() {
        return this.width;
    }

    int getHeight() {
        return this.height;
    }

    /**
     * How wide a pixel is, compared to {@link #getPixelHeight()}.
     */
    long getPixelWidth() {
        return this.pixelWidth;
    }

    long getPixelHeight() {
        return this.pixelHeight;
    }

    @NotNull
    ColorInfo getColorInfo() {
        return this.colorInfo;
    }

    int getChannels() {
        return this.channels;
    }

    double getSampleRate() {
        return this.sampleRate;
    }

}
