package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.AudioDecoders;
import de.keksuccino.persephone.media.video.Demuxers;
import de.keksuccino.persephone.media.video.VideoDecoders;
import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.Demuxer;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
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
    private final VideoDecoders.Factory pictureDecoders;
    private final List<AudioTrackInfo> audioTracks;
    /** The demuxer that read the headers. The first reader takes it over. */
    @Nullable
    private Demuxer firstDemuxer;

    ContainerMedia(@NotNull Opener opener) throws IOException {
        this.opener = opener;
        this.firstDemuxer = Demuxers.open(opener.open());
        try {
            VideoTrackInfo video = this.firstDemuxer.getVideoTrack();
            this.pictureDecoders = VideoDecoders.prepare(video);
            this.audioTracks = this.firstDemuxer.getAudioTracks();
            int width = (video.displayWidth() > 0) ? video.displayWidth() : video.width();
            int height = (video.displayHeight() > 0) ? video.displayHeight() : video.height();
            long duration = Math.max(0L, this.firstDemuxer.getDurationNanos()) / 1000L;
            AudioTrackInfo audio = this.firstDemuxer.getAudioTrack();
            this.info = new MediaInfo(width, height, video.framesPerSecond(), duration, this.firstDemuxer.getStartOffsetNanos() / 1000L, this.firstDemuxer.getTracks(), (audio != null) ? audio.track() : null, this.firstDemuxer.getAudioProblem());
        } catch (Throwable ex) {
            this.close();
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
        return new DemuxerPacketReader(Demuxers.open(this.opener.open()), track);
    }

    @Override
    @NotNull
    public VideoDecoder createPictureDecoder() {
        return this.pictureDecoders.create();
    }

    @Override
    @NotNull
    public AudioDecoder createAudioDecoder(@NotNull TrackInfo track) throws IOException {
        for (AudioTrackInfo audioTrack : this.audioTracks) {
            if (audioTrack.track().equals(track)) return AudioDecoders.create(audioTrack);
        }
        throw new IllegalArgumentException("The video has no audio track like this");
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
