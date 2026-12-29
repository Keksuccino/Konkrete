package de.keksuccino.persephone.media.video.vp9.header;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import org.jetbrains.annotations.NotNull;

/**
 * The codec private data of VP9 tracks: a list of features, each with an id (1 byte), a length (1 byte) and a value. Many files don't have it, and it only repeats what the key
 * frames say. So everything that looks strange gets ignored.
 */
public final class CodecPrivate {

    private static final int BIT_DEPTH = 3;
    private static final int CHROMA_SUBSAMPLING = 4;
    // Values of the chroma subsampling. The ones below are both 4:2:0.
    private static final int CHROMA_422 = 2;
    private static final int CHROMA_444 = 3;
    private static final int CHROMA_440 = 4;

    private CodecPrivate() {
    }

    /**
     * Finds unsupported videos before anything gets decoded. Only knows what the data says, so the decoder can still find the same problems at the first key frame.
     *
     * @param codecPrivate Empty if the file doesn't have it, that's fine.
     * @throws VideoFormatException If the decoder doesn't support the bit depth or the chroma format of the video.
     */
    public static void check(byte @NotNull [] codecPrivate) throws VideoFormatException {
        for (int i = 0; (i + 2) < codecPrivate.length; ) {
            int id = codecPrivate[i];
            int length = codecPrivate[i + 1] & 0xFF;
            int value = codecPrivate[i + 2];
            // All known features have a single byte
            if (length != 1) return;
            if ((id == BIT_DEPTH) && ((value == 10) || (value == 12))) throw new VideoFormatException(Problem.BIT_DEPTH, value);
            if (id == CHROMA_SUBSAMPLING) checkChroma(value);
            i += 2 + length;
        }
    }

    private static void checkChroma(int value) throws VideoFormatException {
        switch (value) {
            case CHROMA_422 -> throw new VideoFormatException(Problem.CHROMA_FORMAT, "4:2:2");
            case CHROMA_444 -> throw new VideoFormatException(Problem.CHROMA_FORMAT, "4:4:4");
            case CHROMA_440 -> throw new VideoFormatException(Problem.CHROMA_FORMAT, "4:4:0");
            default -> {
            }
        }
    }

}
