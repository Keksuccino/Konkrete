package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.av1.Av1Decoder;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeader;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeaderParser;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.decoder.YuvMatrix;
import de.keksuccino.persephone.media.video.vp8.Vp8Decoder;
import de.keksuccino.persephone.media.video.vp9.Vp9Decoder;
import de.keksuccino.persephone.media.video.vp9.header.CodecPrivate;
import de.keksuccino.persephone.media.video.webm.CodecNames;
import de.keksuccino.persephone.media.video.webm.WebmColorInfo;
import de.keksuccino.persephone.media.video.webm.WebmVideoTrack;
import org.jetbrains.annotations.NotNull;

/**
 * Creates the decoder that fits to a video.
 */
public final class VideoDecoders {

    private VideoDecoders() {
    }

    /**
     * Checks the headers of a video.
     *
     * @return Creates decoders for the video. Every one of them starts at the beginning, or at any other key frame.
     * @throws VideoFormatException If the video isn't supported, as far as the headers of the file tell it. Not all files do, so the decoder can still find something.
     */
    @NotNull
    public static Factory prepare(@NotNull WebmVideoTrack track) throws VideoFormatException {
        VideoCodec codec = VideoCodec.ofId(track.codecId());
        if (codec == null) throw new VideoFormatException(Problem.VIDEO_CODEC, CodecNames.get(track.codecId()));
        // HDR videos can get decoded, but their colors would look wrong
        if (track.colorInfo().isHdr()) throw new VideoFormatException(Problem.HDR);
        WebmColorInfo colors = getColors(track);
        return switch (codec) {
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
    private static WebmColorInfo getColors(WebmVideoTrack track) {
        WebmColorInfo colors = track.colorInfo();
        boolean known = (colors.matrixCoefficients() != VideoColors.UNSPECIFIED) && (colors.matrixCoefficients() != VideoColors.IDENTITY);
        if (known || (track.height() <= 0)) return colors;
        return new WebmColorInfo(colors.primaries(), colors.transferCharacteristics(), YuvMatrix.guess(track.height()), colors.range(), colors.bitsPerChannel());
    }

    private static Factory prepareAv1(WebmVideoTrack track, WebmColorInfo colors) throws VideoFormatException {
        SequenceHeader sequence = SequenceHeaderParser.parseCodecPrivate(track.codecPrivate());
        if ((sequence != null) && sequence.getColors().hdr()) throw new VideoFormatException(Problem.HDR);
        return () -> new Av1Decoder(sequence, colors);
    }

    /**
     * Lets Java compile the decoders in the background, so the first video doesn't start with a slow decoder. Takes a few seconds per codec and stops as soon as a real video gets decoded.
     * Calling it again for the same codec does nothing.
     *
     * @param codecs The most important one first. None for all of them.
     */
    public static void warmUp(@NotNull VideoCodec @NotNull ... codecs) {
        DecoderWarmUp.start(codecs);
    }

    @FunctionalInterface
    public interface Factory {

        @NotNull
        VideoDecoder create();

    }

}
