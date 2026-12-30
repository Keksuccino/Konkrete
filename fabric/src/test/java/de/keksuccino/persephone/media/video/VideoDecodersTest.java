package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.av1.Av1Sample;
import de.keksuccino.persephone.media.video.container.ChromaPosition;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.container.HdrMetadata;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.container.VideoTrackInfo;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.decoder.VideoDecoderTest;
import de.keksuccino.persephone.media.video.decoder.VideoDecoderTest.Result;
import de.keksuccino.persephone.media.video.decoder.VideoSample;
import de.keksuccino.persephone.media.video.vp8.Vp8Sample;
import de.keksuccino.persephone.media.video.vp9.Vp9Sample;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Timeout(60)
class VideoDecodersTest {

    private static final long WAIT_MILLIS = 20000L;
    private static final int BT_709 = 1;
    private static final int BT_601 = 6;
    private static final int BT_2020 = 9;
    private static final int LIMITED_RANGE = 1;
    private static final int FULL_RANGE = 2;

    private static final Map<VideoCodec, VideoSample> SAMPLES = Map.of(VideoCodec.AV1, Av1Sample.SCREEN, VideoCodec.VP9, Vp9Sample.INTER, VideoCodec.VP8, Vp8Sample.INTER);

    @Test
    void videosWithDifferentCodecsDecodeAtTheSameTime() {
        List<Result> expected = new ArrayList<>();
        List<CompletableFuture<Result>> results = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            for (VideoCodec codec : VideoCodec.values()) {
                VideoSample sample = SAMPLES.get(codec);
                expected.add(VideoDecoderTest.expected(sample));
                results.add(CompletableFuture.supplyAsync(() -> {
                    try (VideoDecoder decoder = VideoDecoders.prepare(track(codec, 0, ColorInfo.UNKNOWN)).create()) {
                        return VideoDecoderTest.decode(decoder, sample.packets());
                    } catch (Exception ex) {
                        throw new IllegalStateException(ex);
                    }
                }));
            }
        }
        assertEquals(expected, results.stream().map(CompletableFuture::join).toList());
    }

    /**
     * The size of the pictures can change in the middle of a video, but the colors have to stay the same. So only the size in the file counts, and all samples are tiny.
     */
    @ParameterizedTest
    @EnumSource
    void sizeOfTheVideoDecidesAboutUnknownColors(VideoCodec codec) throws Exception {
        assertEquals(BT_709, decodeFirst(codec, 720, ColorInfo.UNKNOWN).matrixCoefficients());
        assertEquals(BT_601, decodeFirst(codec, 480, ColorInfo.UNKNOWN).matrixCoefficients());
        // Without a size in the file, the pictures are all there is
        assertEquals(VideoColors.UNSPECIFIED, decodeFirst(codec, 0, ColorInfo.UNKNOWN).matrixCoefficients());
        assertEquals(BT_601, decodeFirst(codec, 720, colors(BT_601, LIMITED_RANGE)).matrixCoefficients());
        assertEquals(BT_709, decodeFirst(codec, 720, colors(VideoColors.IDENTITY, LIMITED_RANGE)).matrixCoefficients());
    }

    @Test
    void onlyTheFileKnowsTheRangeOfVp8() throws Exception {
        assertEquals(true, decodeFirst(VideoCodec.VP8, 720, colors(BT_709, FULL_RANGE)).fullRange());
        assertEquals(false, decodeFirst(VideoCodec.VP8, 720, colors(BT_709, LIMITED_RANGE)).fullRange());
        assertEquals(false, decodeFirst(VideoCodec.VP8, 720, ColorInfo.UNKNOWN).fullRange());
        assertEquals(false, decodeFirst(VideoCodec.VP9, 720, colors(BT_709, FULL_RANGE)).fullRange());
    }

    /**
     * Files with HDR can leave out the matrix, but it's never the one that the size of the video suggests.
     */
    @ParameterizedTest
    @EnumSource
    void picturesKnowTheHdrColorsOfTheFile(VideoCodec codec) throws Exception {
        HdrMetadata metadata = new HdrMetadata(1000.0F, 600.0F);
        ColorInfo colors = new ColorInfo(BT_2020, ColorInfo.TRANSFER_PQ, ColorInfo.UNSPECIFIED, LIMITED_RANGE, 0, ChromaPosition.TOP_LEFT, metadata);
        assertEquals(new VideoColors(BT_2020, ColorInfo.TRANSFER_PQ, VideoColors.UNSPECIFIED, false, false, ChromaPosition.TOP_LEFT, metadata), decodeFirst(codec, 720, colors));
    }

    private static VideoColors decodeFirst(VideoCodec codec, int height, ColorInfo colors) throws Exception {
        try (VideoDecoder decoder = VideoDecoders.prepare(track(codec, height, colors)).create()) {
            byte[] packet = SAMPLES.get(codec).packets().getFirst();
            decoder.submit(packet, 0, packet.length, 0L);
            DecodedPicture picture = decoder.await(WAIT_MILLIS);
            picture.release();
            return picture.colors;
        }
    }

    private static ColorInfo colors(int matrixCoefficients, int range) {
        return new ColorInfo(ColorInfo.UNSPECIFIED, ColorInfo.UNSPECIFIED, matrixCoefficients, range, 0, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN);
    }

    private static VideoTrackInfo track(VideoCodec codec, int height, ColorInfo colors) {
        int width = (height * 16) / 9;
        TrackInfo info = new TrackInfo(1L, TrackType.VIDEO, codec.getDisplayName(), null, null, Set.of(), null);
        return new VideoTrackInfo(info, codec, new byte[0], width, height, width, height, 0L, colors);
    }

}
