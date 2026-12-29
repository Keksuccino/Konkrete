package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.AudioDecoders;
import de.keksuccino.persephone.media.video.Demuxers;
import de.keksuccino.persephone.media.video.VideoDecoders;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.container.AudioTrackInfo;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.Demuxer;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * A video file. Every reader has its own demuxer.
 */
final class ContainerMedia implements Media {

    private final Opener opener;
    private final MediaInfo info;
    private final VideoDecoders.Factory pictureDecoders;
    /** NULL if there is no audio that can get played. */
    @Nullable
    private final AudioTrackInfo audioTrack;
    /** The demuxer that read the headers. The first reader takes it over. */
    @Nullable
    private Demuxer firstDemuxer;

    ContainerMedia(@NotNull Opener opener) throws IOException {
        this.opener = opener;
        this.firstDemuxer = Demuxers.open(opener.open());
        try {
            VideoTrackInfo video = this.firstDemuxer.getVideoTrack();
            this.pictureDecoders = VideoDecoders.prepare(video);
            AudioTrackInfo audio = this.firstDemuxer.getAudioTrack();
            VideoFormatException audioProblem = this.firstDemuxer.getAudioProblem();
            AudioDecoder audioDecoder = null;
            if (audio != null) {
                try {
                    audioDecoder = AudioDecoders.create(audio);
                } catch (VideoFormatException ex) {
                    audioProblem = ex;
                }
            }
            this.audioTrack = (audioDecoder != null) ? audio : null;
            int width = (video.displayWidth() > 0) ? video.displayWidth() : video.width();
            int height = (video.displayHeight() > 0) ? video.displayHeight() : video.height();
            long duration = Math.max(0L, this.firstDemuxer.getDurationNanos()) / 1000L;
            int sampleRate = (audioDecoder != null) ? audioDecoder.getSampleRate() : 0;
            int channels = (audioDecoder != null) ? audioDecoder.getChannels() : 0;
            this.info = new MediaInfo(width, height, video.framesPerSecond(), duration, sampleRate, channels, audioProblem);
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
    public PacketReader openAudioReader() throws IOException {
        if (this.audioTrack == null) throw new IllegalStateException("The video has no audio");
        return new DemuxerPacketReader(Demuxers.open(this.opener.open()), this.audioTrack.track());
    }

    @Override
    @NotNull
    public VideoDecoder createPictureDecoder() {
        return this.pictureDecoders.create();
    }

    @Override
    @NotNull
    public AudioDecoder createAudioDecoder() throws IOException {
        if (this.audioTrack == null) throw new IllegalStateException("The video has no audio");
        return AudioDecoders.create(this.audioTrack);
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
