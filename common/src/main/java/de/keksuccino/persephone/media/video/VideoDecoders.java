package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.av1.Av1Decoder;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeader;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeaderParser;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.decoder.YuvMatrix;
import de.keksuccino.persephone.media.video.vp8.Vp8Decoder;
import de.keksuccino.persephone.media.video.vp9.Vp9Decoder;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;
import java.util.List;

/**
 * Creates the decoder that turns the packets of a video into pictures. Only for code that has to control the decoding on its own. {@link VideoReader} is much easier for single pictures, and
 * {@link de.keksuccino.persephone.media.video.player.VideoPlayer} for playing videos.
 * <pre>{@code
 * try (Demuxer demuxer = Demuxers.open(source); VideoDecoder decoder = VideoDecoders.prepare(demuxer.getVideoTrack()).create()) {
 *     demuxer.selectTracks(demuxer.getVideoTrack().track());
 *     for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) {
 *         decoder.submit(packet.data(), packet.offset(), packet.size(), packet.timestampNanos());
 *         // Use and release all pictures that decoder.poll() returns
 *     }
 *     // Use and release the last pictures, which decoder.await(timeout) returns
 * }
 * }</pre>
 * <b>Never use a decoder on a thread with a low priority.</b> All decoders share a lock. Windows can stop such a thread for seconds while the computer is busy, and if it has the lock at that moment, all other videos stand
 * still too.
 */
public final class VideoDecoders {

    private static final int NORMAL_BIT_DEPTH = 8;
    private static final int MIN_HDR_BIT_DEPTH = 10;

    private VideoDecoders() {
    }

    /**
     * Checks if a video can get decoded, and returns what creates the decoders for it.
     *
     * @return Creates any number of decoders for the video. The first packet that each of them gets has to be a key frame, for example the first one of the video or the first one after a seek.
     * @throws VideoFormatException If the headers of the file tell that the video isn't supported. Not all files tell everything there, so {@link VideoDecoder#submit(byte[], int, int, long)} can
     *                              still throw the same problems later.
     */
    @NotNull
    public static Factory prepare(@NotNull VideoTrackInfo track) throws VideoFormatException {
        ColorInfo colors = getColors(track);
        return switch (track.codec()) {
            case AV1 -> prepareAv1(track, colors);
            case VP9 -> () -> new Vp9Decoder(colors);
            case VP8 -> () -> new Vp8Decoder(colors);
        };
    }

    /**
     * Pictures can change their size in the middle of a video, but their colors have to stay the same. So if nobody tells how to turn them into RGB, the size of the whole video decides about it. This only fills in
     * something for normal videos, see {@link VideoColors#withMissingFrom}.
     */
    private static ColorInfo getColors(VideoTrackInfo track) {
        ColorInfo colors = track.colorInfo();
        boolean known = (colors.matrixCoefficients() != VideoColors.UNSPECIFIED) && (colors.matrixCoefficients() != VideoColors.IDENTITY);
        if (known || (track.width() <= 0) || (track.height() <= 0)) return colors;
        return colors.withMatrix(YuvMatrix.guess(track.width(), track.height()));
    }

    private static Factory prepareAv1(VideoTrackInfo track, ColorInfo colors) throws VideoFormatException {
        SequenceHeader sequence = SequenceHeaderParser.parseCodecPrivate(track.codecPrivate());
        return () -> new Av1Decoder(sequence, colors);
    }

    /**
     * Makes the first video with 8 bits per color start faster and smoother. Java first runs new code very slowly, and this lets it compile the decoders before somebody needs them.<br>
     * <b>When to call it:</b> while the game starts, if videos are a fixed part of the mod, like the background of a menu. For videos with 10 bits, use {@link #warmUp(VideoCodec, int)}, because they need other code. It's
     * useless right before a video starts, because then both need the CPU at the same time.<br><br>
     *
     * This returns immediately. The work needs several seconds of CPU time and about 5 MB of memory for every codec, so don't call it if there may never be a video. It makes long
     * pauses, so it can take half a minute while the game loads, but it only makes loading about 1.5 seconds longer for every codec. Videos already start a lot faster after a third of that time.<br>
     * Real videos are more important: the warm-up waits while they get opened, and ends when one plays. Then the next call for the codec starts it again. For codecs that are ready already, nothing happens.
     *
     * @param codecs The most important one first. None for all of them.
     */
    public static void warmUp(@NotNull VideoCodec @NotNull ... codecs) {
        VideoCodec[] chosen = (codecs.length > 0) ? codecs : VideoCodec.values();
        DecoderWarmUp.INSTANCE.start(Arrays.stream(chosen).map(codec -> WarmUpVideo.of(codec, NORMAL_BIT_DEPTH)).toList());
    }

    /**
     * Like {@link #warmUp(VideoCodec...)}, but for videos with a certain number of bits per color. All HDR videos have at least 10, and many normal AV1 videos too.
     *
     * @param bitDepth 8, 10 or 12. VP8 only has 8.
     */
    public static void warmUp(@NotNull VideoCodec codec, int bitDepth) {
        DecoderWarmUp.INSTANCE.start(List.of(WarmUpVideo.of(codec, bitDepth)));
    }

    /**
     * Like {@link #warmUp(VideoCodec, int)}, but for a video that is open already. That only helps if it waits for some seconds until it gets started. {@link de.keksuccino.persephone.media.video.player.VideoPlayer} calls
     * this for all its videos.
     */
    public static void warmUp(@NotNull VideoTrackInfo track) {
        warmUp(track.codec(), getBitDepth(track));
    }

    /**
     * Some files with VP9 don't tell their bit depth. If the guess is wrong, the warm-up is useless, but nothing else happens.
     */
    private static int getBitDepth(VideoTrackInfo track) {
        if (track.codec() == VideoCodec.AV1) {
            try {
                SequenceHeader sequence = SequenceHeaderParser.parseCodecPrivate(track.codecPrivate());
                if (sequence != null) return sequence.bitDepth;
            } catch (VideoFormatException ignored) {
                // The decoder reports the same problem, and that one matters
            }
        }
        int bits = track.colorInfo().bitsPerChannel();
        if (bits > 0) return bits;
        return track.colorInfo().isHdr() ? MIN_HDR_BIT_DEPTH : NORMAL_BIT_DEPTH;
    }

    /**
     * Creates the decoders for one video, see {@link #prepare(VideoTrackInfo)}. They don't know anything about each other, so a new one can replace one that got closed, or several can decode
     * different parts of the video at the same time.
     */
    @FunctionalInterface
    public interface Factory {

        /**
         * Creates a new decoder. Always close it, because the threads of the decoders only end when all decoders are closed.
         */
        @NotNull
        VideoDecoder create();

    }

}
