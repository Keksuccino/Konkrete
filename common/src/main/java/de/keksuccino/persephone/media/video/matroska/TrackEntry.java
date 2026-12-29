package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.subtitle.SubtitleFormat;
import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.LanguageTags;
import de.keksuccino.persephone.media.video.container.SubtitleTrackInfo;
import de.keksuccino.persephone.media.video.container.TrackFlag;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import de.keksuccino.persephone.media.video.opus.OpusPackets;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * One entry of the Tracks element (RFC 9559, section 5.1.4) with everything that matters for playing the track.
 */
final class TrackEntry {

    // TrackType
    private static final int TYPE_VIDEO = 1;
    private static final int TYPE_AUDIO = 2;
    private static final int TYPE_SUBTITLES = 17;

    /** Broken files can claim to have millions of tracks, and every one of them needs memory. */
    private static final int MAX_TRACKS = 1000;
    private static final int MAX_CODEC_PRIVATE_SIZE = 4 * 1024 * 1024;
    private static final int MAX_SAMPLE_RATE = 1_000_000;
    private static final long MAX_DURATION_NANOS = 1_000_000_000_000L;
    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    /** The language of tracks that don't have one. Programs leave out values that are the default. */
    private static final String DEFAULT_LANGUAGE = "eng";
    /** RFC 7845, section 4.6. */
    private static final long OPUS_SEEK_PRE_ROLL_NANOS = 80_000_000L;
    private static final byte[] EMPTY = new byte[0];

    private long number;
    private int type;
    @NotNull
    private String codecId = "";
    private long codecPrivatePosition;
    private int codecPrivateSize;
    @NotNull
    private ContentEncoding encoding = ContentEncoding.NONE;
    private long defaultDurationNanos;
    private long codecDelayNanos;
    private long seekPreRollNanos;
    private final Set<TrackFlag> flags = EnumSet.of(TrackFlag.DEFAULT);
    @NotNull
    private String language = DEFAULT_LANGUAGE;
    /** Replaces the other language if it's there. */
    @Nullable
    private String languageTag;
    @Nullable
    private String name;
    private final VideoSettings video = new VideoSettings();
    private double sampleRate = 8000;
    private int channels = 1;
    private TrackInfo info;

    private TrackEntry() {
    }

    /**
     * Reads the video, audio and subtitle tracks of the Tracks element that the reader is at.
     */
    @NotNull
    static List<TrackEntry> readAll(@NotNull EbmlReader reader) throws IOException {
        List<TrackEntry> tracks = new ArrayList<>();
        long end = reader.getDataEnd();
        long next;
        for (long child = reader.getDataPosition(); reader.readChild(child, end) && tracks.size() < MAX_TRACKS; child = next) {
            next = reader.getDataEnd();
            if (reader.getId() != ElementIds.TRACK_ENTRY) continue;
            TrackEntry track = new TrackEntry();
            track.read(reader, reader.getDataPosition(), next);
            TrackType type = track.getType();
            if (type == null) continue;
            track.info = track.createInfo(type);
            tracks.add(track);
        }
        return tracks;
    }

    private void read(EbmlReader reader, long position, long end) throws IOException {
        long next;
        for (long child = position; reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            switch (reader.getId()) {
                case ElementIds.TRACK_NUMBER -> this.number = reader.readUnsigned(0);
                case ElementIds.TRACK_TYPE -> this.type = (int) reader.readUnsigned(0, 0, 255);
                case ElementIds.FLAG_ENABLED -> this.setFlag(TrackFlag.DISABLED, reader.readUnsigned(1) == 0);
                case ElementIds.FLAG_DEFAULT -> this.setFlag(TrackFlag.DEFAULT, reader.readUnsigned(1) != 0);
                case ElementIds.FLAG_FORCED -> this.setFlag(TrackFlag.FORCED, reader.readUnsigned(0) != 0);
                case ElementIds.FLAG_HEARING_IMPAIRED -> this.setFlag(TrackFlag.HEARING_IMPAIRED, reader.readUnsigned(0) != 0);
                case ElementIds.FLAG_VISUAL_IMPAIRED -> this.setFlag(TrackFlag.VISUAL_IMPAIRED, reader.readUnsigned(0) != 0);
                case ElementIds.FLAG_ORIGINAL -> this.setFlag(TrackFlag.ORIGINAL, reader.readUnsigned(0) != 0);
                case ElementIds.FLAG_COMMENTARY -> this.setFlag(TrackFlag.COMMENTARY, reader.readUnsigned(0) != 0);
                case ElementIds.LANGUAGE -> this.language = reader.readString();
                case ElementIds.LANGUAGE_BCP_47 -> this.languageTag = reader.readString();
                case ElementIds.NAME -> this.name = reader.readText();
                case ElementIds.DEFAULT_DURATION -> this.defaultDurationNanos = reader.readUnsigned(0, 0, MAX_DURATION_NANOS);
                case ElementIds.CODEC_ID -> this.codecId = reader.readString();
                case ElementIds.CODEC_PRIVATE -> {
                    this.codecPrivatePosition = reader.getDataPosition();
                    this.codecPrivateSize = (reader.getDataSize() <= MAX_CODEC_PRIVATE_SIZE) ? (int) reader.getDataSize() : 0;
                }
                case ElementIds.CODEC_DELAY -> this.codecDelayNanos = reader.readUnsigned(0, 0, MAX_DURATION_NANOS);
                case ElementIds.SEEK_PRE_ROLL -> this.seekPreRollNanos = reader.readUnsigned(0, 0, MAX_DURATION_NANOS);
                case ElementIds.VIDEO -> this.video.read(reader);
                case ElementIds.AUDIO -> this.readAudio(reader, reader.getDataPosition(), next);
                case ElementIds.CONTENT_ENCODINGS -> this.encoding = ContentEncoding.read(reader);
                default -> {}
            }
        }
        if (this.codecId.equals(CodecIds.VIDEO_FOR_WINDOWS)) this.codecId = CodecIds.getVideoForWindowsId(this.readCodecPrivate(reader));
    }

    private void setFlag(TrackFlag flag, boolean value) {
        if (value) {
            this.flags.add(flag);
        } else {
            this.flags.remove(flag);
        }
    }

    private void readAudio(EbmlReader reader, long position, long end) throws IOException {
        for (long child = position; reader.readChild(child, end); child = reader.getDataEnd()) {
            switch (reader.getId()) {
                case ElementIds.SAMPLING_FREQUENCY -> {
                    double sampleRate = reader.readFloat(this.sampleRate);
                    if (sampleRate >= 1 && sampleRate <= MAX_SAMPLE_RATE) this.sampleRate = sampleRate;
                }
                case ElementIds.CHANNELS -> this.channels = (int) reader.readUnsigned(1, 1, 255);
                default -> {}
            }
        }
    }

    @Nullable
    private TrackType getType() {
        return switch (this.type) {
            case TYPE_VIDEO -> TrackType.VIDEO;
            case TYPE_AUDIO -> TrackType.AUDIO;
            case TYPE_SUBTITLES -> TrackType.SUBTITLES;
            default -> null;
        };
    }

    private TrackInfo createInfo(TrackType type) {
        String language = LanguageTags.normalize((this.languageTag != null) ? this.languageTag : this.language);
        String name = (this.name == null || this.name.isBlank()) ? null : this.name;
        return new TrackInfo(this.number, type, this.getCodecName(type), language, name, Collections.unmodifiableSet(this.flags), this.findProblem(type));
    }

    private String getCodecName(TrackType type) {
        return switch (type) {
            case VIDEO -> {
                VideoCodec codec = CodecIds.getVideoCodec(this.codecId);
                yield (codec != null) ? codec.getDisplayName() : CodecIds.getUnsupportedName(this.codecId);
            }
            case AUDIO -> {
                AudioCodec codec = CodecIds.getAudioCodec(this.codecId);
                yield (codec != null) ? codec.getDisplayName() : CodecIds.getUnsupportedName(this.codecId);
            }
            case SUBTITLES -> {
                SubtitleFormat format = CodecIds.getSubtitleFormat(this.codecId);
                yield (format != null) ? format.getDisplayName() : CodecIds.getUnsupportedName(this.codecId);
            }
        };
    }

    @Nullable
    private VideoFormatException findProblem(TrackType type) {
        VideoFormatException encodingProblem = this.encoding.getProblem();
        if (encodingProblem != null) return encodingProblem;
        if (this.number <= 0 || this.codecId.isEmpty()) return new VideoFormatException(Problem.BROKEN_DATA, "track without number or codec");
        return switch (type) {
            case VIDEO -> (CodecIds.getVideoCodec(this.codecId) != null) ? null : new VideoFormatException(Problem.VIDEO_CODEC, this.getCodecName(type));
            case AUDIO -> {
                if (CodecIds.getAudioCodec(this.codecId) == null) yield new VideoFormatException(Problem.AUDIO_CODEC, this.getCodecName(type));
                yield (this.channels <= AudioDecoder.MAX_CHANNELS) ? null : new VideoFormatException(Problem.AUDIO_CHANNELS, this.channels);
            }
            case SUBTITLES -> (CodecIds.getSubtitleFormat(this.codecId) != null) ? null : new VideoFormatException(Problem.SUBTITLE_FORMAT, this.getCodecName(type));
        };
    }

    @NotNull
    TrackInfo getInfo() {
        return this.info;
    }

    /**
     * The number that the blocks of the track have.
     */
    long getNumber() {
        return this.number;
    }

    /**
     * Returns NULL for all other tracks, and for codecs that aren't supported.
     */
    @Nullable
    VideoCodec getVideoCodec() {
        return CodecIds.getVideoCodec(this.codecId);
    }

    @NotNull
    ContentEncoding getEncoding() {
        return this.encoding;
    }

    /**
     * Duration of one frame, 0 if the file doesn't have it.
     */
    long getDefaultDurationNanos() {
        return this.defaultDurationNanos;
    }

    /**
     * Returns NULL for all other tracks, and for formats that aren't supported.
     */
    @Nullable
    SubtitleFormat getSubtitleFormat() {
        return CodecIds.getSubtitleFormat(this.codecId);
    }

    /**
     * Only for video tracks without a problem.
     */
    @NotNull
    VideoTrackInfo toVideoTrack(@NotNull EbmlReader reader) throws IOException {
        // With Video for Windows, it's not the data that decoders know
        byte[] codecPrivate = this.codecId.startsWith(CodecIds.VIDEO_FOR_WINDOWS) ? EMPTY : this.readCodecPrivate(reader);
        return new VideoTrackInfo(this.info, CodecIds.getVideoCodec(this.codecId), codecPrivate, this.video.width, this.video.height, this.video.getDisplayWidth(), this.video.getDisplayHeight(), this.defaultDurationNanos, this.video.colorInfo);
    }

    /**
     * Only for audio tracks without a problem.
     */
    @NotNull
    AudioTrackInfo toAudioTrack(@NotNull EbmlReader reader) throws IOException {
        AudioCodec codec = CodecIds.getAudioCodec(this.codecId);
        byte[] codecPrivate = this.readCodecPrivate(reader);
        long codecDelayNanos = this.codecDelayNanos;
        long seekPreRollNanos = this.seekPreRollNanos;
        if (codec == AudioCodec.OPUS) {
            // Both have to be in the file, but some programs leave them out. The header of the codec also knows the delay
            if (codecDelayNanos == 0) codecDelayNanos = OpusPackets.getPreSkip(codecPrivate) * NANOS_PER_SECOND / OpusPackets.SAMPLE_RATE;
            if (seekPreRollNanos == 0) seekPreRollNanos = OPUS_SEEK_PRE_ROLL_NANOS;
        }
        return new AudioTrackInfo(this.info, codec, codecPrivate, this.sampleRate, this.channels, codecDelayNanos, seekPreRollNanos);
    }

    /**
     * Only for subtitle tracks without a problem.
     */
    @NotNull
    SubtitleTrackInfo toSubtitleTrack(@NotNull EbmlReader reader) throws IOException {
        return new SubtitleTrackInfo(this.info, CodecIds.getSubtitleFormat(this.codecId), this.readCodecPrivate(reader));
    }

    private byte[] readCodecPrivate(EbmlReader reader) throws IOException {
        byte[] data = reader.readBytes(this.codecPrivatePosition, this.codecPrivateSize);
        if (data != null && this.encoding.changesCodecPrivate()) data = this.encoding.decode(data, 0, data.length);
        return (data == null) ? EMPTY : data;
    }

}
