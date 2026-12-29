package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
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
import de.keksuccino.persephone.media.video.vp9.header.CodecPrivate;
import org.jetbrains.annotations.NotNull;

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
 */
public final class VideoDecoders {

    private VideoDecoders() {
    }

    /**
     * Checks if a video can get decoded, and returns what creates the decoders for it.
     *
     * @return Creates any number of decoders for the video. The first packet that each of them gets has to be a key frame, for example the first one of the video or the first one after a seek.
     * @throws VideoFormatException If the headers of the file tell that the video isn't supported. Not all files tell everything there, so {@link VideoDecoder#submit(byte[], int, int, long)} can
     *                              still throw the same problems later. The only exception is {@link Problem#HDR}: if only the video data tells it, the pictures get decoded without any
     *                              exception, but have wrong colors. Check {@code hdr()} of {@link de.keksuccino.persephone.media.video.decoder.DecodedPicture#colors} for that.
     */
    @NotNull
    public static Factory prepare(@NotNull VideoTrackInfo track) throws VideoFormatException {
        // HDR videos can get decoded, but their colors would look wrong
        if (track.colorInfo().isHdr()) throw new VideoFormatException(Problem.HDR);
        ColorInfo colors = getColors(track);
        return switch (track.codec()) {
            case AV1 -> prepareAv1(track, colors);
            case VP9 -> {
                CodecPrivate.check(track.codecPrivate());
                yield () -> new Vp9Decoder(colors);
            }
            case VP8 -> () -> new Vp8Decoder(colors);
        };
    }

    /**
     * Pictures can change their size in the middle of a video, but their colors have to stay the same. So if nobody tells how to turn them into RGB, the size of the whole video decides about it.
     */
    private static ColorInfo getColors(VideoTrackInfo track) {
        ColorInfo colors = track.colorInfo();
        boolean known = (colors.matrixCoefficients() != VideoColors.UNSPECIFIED) && (colors.matrixCoefficients() != VideoColors.IDENTITY);
        if (known || (track.height() <= 0)) return colors;
        return new ColorInfo(colors.primaries(), colors.transferCharacteristics(), YuvMatrix.guess(track.height()), colors.range(), colors.bitsPerChannel());
    }

    private static Factory prepareAv1(VideoTrackInfo track, ColorInfo colors) throws VideoFormatException {
        SequenceHeader sequence = SequenceHeaderParser.parseCodecPrivate(track.codecPrivate());
        if ((sequence != null) && sequence.getColors().hdr()) throw new VideoFormatException(Problem.HDR);
        return () -> new Av1Decoder(sequence, colors);
    }

    /**
     * Lets Java compile the decoders in the background, so the first video doesn't start with a slow decoder. This returns immediately, but the work needs a few seconds of CPU time for every
     * codec. So only call it when a video will most likely get played soon, for example while the game still loads.<br><br>
     *
     * The warm-up stops as soon as a real video gets decoded, and doesn't start while there is one. The next call for the codec starts it again then. For codecs that are ready already, nothing
     * happens.
     *
     * @param codecs The most important one first. None for all of them.
     */
    public static void warmUp(@NotNull VideoCodec @NotNull ... codecs) {
        DecoderWarmUp.start(codecs);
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
