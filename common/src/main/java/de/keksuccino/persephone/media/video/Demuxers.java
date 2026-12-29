package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.Demuxer;
import de.keksuccino.persephone.media.video.container.SourceReader;
import de.keksuccino.persephone.media.video.matroska.MatroskaDemuxer;
import de.keksuccino.persephone.media.video.mp4.Mp4Demuxer;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * Opens video files. The content of a file decides about its container, names and file extensions don't matter.
 */
public final class Demuxers {

    private static final int SIGNATURE_SIZE = 8;

    private Demuxers() {
    }

    /**
     * Opens a video. Normally only reads the start of the file.
     *
     * @param source Gets closed together with the demuxer, and also if opening fails.
     * @throws VideoFormatException If the video can't get played. Audio that can't get played is no reason for that, see {@link Demuxer#getAudioProblem()}.
     */
    @NotNull
    public static Demuxer open(@NotNull ByteSource source) throws IOException {
        try {
            byte[] start = new byte[SIGNATURE_SIZE];
            boolean complete = new SourceReader(source).read(0L, start, 0, SIGNATURE_SIZE) == SIGNATURE_SIZE;
            if (complete && MatroskaDemuxer.isSupported(start)) return new MatroskaDemuxer(source);
            if (complete && Mp4Demuxer.isSupported(start)) return new Mp4Demuxer(source);
            throw new VideoFormatException(Problem.CONTAINER);
        } catch (Throwable ex) {
            // The demuxers did that already if they failed, but closing twice doesn't hurt
            try {
                source.close();
            } catch (IOException closeEx) {
                ex.addSuppressed(closeEx);
            }
            throw ex;
        }
    }

}
