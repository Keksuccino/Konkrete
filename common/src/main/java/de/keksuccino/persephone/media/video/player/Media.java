package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import org.jetbrains.annotations.NotNull;
import java.io.Closeable;
import java.io.IOException;
import java.util.List;

/**
 * An opened video file and the decoders for it. Only used by one thread.
 */
interface Media extends Closeable {

    @NotNull
    MediaInfo getInfo();

    @NotNull
    PacketReader openVideoReader() throws IOException;

    /**
     * @param track An audio track that can get played.
     * @throws de.keksuccino.persephone.media.video.VideoFormatException If it turns out now that the track can't get played.
     */
    @NotNull
    PacketReader openAudioReader(@NotNull TrackInfo track) throws IOException;

    @NotNull
    VideoDecoder createPictureDecoder();

    /**
     * @param track An audio track that can get played.
     * @throws de.keksuccino.persephone.media.video.VideoFormatException If the headers of the codec are broken or say something that isn't supported.
     */
    @NotNull
    AudioDecoder createAudioDecoder(@NotNull TrackInfo track) throws IOException;

    /**
     * Returns how much earlier than a position the audio decoder has to start, so everything from there on sounds right. In microseconds.
     *
     * @param track An audio track that can get played.
     */
    long getAudioPreRoll(@NotNull TrackInfo track);

    /**
     * Returns the chapters as far as they are downloaded, see {@link de.keksuccino.persephone.media.video.container.Demuxer#getChapters()}. The first call can wait for the end of the
     * file header, but never for more than that.
     */
    @NotNull
    List<Chapter> readChapters() throws IOException;

    /**
     * If the last {@link #readChapters()} didn't find everything yet.
     */
    boolean hasMissingChapters();

    /**
     * Frees everything that doesn't belong to one of the readers.
     */
    @Override
    void close();

}
