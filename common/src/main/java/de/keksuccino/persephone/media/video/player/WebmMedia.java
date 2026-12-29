package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.VideoDecoders;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.webm.ByteSource;
import de.keksuccino.persephone.media.video.webm.WebmAudioTrack;
import de.keksuccino.persephone.media.video.webm.WebmDemuxer;
import de.keksuccino.persephone.media.video.webm.WebmPacket.TrackType;
import de.keksuccino.persephone.media.video.webm.WebmVideoTrack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * A WebM video with Vorbis audio. Every reader has its own demuxer.
 */
final class WebmMedia implements Media {

    private final Opener opener;
    private final MediaInfo info;
    private final VideoDecoders.Factory pictureDecoders;
    private final byte @Nullable [] audioSetup;
    /** The demuxer that read the headers. The first reader takes it over. */
    @Nullable
    private WebmDemuxer firstDemuxer;

    WebmMedia(@NotNull Opener opener) throws IOException {
        this.opener = opener;
        this.firstDemuxer = new WebmDemuxer(opener.open());
        try {
            WebmVideoTrack video = this.firstDemuxer.getVideoTrack();
            this.pictureDecoders = VideoDecoders.prepare(video);
            WebmAudioTrack audio = this.firstDemuxer.getAudioTrack();
            VideoFormatException audioProblem = this.firstDemuxer.getAudioProblem();
            VorbisAudioDecoder audioDecoder = null;
            if (audio != null) {
                try {
                    audioDecoder = new VorbisAudioDecoder(audio.codecPrivate());
                } catch (VideoFormatException ex) {
                    audioProblem = ex;
                }
            }
            this.audioSetup = (audioDecoder != null) ? audio.codecPrivate() : null;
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
        WebmDemuxer demuxer = this.firstDemuxer;
        this.firstDemuxer = null;
        return new WebmPacketReader((demuxer != null) ? demuxer : new WebmDemuxer(this.opener.open()), TrackType.VIDEO);
    }

    @Override
    @NotNull
    public PacketReader openAudioReader() throws IOException {
        return new WebmPacketReader(new WebmDemuxer(this.opener.open()), TrackType.AUDIO);
    }

    @Override
    @NotNull
    public VideoDecoder createPictureDecoder() {
        return this.pictureDecoders.create();
    }

    @Override
    @NotNull
    public AudioDecoder createAudioDecoder() throws IOException {
        if (this.audioSetup == null) throw new IllegalStateException("The video has no audio");
        return new VorbisAudioDecoder(this.audioSetup);
    }

    /**
     * Only closes what no reader took over. Readers get closed on their own.
     */
    @Override
    public void close() {
        WebmDemuxer demuxer = this.firstDemuxer;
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
