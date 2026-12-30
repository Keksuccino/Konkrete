package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.subtitle.SubtitleOptions;
import de.keksuccino.persephone.media.subtitle.SubtitleRenderer;
import de.keksuccino.persephone.media.subtitle.SubtitleRenderers;
import de.keksuccino.persephone.media.subtitle.font.FontSource;
import de.keksuccino.persephone.media.video.container.Attachment;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.Demuxer;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.SubtitleTrackInfo;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.util.CloseableUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.EOFException;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A subtitle track of a video file. It has its own demuxer that only reads this track.
 */
final class ContainerSubtitleReader implements SubtitleReader {

    private final Demuxer demuxer;
    private final SubtitleRenderer renderer;

    /**
     * @param demuxer Gets closed together with this, also if this fails.
     * @param bytes The source of the demuxer.
     */
    ContainerSubtitleReader(@NotNull Demuxer demuxer, @NotNull ByteSource bytes, @NotNull TrackInfo track, @NotNull SubtitleOptions options) throws IOException {
        this.demuxer = demuxer;
        try {
            SubtitleTrackInfo info = findTrack(demuxer, track);
            demuxer.selectTracks(track);
            this.renderer = SubtitleRenderers.create(info, info.format().isText() ? findFonts(demuxer, bytes) : List.of(), options);
        } catch (Throwable ex) {
            CloseableUtils.closeAfterProblem(demuxer, ex);
            throw ex;
        }
    }

    @NotNull
    private static SubtitleTrackInfo findTrack(@NotNull Demuxer demuxer, @NotNull TrackInfo track) {
        for (SubtitleTrackInfo info : demuxer.getSubtitleTracks()) {
            if (info.track().equals(track)) return info;
        }
        throw new IllegalArgumentException("The video has no subtitle track like this");
    }

    /**
     * Files often tell a wrong type for their fonts, so everything counts that isn't clearly something else. Whoever reads the fonts ignores what isn't one.<br>
     * Fonts that aren't downloaded yet are missing, because the demuxer doesn't list them then. They are nearly always in front of the video, so that only happens with unusual files.
     */
    @NotNull
    private static List<FontSource> findFonts(@NotNull Demuxer demuxer, @NotNull ByteSource bytes) throws IOException {
        List<FontSource> fonts = new ArrayList<>();
        for (Attachment attachment : demuxer.getAttachments()) {
            String type = attachment.mimeType().toLowerCase(Locale.ROOT);
            if (type.startsWith("image/") || type.startsWith("text/") || type.startsWith("audio/") || type.startsWith("video/")) continue;
            fonts.add(new AttachedFont(bytes, attachment));
        }
        return fonts;
    }

    @Override
    @NotNull
    public SubtitleRenderer getRenderer() {
        return this.renderer;
    }

    @Override
    @Nullable
    public Packet read() throws IOException {
        return this.demuxer.readPacket();
    }

    @Override
    public void seek(long time) throws IOException {
        this.demuxer.seek(time);
    }

    @Override
    public void close() {
        this.renderer.close();
        try {
            this.demuxer.close();
        } catch (IOException ignored) {
            // It only got read, so nothing can get lost
        }
    }

    /**
     * Reads only the needed parts of a font directly out of the video file. Many videos come with hundreds of megabytes of fonts that nobody needs completely.
     */
    private record AttachedFont(@NotNull ByteSource bytes, @NotNull Attachment attachment) implements FontSource {

        @Override
        @NotNull
        public String getName() {
            return this.attachment.name();
        }

        @Override
        public long getSize() {
            return this.attachment.size();
        }

        @Override
        public byte @NotNull [] read(long position, int length) throws IOException {
            if ((position < 0L) || (length < 0) || ((position + length) > this.attachment.size())) throw new EOFException("The font is too short");
            byte[] result = new byte[length];
            int read = 0;
            while (read < length) {
                int count = this.bytes.read(this.attachment.position() + position + read, result, read, length - read);
                if (count <= 0) throw new EOFException("The font is cut off");
                read += count;
            }
            return result;
        }

    }

}
