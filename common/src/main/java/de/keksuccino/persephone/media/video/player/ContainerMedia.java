package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.AudioDecoders;
import de.keksuccino.persephone.media.video.Demuxers;
import de.keksuccino.persephone.media.video.VideoDecoders;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.container.AudioFormat;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.Demuxer;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.util.CloseableUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.List;

/**
 * A video file. Every reader has its own demuxer.
 */
final class ContainerMedia implements Media {

    private final Opener opener;
    private final MediaInfo info;
    private final VideoTrackInfo videoTrack;
    private final VideoDecoders.Factory pictureDecoders;
    private final List<AudioTrackInfo> audioTracks;
    /** The demuxer that read the headers. The first reader takes it over. */
    @Nullable
    private Demuxer firstDemuxer;
    /** The same one. Asking it for the chapters doesn't disturb the reader that has it, because everything happens in the same thread. */
    private final Demuxer chapterDemuxer;

    ContainerMedia(@NotNull Opener opener) throws IOException {
        this.opener = opener;
        this.firstDemuxer = Demuxers.open(opener.open());
        this.chapterDemuxer = this.firstDemuxer;
        try {
            VideoTrackInfo video = this.firstDemuxer.getVideoTrack();
            this.videoTrack = video;
            this.pictureDecoders = VideoDecoders.prepare(video);
            this.audioTracks = this.firstDemuxer.getAudioTracks();
            int width = (video.displayWidth() > 0) ? video.displayWidth() : video.width();
            int height = (video.displayHeight() > 0) ? video.displayHeight() : video.height();
            long duration = Math.max(0L, this.firstDemuxer.getDurationNanos()) / 1000L;
            AudioTrackInfo audio = this.firstDemuxer.getAudioTrack();
            this.info = new MediaInfo(width, height, video.framesPerSecond(), duration, this.firstDemuxer.getStartOffsetNanos() / 1000L, this.firstDemuxer.getTracks(), video, this.audioTracks, this.firstDemuxer.getSubtitleTracks(), (audio != null) ? audio.track() : null, this.firstDemuxer.getAudioProblem());
        } catch (Throwable ex) {
            CloseableUtils.closeAfterProblem(this, ex);
            throw ex;
        }
    }

    @Override
    @NotNull
    public MediaInfo getInfo() {
        return this.info;
    }

    @Override
    @NotNull
    public PacketReader openVideoReader() throws IOException {
        Demuxer demuxer = this.firstDemuxer;
        this.firstDemuxer = null;
        if (demuxer == null) demuxer = Demuxers.open(this.opener.open());
        return new DemuxerPacketReader(demuxer, demuxer.getVideoTrack().track());
    }

    @Override
    @NotNull
    public PacketReader openAudioReader(@NotNull TrackInfo track) throws IOException {
        Demuxer demuxer = Demuxers.open(this.opener.open());
        try {
            checkTrack(demuxer, track);
            return new DemuxerPacketReader(demuxer, track);
        } catch (Throwable ex) {
            CloseableUtils.closeAfterProblem(demuxer, ex);
            throw ex;
        }
    }

    /**
     * Some audio tracks only tell in their first packet that they have a codec that isn't supported, see {@link AudioFormat}. In a web video, the first demuxer often gets opened before that packet is there,
     * and the next one after that. So they don't always agree about what can get played.
     *
     * @throws VideoFormatException If the track can't get played.
     */
    private static void checkTrack(@NotNull Demuxer demuxer, @NotNull TrackInfo track) throws VideoFormatException {
        if (demuxer.getTracks().contains(track)) return;
        for (TrackInfo info : demuxer.getTracks()) {
            if ((info.number() == track.number()) && (info.type() == track.type()) && (info.problem() != null)) throw info.problem();
        }
        throw new VideoFormatException(Problem.BROKEN_DATA, "track doesn't exist anymore");
    }

    @Override
    @NotNull
    public VideoDecoder createPictureDecoder() {
        VideoDecoder decoder = this.pictureDecoders.create();
        // Many videos get opened long before somebody starts them, and that's the time for it. It never disturbs a video that starts right away.
        VideoDecoders.warmUp(this.videoTrack);
        return decoder;
    }

    @Override
    @NotNull
    public AudioDecoder createAudioDecoder(@NotNull TrackInfo track) throws IOException {
        return AudioDecoders.create(this.findAudioTrack(track));
    }

    @Override
    public long getAudioPreRoll(@NotNull TrackInfo track) {
        return this.findAudioTrack(track).seekPreRollNanos() / 1000L;
    }

    @NotNull
    private AudioTrackInfo findAudioTrack(@NotNull TrackInfo track) {
        for (AudioTrackInfo audioTrack : this.audioTracks) {
            if (audioTrack.track().equals(track)) return audioTrack;
        }
        throw new IllegalArgumentException("The video has no audio track like this");
    }

    @Override
    @NotNull
    public List<Chapter> readChapters() throws IOException {
        return this.chapterDemuxer.getChapters();
    }

    @Override
    public boolean hasMissingChapters() {
        return this.chapterDemuxer.hasMissingChapters();
    }

    /**
     * Only closes what no reader took over. Readers get closed on their own.
     */
    @Override
    public void close() {
        Demuxer demuxer = this.firstDemuxer;
        this.firstDemuxer = null;
        if (demuxer == null) return;
        try {
            demuxer.close();
        } catch (IOException ignored) {
            // It only got read, so nothing can get lost
        }
    }

    /**
     * Opens the bytes of the video once more, independent of the ones that got opened before.
     */
    @FunctionalInterface
    interface Opener {

        @NotNull
        ByteSource open() throws IOException;

    }

}
