package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.subtitle.SubtitleFormat;
import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.audio.Speaker;
import de.keksuccino.persephone.media.video.container.AudioFormat;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.LanguageTags;
import de.keksuccino.persephone.media.video.container.SubtitleTrackInfo;
import de.keksuccino.persephone.media.video.container.TrackFlag;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import de.keksuccino.persephone.media.video.opus.OpusPackets;
import de.keksuccino.persephone.media.video.pcm.PcmFormat;
import de.keksuccino.persephone.media.video.pcm.PcmFormat.Encoding;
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
    /** For all tracks together. The one of an ASS track is the start of its script, and some programs leave the fonts in there, which can have many megabytes. */
    private static final int MAX_CODEC_PRIVATE_SIZE = 64 * 1024 * 1024;
    private static final int MAX_SAMPLE_RATE = 1_000_000;
    private static final long MAX_DURATION_NANOS = 1_000_000_000_000L;
    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    /** The language of tracks that don't have one. Programs leave out values that are the default. */
    private static final String DEFAULT_LANGUAGE = "eng";
    private static final byte[] EMPTY = new byte[0];

    private long number;
    private int type;
    @NotNull
    private String codecId = "";
    private long codecPrivatePosition;
    private long codecPrivateSize;
    private byte @NotNull [] codecPrivate = EMPTY;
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
    /** Bits per sample. Only important for PCM, 0 if the file doesn't tell it. */
    private int bitDepth;
    private TrackInfo info;

    private TrackEntry() {
    }

    /**
     * Reads the video, audio and subtitle tracks of the Tracks element that the reader is at.
     */
    @NotNull
    static List<TrackEntry> readAll(@NotNull EbmlReader reader) throws IOException {
        List<TrackEntry> tracks = new ArrayList<>();
        int codecPrivateLimit = MAX_CODEC_PRIVATE_SIZE;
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
            if (track.info.isPlayable()) codecPrivateLimit -= track.loadCodecPrivate(reader, codecPrivateLimit);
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
                    this.codecPrivateSize = reader.getDataSize();
                }
                case ElementIds.CODEC_DELAY -> this.codecDelayNanos = reader.readUnsigned(0, 0, MAX_DURATION_NANOS);
                case ElementIds.SEEK_PRE_ROLL -> this.seekPreRollNanos = reader.readUnsigned(0, 0, MAX_DURATION_NANOS);
                case ElementIds.VIDEO -> this.video.read(reader);
                case ElementIds.AUDIO -> this.readAudio(reader, reader.getDataPosition(), next);
                case ElementIds.CONTENT_ENCODINGS -> this.encoding = ContentEncoding.read(reader);
                default -> {}
            }
        }
        if (!this.codecId.equals(CodecIds.VIDEO_FOR_WINDOWS) || this.encoding.getProblem() != null) return;
        // It only tells the real codec. That's not the data that decoders know
        this.loadCodecPrivate(reader, MAX_CODEC_PRIVATE_SIZE);
        this.codecId = CodecIds.getVideoForWindowsId(this.codecPrivate);
        this.codecPrivate = EMPTY;
        this.codecPrivateSize = 0;
    }

    /**
     * Reads the setup data of the codec. It stays empty if it's broken or larger than the limit.
     *
     * @return How large it is.
     */
    private int loadCodecPrivate(EbmlReader reader, int limit) throws IOException {
        byte[] data = (this.codecPrivateSize <= limit) ? reader.readBytes(this.codecPrivatePosition, (int) this.codecPrivateSize) : null;
        if (data != null && this.encoding.changesCodecPrivate()) data = this.encoding.decode(data, 0, data.length);
        if (data != null && data.length <= limit) this.codecPrivate = data;
        return this.codecPrivate.length;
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
                case ElementIds.BIT_DEPTH -> this.bitDepth = (int) reader.readUnsigned(0, 0, 255);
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
                AudioCodec codec = CodecIds.getAudioCodec(this.codecId);
                if (codec == null) yield new VideoFormatException(Problem.AUDIO_CODEC, this.getCodecName(type));
                yield (codec == AudioCodec.PCM) ? this.createPcmFormat().getProblem() : null;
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

    /**
     * Returns NULL for all other tracks, and for codecs that aren't supported.
     */
    @Nullable
    AudioCodec getAudioCodec() {
        return CodecIds.getAudioCodec(this.codecId);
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
     * If the track has WebVTT subtitles that are stored in the way of Matroska, and not in the older one of WebM.
     */
    boolean hasOfficialWebVtt() {
        return this.codecId.equals(CodecIds.WEBVTT);
    }

    /**
     * Only for video tracks without a problem.
     */
    @NotNull
    VideoTrackInfo toVideoTrack() {
        return new VideoTrackInfo(this.info, CodecIds.getVideoCodec(this.codecId), this.codecPrivate, this.video.width, this.video.height, this.video.getDisplayWidth(), this.video.getDisplayHeight(), this.defaultDurationNanos, this.video.colorInfo);
    }

    /**
     * Only for audio tracks without a problem.
     */
    @NotNull
    AudioTrackInfo toAudioTrack() {
        AudioCodec codec = CodecIds.getAudioCodec(this.codecId);
        long codecDelayNanos = this.codecDelayNanos;
        // It has to be in the file, but some programs leave it out. The header of the codec also knows it
        if ((codec == AudioCodec.OPUS) && (codecDelayNanos == 0)) codecDelayNanos = OpusPackets.getPreSkip(this.codecPrivate) * NANOS_PER_SECOND / OpusPackets.SAMPLE_RATE;
        byte[] codecPrivate = (codec == AudioCodec.PCM) ? this.createPcmFormat().toCodecPrivate() : this.codecPrivate;
        return new AudioTrackInfo(this.info, codec, codecPrivate, this.sampleRate, this.channels, codecDelayNanos, Math.max(codec.getPreRollNanos(), this.seekPreRollNanos));
    }

    /**
     * Only for PCM tracks. Matroska has no way to tell the speakers of the channels, so they have the default order.
     */
    private PcmFormat createPcmFormat() {
        int sampleRate = (int) Math.round(this.sampleRate);
        Speaker[] speakers = Speaker.getDefaults(this.channels);
        if (this.codecId.equals(CodecIds.PCM_FLOAT)) return PcmFormat.ofFloats(false, (this.bitDepth == 0) ? 4 : (this.bitDepth / 8), sampleRate, speakers);
        // Samples always have whole bytes. The unused bits of odd sizes are the lowest ones
        int bytes = (this.bitDepth == 0) ? 2 : ((this.bitDepth + 7) / 8);
        return PcmFormat.ofIntegers((bytes == 1) ? Encoding.UNSIGNED : Encoding.SIGNED, this.codecId.equals(CodecIds.PCM_BIG_ENDIAN), bytes, sampleRate, speakers);
    }

    /**
     * Replaces what the header of the track says about its sound with what its packets say.
     */
    void setAudioFormat(@NotNull AudioFormat format) {
        this.sampleRate = format.sampleRate();
        this.channels = format.channels();
    }

    /**
     * For audio whose packets turn out to have another codec than what the header of the track says.
     *
     * @param codecName Name of the real codec, which isn't supported.
     */
    void setUnsupported(@NotNull String codecName) {
        this.info = new TrackInfo(this.info.number(), this.info.type(), codecName, this.info.language(), this.info.name(), this.info.flags(), new VideoFormatException(Problem.AUDIO_CODEC, codecName));
    }

    /**
     * Only for subtitle tracks without a problem.
     */
    @NotNull
    SubtitleTrackInfo toSubtitleTrack() {
        return new SubtitleTrackInfo(this.info, CodecIds.getSubtitleFormat(this.codecId), this.codecPrivate);
    }

}
