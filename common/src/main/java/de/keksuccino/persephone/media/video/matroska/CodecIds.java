package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.AudioCodec;
import de.keksuccino.persephone.media.video.VideoCodec;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The codec IDs of Matroska files.
 */
final class CodecIds {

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
            "V_MS/VFW", "Video for Windows",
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
            "A_DTS", "DTS"
    };

    private CodecIds() {
    }

    /**
     * Returns NULL if the codec isn't supported.
     */
    @Nullable
    static VideoCodec getVideoCodec(@NotNull String codecId) {
        return switch (codecId) {
            case "V_AV1" -> VideoCodec.AV1;
            case "V_VP9" -> VideoCodec.VP9;
            case "V_VP8" -> VideoCodec.VP8;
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
     * The name of a codec that isn't supported, for error messages. Unknown codecs get named like their ID, but without the prefix for the track type.
     */
    @NotNull
    static String getName(@NotNull String codecId) {
        for (int i = 0; i < UNSUPPORTED.length; i += 2) {
            if (codecId.startsWith(UNSUPPORTED[i])) return UNSUPPORTED[i + 1];
        }
        return codecId.matches("[VA]_.+") ? codecId.substring(2) : codecId;
    }

}
