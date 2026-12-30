package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.subtitle.SubtitleFormat;
import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.container.ChromaPosition;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.container.HdrMetadata;
import de.keksuccino.persephone.media.video.container.TrackType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * One sample entry of the Sample Description Box (stsd, ISO/IEC 14496-12, section 8.5.2): the codec of a track and everything it needs. Tracks can have several ones and switch between them.
 */
final class SampleDescription {

    /** Every sample entry starts with 6 unused bytes and the number of the data reference. */
    private static final int COMMON_SIZE = 8;
    private static final int VIDEO_FIELDS_SIZE = COMMON_SIZE + 70;
    private static final int MAX_CODEC_PRIVATE_SIZE = 1024 * 1024;

    private final TrackType type;
    private final int entryType;
    @Nullable
    private VideoCodec videoCodec;
    /** NULL for all other tracks. */
    @Nullable
    private AudioSetup audio;
    /** NULL for all other tracks, and if it isn't supported. */
    @Nullable
    private SubtitleFormat subtitleFormat;
    @NotNull
    private String codecName;
    private byte @NotNull [] codecPrivate = CodecSetup.NONE;
    private int width;
    private int height;
    private long pixelWidth = 1;
    private long pixelHeight = 1;
    @NotNull
    private ColorInfo colorInfo = ColorInfo.UNKNOWN;
    @NotNull
    private HdrMetadata hdrMetadata = HdrMetadata.UNKNOWN;
    /** If the colors come from a "colr" box, which counts more than what the setup data of the codec says. */
    private boolean colorsFound;

    private SampleDescription(@NotNull TrackType type, int entryType) {
        this.type = type;
        this.entryType = entryType;
        this.codecName = CodecNames.ofSampleEntry(entryType);
        switch (entryType) {
            case BoxTypes.AV01 -> this.videoCodec = VideoCodec.AV1;
            case BoxTypes.VP09 -> this.videoCodec = VideoCodec.VP9;
            case BoxTypes.VP08 -> this.videoCodec = VideoCodec.VP8;
            default -> {
            }
        }
    }

    /**
     * Reads the sample entry that the reader is at.
     *
     * @param extendedAudio See {@link AudioSetup#read(BoxReader, boolean, long)}, like the next one.
     */
    @NotNull
    static SampleDescription read(@NotNull BoxReader reader, @NotNull TrackType type, boolean extendedAudio, long timeScale) throws IOException {
        SampleDescription description = new SampleDescription(type, reader.getType());
        long position = reader.getDataPosition();
        long end = reader.getDataEnd();
        if (type == TrackType.VIDEO && reader.loadData(VIDEO_FIELDS_SIZE)) {
            description.width = reader.getShort(24);
            description.height = reader.getShort(26);
            description.readBoxes(reader, position + VIDEO_FIELDS_SIZE, end);
        } else if (type == TrackType.AUDIO) {
            description.audio = AudioSetup.read(reader, extendedAudio, timeScale);
        } else if (type == TrackType.SUBTITLES) {
            description.subtitleFormat = SubtitleSetup.getFormat(description.entryType);
            if (description.subtitleFormat != null) description.codecPrivate = SubtitleSetup.read(reader);
        }
        return description;
    }

    private void readBoxes(BoxReader reader, long position, long end) throws IOException {
        long next;
        for (long child = position; reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            switch (reader.getType()) {
                case BoxTypes.AV1C -> this.readAv1Setup(reader.readContent(MAX_CODEC_PRIVATE_SIZE));
                case BoxTypes.VPCC -> this.readVpxSetup(reader.readContent(MAX_CODEC_PRIVATE_SIZE));
                case BoxTypes.ESDS -> this.readElementaryStream(reader.readContent(MAX_CODEC_PRIVATE_SIZE));
                case BoxTypes.COLR -> this.readColors(reader);
                // The position of red, green, blue and white in the color diagram, two shorts for each, and then the largest and the smallest brightness (ISO/IEC 14496-12, section 12.1.6)
                case BoxTypes.MDCV -> {
                    if (reader.loadData(20)) this.hdrMetadata = new HdrMetadata(reader.getUnsignedInt(16) / 10000.0F, this.hdrMetadata.contentPeak());
                }
                // MaxCLL and MaxFALL
                case BoxTypes.CLLI -> {
                    if (reader.loadData(4)) this.hdrMetadata = new HdrMetadata(this.hdrMetadata.displayPeak(), reader.getShort(0));
                }
                // Like the two above, but with a version in front and another unit (VP Codec ISO Media File Format Binding)
                case BoxTypes.SMDM -> {
                    if (reader.loadData(24)) this.hdrMetadata = new HdrMetadata(reader.getUnsignedInt(20) / 256.0F, this.hdrMetadata.contentPeak());
                }
                case BoxTypes.COLL -> {
                    if (reader.loadData(8)) this.hdrMetadata = new HdrMetadata(this.hdrMetadata.displayPeak(), reader.getShort(4));
                }
                case BoxTypes.PASP -> {
                    if (reader.loadData(8) && reader.getInt(0) != 0 && reader.getInt(4) != 0) {
                        this.pixelWidth = reader.getUnsignedInt(0);
                        this.pixelHeight = reader.getUnsignedInt(4);
                    }
                }
                default -> {
                }
            }
        }
    }

    private void readAv1Setup(byte[] content) {
        if (this.videoCodec == VideoCodec.AV1) this.codecPrivate = content;
    }

    private void readVpxSetup(byte[] content) {
        if (this.videoCodec == VideoCodec.VP9) this.codecPrivate = CodecSetup.toVp9Features(content);
        if (!this.colorsFound) this.colorInfo = CodecSetup.toColorInfo(content);
    }

    /**
     * None of the supported video codecs uses this, it only tells the name of the codec.
     */
    private void readElementaryStream(byte[] content) {
        ElementaryStream stream = (this.entryType == BoxTypes.MP4V) ? ElementaryStream.parse(content) : null;
        if (stream != null) this.codecName = CodecNames.ofObjectType(stream.objectType());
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
        this.colorInfo = new ColorInfo(primaries, transferCharacteristics, matrixCoefficients, range, this.colorInfo.bitsPerChannel(), ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN);
        this.colorsFound = true;
    }

    /**
     * Why samples with this entry can't get played, or NULL if they can.
     */
    @Nullable
    VideoFormatException getProblem() {
        switch (this.entryType) {
            case BoxTypes.ENCV, BoxTypes.ENCA, BoxTypes.ENCT, BoxTypes.ENCS -> {
                return new VideoFormatException(Problem.ENCRYPTED);
            }
            default -> {
            }
        }
        return switch (this.type) {
            case VIDEO -> (this.videoCodec != null) ? null : new VideoFormatException(Problem.VIDEO_CODEC, this.codecName);
            case AUDIO -> this.audio.getProblem();
            case SUBTITLES -> (this.subtitleFormat != null) ? null : new VideoFormatException(Problem.SUBTITLE_FORMAT, this.codecName);
        };
    }

    /**
     * If the decoder of the other entry can go on with samples of this one. Video packets contain everything that matters, and the renderers for subtitles know all entries of the track.
     */
    boolean isCompatible(@NotNull SampleDescription other) {
        if (this.getProblem() != null || this.videoCodec != other.videoCodec || this.subtitleFormat != other.subtitleFormat) return false;
        return this.audio == null || this.audio.isCompatible(other.audio);
    }

    /**
     * The name of the codec like people know it.
     */
    @NotNull
    String getCodecName() {
        if (this.videoCodec != null) return this.videoCodec.getDisplayName();
        if (this.subtitleFormat != null) return this.subtitleFormat.getDisplayName();
        return (this.audio != null) ? this.audio.getCodecName() : this.codecName;
    }

    @Nullable
    VideoCodec getVideoCodec() {
        return this.videoCodec;
    }

    /**
     * Returns NULL for all other tracks.
     */
    @Nullable
    AudioSetup getAudio() {
        return this.audio;
    }

    /**
     * Returns NULL for all other tracks, and if it isn't supported.
     */
    @Nullable
    SubtitleFormat getSubtitleFormat() {
        return this.subtitleFormat;
    }

    /**
     * If all subtitles with this entry should also get shown to people who understand the language of the video.
     */
    boolean isForced() {
        return SubtitleSetup.isForced(this.entryType, this.codecPrivate);
    }

    /**
     * Type of the box, see {@link BoxTypes}.
     */
    int getEntryType() {
        return this.entryType;
    }

    /**
     * Setup data of the codec in the format of Matroska files. Not for audio, see {@link AudioSetup#getCodecPrivate()}. For subtitles, it's what {@link SubtitleSetup#read(BoxReader)} has found.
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
        return this.colorInfo.withHdrMetadata(this.hdrMetadata);
    }

}
