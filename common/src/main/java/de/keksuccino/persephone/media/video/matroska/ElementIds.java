package de.keksuccino.persephone.media.video.matroska;

/**
 * IDs of the EBML elements that matter for playing a video (RFC 8794 and RFC 9559). Like in the specifications, they include the length marker of the ID.
 */
final class ElementIds {

    // Everywhere
    static final int VOID = 0xEC;
    static final int CRC_32 = 0xBF;

    // EBML header
    static final int EBML = 0x1A45DFA3;
    static final int DOC_TYPE = 0x4282;

    // Children of the segment
    static final int SEGMENT = 0x18538067;
    static final int SEEK_HEAD = 0x114D9B74;
    static final int INFO = 0x1549A966;
    static final int TRACKS = 0x1654AE6B;
    static final int CLUSTER = 0x1F43B675;
    static final int CUES = 0x1C53BB6B;
    static final int CHAPTERS = 0x1043A770;
    static final int TAGS = 0x1254C367;
    static final int ATTACHMENTS = 0x1941A469;

    // SeekHead
    static final int SEEK = 0x4DBB;
    static final int SEEK_ID = 0x53AB;
    static final int SEEK_POSITION = 0x53AC;

    // Info
    static final int TIMESTAMP_SCALE = 0x2AD7B1;
    static final int DURATION = 0x4489;

    // Tracks
    static final int TRACK_ENTRY = 0xAE;
    static final int TRACK_NUMBER = 0xD7;
    static final int TRACK_TYPE = 0x83;
    static final int FLAG_ENABLED = 0xB9;
    static final int FLAG_DEFAULT = 0x88;
    static final int FLAG_FORCED = 0x55AA;
    static final int FLAG_HEARING_IMPAIRED = 0x55AB;
    static final int FLAG_VISUAL_IMPAIRED = 0x55AC;
    static final int FLAG_ORIGINAL = 0x55AE;
    static final int FLAG_COMMENTARY = 0x55AF;
    static final int NAME = 0x536E;
    static final int LANGUAGE = 0x22B59C;
    static final int LANGUAGE_BCP_47 = 0x22B59D;
    static final int DEFAULT_DURATION = 0x23E383;
    static final int CODEC_ID = 0x86;
    static final int CODEC_PRIVATE = 0x63A2;
    static final int CODEC_DELAY = 0x56AA;
    static final int SEEK_PRE_ROLL = 0x56BB;
    static final int VIDEO = 0xE0;
    static final int PIXEL_WIDTH = 0xB0;
    static final int PIXEL_HEIGHT = 0xBA;
    static final int PIXEL_CROP_BOTTOM = 0x54AA;
    static final int PIXEL_CROP_TOP = 0x54BB;
    static final int PIXEL_CROP_LEFT = 0x54CC;
    static final int PIXEL_CROP_RIGHT = 0x54DD;
    static final int DISPLAY_WIDTH = 0x54B0;
    static final int DISPLAY_HEIGHT = 0x54BA;
    static final int DISPLAY_UNIT = 0x54B2;
    static final int COLOUR = 0x55B0;
    static final int MATRIX_COEFFICIENTS = 0x55B1;
    static final int BITS_PER_CHANNEL = 0x55B2;
    static final int CHROMA_SITING_HORZ = 0x55B7;
    static final int CHROMA_SITING_VERT = 0x55B8;
    static final int RANGE = 0x55B9;
    static final int TRANSFER_CHARACTERISTICS = 0x55BA;
    static final int PRIMARIES = 0x55BB;
    static final int MAX_CLL = 0x55BC;
    static final int MASTERING_METADATA = 0x55D0;
    static final int LUMINANCE_MAX = 0x55D9;
    static final int AUDIO = 0xE1;
    static final int SAMPLING_FREQUENCY = 0xB5;
    static final int CHANNELS = 0x9F;
    static final int BIT_DEPTH = 0x6264;
    static final int CONTENT_ENCODINGS = 0x6D80;
    static final int CONTENT_ENCODING = 0x6240;
    static final int CONTENT_ENCODING_SCOPE = 0x5032;
    static final int CONTENT_ENCODING_TYPE = 0x5033;
    static final int CONTENT_COMPRESSION = 0x5034;
    static final int CONTENT_COMPRESSION_ALGORITHM = 0x4254;
    static final int CONTENT_COMPRESSION_SETTINGS = 0x4255;

    // Cues
    static final int CUE_POINT = 0xBB;
    static final int CUE_TIME = 0xB3;
    static final int CUE_TRACK_POSITIONS = 0xB7;
    static final int CUE_TRACK = 0xF7;
    static final int CUE_CLUSTER_POSITION = 0xF1;
    static final int CUE_RELATIVE_POSITION = 0xF0;
    static final int CUE_DURATION = 0xB2;

    // Chapters
    static final int EDITION_ENTRY = 0x45B9;
    static final int EDITION_FLAG_HIDDEN = 0x45BD;
    static final int EDITION_FLAG_DEFAULT = 0x45DB;
    static final int EDITION_FLAG_ORDERED = 0x45DD;
    static final int CHAPTER_ATOM = 0xB6;
    static final int CHAPTER_TIME_START = 0x91;
    static final int CHAPTER_TIME_END = 0x92;
    static final int CHAPTER_FLAG_HIDDEN = 0x98;
    static final int CHAPTER_FLAG_ENABLED = 0x4598;
    static final int CHAPTER_SEGMENT_UUID = 0x6E67;
    static final int CHAPTER_SKIP_TYPE = 0x4588;
    static final int CHAPTER_DISPLAY = 0x80;
    static final int CHAPTER_STRING = 0x85;
    static final int CHAPTER_LANGUAGE = 0x437C;
    static final int CHAPTER_LANGUAGE_BCP_47 = 0x437D;
    static final int CHAPTER_COUNTRY = 0x437E;

    // Attachments
    static final int ATTACHED_FILE = 0x61A7;
    static final int FILE_NAME = 0x466E;
    static final int FILE_MEDIA_TYPE = 0x4660;
    static final int FILE_DATA = 0x465C;

    // Clusters
    static final int TIMESTAMP = 0xE7;
    static final int SILENT_TRACKS = 0x5854;
    static final int POSITION = 0xA7;
    static final int PREVIOUS_SIZE = 0xAB;
    static final int SIMPLE_BLOCK = 0xA3;
    static final int ENCRYPTED_BLOCK = 0xAF;
    static final int BLOCK_GROUP = 0xA0;
    static final int BLOCK = 0xA1;
    static final int BLOCK_DURATION = 0x9B;
    static final int REFERENCE_BLOCK = 0xFB;
    static final int DISCARD_PADDING = 0x75A2;
    static final int BLOCK_ADDITIONS = 0x75A1;
    static final int BLOCK_MORE = 0xA6;
    static final int BLOCK_ADDITIONAL = 0xA5;
    static final int BLOCK_ADD_ID = 0xEE;

    private ElementIds() {
    }

    static boolean isClusterChild(int id) {
        return switch (id) {
            case TIMESTAMP, SIMPLE_BLOCK, BLOCK_GROUP, POSITION, PREVIOUS_SIZE, SILENT_TRACKS, ENCRYPTED_BLOCK, VOID, CRC_32 -> true;
            default -> false;
        };
    }

    /**
     * If the ID belongs to the elements that can be in clusters or next to them.
     */
    static boolean isKnown(int id) {
        return isClusterChild(id) || switch (id) {
            case CLUSTER, CUES, SEEK_HEAD, INFO, TRACKS, TAGS, CHAPTERS, ATTACHMENTS, SEGMENT, EBML -> true;
            default -> false;
        };
    }

}
