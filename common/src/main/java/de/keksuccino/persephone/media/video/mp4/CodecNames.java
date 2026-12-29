package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;

/**
 * The names of codecs that aren't supported, like people know them.
 */
final class CodecNames {

    private CodecNames() {
    }

    /**
     * @param type Type of the sample entry of the track. Unknown ones are the name themselves.
     */
    @NotNull
    static String ofSampleEntry(int type) {
        String name = BoxTypes.getName(type);
        return switch (name) {
            case "avc1", "avc2", "avc3", "avc4", "dva1", "dvav" -> "H.264";
            case "hvc1", "hvc2", "hev1", "hev2", "lhv1", "dvh1", "dvhe" -> "H.265";
            case "vvc1", "vvi1" -> "H.266";
            case "s263", "h263", "H263" -> "H.263";
            case "mp4v", "XVID", "xvid", "DIVX", "divx", "DX50" -> "MPEG-4";
            case "mp2v", "m2v1", "hdv1", "hdv2", "hdv3", "hdv5", "hdv6", "hdv7" -> "MPEG-2";
            case "mp1v", "m1v", "mpeg" -> "MPEG-1";
            case "jpeg", "mjpa", "mjpb", "mjpg", "MJPG", "AVDJ" -> "Motion JPEG";
            case "mjp2" -> "JPEG 2000";
            case "png" -> "PNG";
            case "apco", "apcs", "apcn", "apch", "ap4h", "ap4x" -> "ProRes";
            case "AVdn", "AVdh" -> "DNxHD";
            case "vc-1", "ovc1" -> "VC-1";
            case "dav1" -> "Dolby Vision";
            case "SVQ1", "SVQ3" -> "Sorenson Video";
            case "cvid" -> "Cinepak";
            case "rle" -> "QuickTime Animation";
            case "dvc", "dvcp", "dvpp", "dv5n", "dv5p" -> "DV";
            case "mp4a" -> "MPEG-4 Audio";
            case ".mp3" -> "MP3";
            case "ac-3" -> "AC-3";
            case "ec-3" -> "E-AC-3";
            case "ac-4" -> "AC-4";
            case "mlpa" -> "TrueHD";
            case "dtsc", "dtse", "dtsh", "dtsl", "dtsx", "dtsy" -> "DTS";
            case "fLaC" -> "FLAC";
            case "alac" -> "ALAC";
            case "mha1", "mha2", "mhm1", "mhm2" -> "MPEG-H 3D Audio";
            case "iamf" -> "IAMF";
            case "samr", "sawb", "sawp" -> "AMR";
            case "lpcm", "ipcm", "fpcm", "sowt", "twos", "raw", "in24", "in32", "fl32", "fl64", "NONE" -> "PCM";
            case "alaw", "ulaw" -> "G.711";
            case "ima4" -> "ADPCM";
            case "QDM2", "QDMC" -> "QDesign Music";
            case "tx3g", "text" -> "MPEG-4 Timed Text";
            case "wvtt" -> "WebVTT";
            case "stpp" -> "TTML";
            case "c608", "c708" -> "Closed Captions";
            case "mp4s" -> "VobSub";
            case "" -> "?";
            default -> name;
        };
    }

    /**
     * @param objectType The object type indication of a {@link ElementaryStream}. The values are registered at mp4ra.org.
     */
    @NotNull
    static String ofObjectType(int objectType) {
        return switch (objectType) {
            case 0x20 -> "MPEG-4";
            case 0x21, 0x22 -> "H.264";
            case 0x23 -> "H.265";
            case 0x40, 0x66, 0x67, 0x68 -> "AAC";
            case 0x60, 0x61, 0x62, 0x63, 0x64, 0x65 -> "MPEG-2";
            case 0x69, 0x6B -> "MP3";
            case 0x6A -> "MPEG-1";
            case 0x6C -> "Motion JPEG";
            case 0x6D -> "PNG";
            case 0x6E -> "JPEG 2000";
            case 0xA3 -> "VC-1";
            case 0xA4 -> "Dirac";
            case 0xA5 -> "AC-3";
            case 0xA6 -> "E-AC-3";
            case 0xA9, 0xAA, 0xAB, 0xAC, 0xB2, 0xB3 -> "DTS";
            case 0xAE -> "AC-4";
            default -> "MPEG-4 0x" + Integer.toHexString(objectType).toUpperCase();
        };
    }

}
