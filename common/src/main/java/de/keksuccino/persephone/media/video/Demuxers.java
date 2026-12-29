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
 * Opens video files and gives access to everything in them: all tracks with their languages, the files inside of them, like fonts, and the packets of the tracks, which are still encoded. For
 * playing a video, use {@link de.keksuccino.persephone.media.video.player.VideoPlayer}, and for its pictures {@link VideoReader}. Both do all of this on their own.<br><br>
 *
 * The content of a file decides about its container, names and file extensions don't matter.
 */
public final class Demuxers {

    private static final int SIGNATURE_SIZE = 8;

    private Demuxers() {
    }

    /**
     * Opens a video. {@link Demuxer} explains how to read it. Always close the demuxer, which also closes the source.<br><br>
     *
     * Normally, this only reads the start of the file. Many MP4 files have their index at the end, so that gets read too. If the source still downloads the video, this waits until these parts
     * are there. So never call it on the render thread.
     *
     * @param source A {@link de.keksuccino.persephone.media.video.container.FileByteSource} for files, an {@link de.keksuccino.persephone.media.video.container.ArrayByteSource} for videos in
     *               memory, or your own one. Gets closed together with the demuxer, and also if opening fails.
     * @throws VideoFormatException If this is no MP4, WebM or MKV file, if it has no video track, or if its video is encrypted, broken or uses a codec that isn't supported. HDR, 10-bit and too
     *                              large videos can still get opened, see {@link VideoDecoders#prepare(de.keksuccino.persephone.media.video.container.VideoTrackInfo) VideoDecoders.prepare} for
     *                              them. Audio that can't get played is no reason for an exception either, see {@link Demuxer#getAudioProblem()}.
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
