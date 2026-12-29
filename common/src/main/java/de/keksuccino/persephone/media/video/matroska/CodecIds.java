package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.subtitle.SubtitleFormat;
import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.VideoCodec;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * The codec IDs of Matroska files.
 */
final class CodecIds {

    /**
     * For video that comes from AVI files. The real codec is in the codec private data then, see {@link #getVideoForWindowsId(byte[])}.
     */
    static final String VIDEO_FOR_WINDOWS = "V_MS/VFW/FOURCC";
    /** Where the four characters for the codec are in the BITMAPINFOHEADER structure. */
    private static final int FOUR_CC_OFFSET = 16;
    private static final int FOUR_CC_SIZE = 4;

    /** Pairs of the start of a codec ID and the name like people know it. The first match counts, so longer IDs have to be in front of shorter ones. */
    private static final String[] UNSUPPORTED = {
            "V_MPEG4/ISO/AVC", "H.264",
            "V_MPEGH/ISO/HEVC", "H.265",
            "V_MPEGI/ISO/VVC", "H.266",
            "V_MPEG4", "MPEG-4",
            "V_MPEG2", "MPEG-2",
            "V_MPEG1", "MPEG-1",
            "V_THEORA", "Theora",
            "V_PRORES", "ProRes",
            "V_MJPEG", "Motion JPEG",
            VIDEO_FOR_WINDOWS + "/AVC1", "H.264",
            VIDEO_FOR_WINDOWS + "/H264", "H.264",
            VIDEO_FOR_WINDOWS + "/X264", "H.264",
            VIDEO_FOR_WINDOWS + "/HEVC", "H.265",
            VIDEO_FOR_WINDOWS + "/HVC1", "H.265",
            VIDEO_FOR_WINDOWS + "/XVID", "MPEG-4",
            VIDEO_FOR_WINDOWS + "/DIVX", "MPEG-4",
            VIDEO_FOR_WINDOWS + "/DX50", "MPEG-4",
            VIDEO_FOR_WINDOWS + "/FMP4", "MPEG-4",
            VIDEO_FOR_WINDOWS + "/MP4V", "MPEG-4",
            VIDEO_FOR_WINDOWS + "/MJPG", "Motion JPEG",
            "A_AAC", "AAC",
            "A_MPEG/L3", "MP3",
            "A_MPEG/L2", "MP2",
            "A_MPEG/L1", "MP1",
            "A_FLAC", "FLAC",
            "A_ALAC", "ALAC",
            "A_PCM", "PCM",
            "A_AC3", "AC-3",
            "A_EAC3", "E-AC-3",
            "A_TRUEHD", "TrueHD",
            "A_DTS", "DTS",
            "S_VOBSUB", "VobSub",
            "S_TEXT/WEBVTT", "WebVTT",
            "D_WEBVTT", "WebVTT",
            "S_TEXT/USF", "USF",
            "S_HDMV/TEXTST", "Blu-ray text",
            "S_DVBSUB", "DVB",
            "S_ARIBSUB", "ARIB",
            "S_KATE", "Kate"
    };

    private CodecIds() {
    }

    /**
     * Returns NULL if the codec isn't supported.
     */
    @Nullable
    static VideoCodec getVideoCodec(@NotNull String codecId) {
        return switch (codecId) {
            case "V_AV1", VIDEO_FOR_WINDOWS + "/AV01" -> VideoCodec.AV1;
            case "V_VP9", VIDEO_FOR_WINDOWS + "/VP90" -> VideoCodec.VP9;
            case "V_VP8", VIDEO_FOR_WINDOWS + "/VP80" -> VideoCodec.VP8;
            default -> null;
        };
    }

    /**
     * Returns NULL if the codec isn't supported.
     */
    @Nullable
    static AudioCodec getAudioCodec(@NotNull String codecId) {
        return switch (codecId) {
            case "A_VORBIS" -> AudioCodec.VORBIS;
            // The second one is from the time when Opus in Matroska wasn't official yet
            case "A_OPUS", "A_OPUS/EXPERIMENTAL" -> AudioCodec.OPUS;
            default -> null;
        };
    }

    /**
     * Returns NULL if the format isn't supported.
     */
    @Nullable
    static SubtitleFormat getSubtitleFormat(@NotNull String codecId) {
        return switch (codecId) {
            case "S_TEXT/UTF8", "S_TEXT/ASCII" -> SubtitleFormat.SRT;
            case "S_TEXT/ASS", "S_TEXT/SSA", "S_ASS", "S_SSA" -> SubtitleFormat.ASS;
            case "S_HDMV/PGS" -> SubtitleFormat.PGS;
            default -> null;
        };
    }

    /**
     * Returns an ID that contains the real codec, like "V_MS/VFW/FOURCC/VP90".
     *
     * @param codecPrivate A BITMAPINFOHEADER structure.
     */
    @NotNull
    static String getVideoForWindowsId(byte @NotNull [] codecPrivate) {
        if (codecPrivate.length < FOUR_CC_OFFSET + FOUR_CC_SIZE) return VIDEO_FOR_WINDOWS;
        String fourCc = new String(codecPrivate, FOUR_CC_OFFSET, FOUR_CC_SIZE, StandardCharsets.US_ASCII);
        return VIDEO_FOR_WINDOWS + "/" + fourCc.replaceAll("[^ -~]", "?").toUpperCase(Locale.ROOT);
    }

    /**
     * The name of a codec that isn't supported. Unknown codecs get named like their ID, but without the prefix for the track type.
     */
    @NotNull
    static String getUnsupportedName(@NotNull String codecId) {
        for (int i = 0; i < UNSUPPORTED.length; i += 2) {
            if (codecId.startsWith(UNSUPPORTED[i])) return UNSUPPORTED[i + 1];
        }
        if (codecId.startsWith(VIDEO_FOR_WINDOWS + "/")) return codecId.substring(VIDEO_FOR_WINDOWS.length() + 1);
        return codecId.matches("[A-Z]_.+") ? codecId.substring(2) : codecId;
    }

}
