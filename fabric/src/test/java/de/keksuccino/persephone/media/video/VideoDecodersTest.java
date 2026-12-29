package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.av1.Av1Sample;
import de.keksuccino.persephone.media.video.av1.Av1WarmUpVideo;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.decoder.VideoDecoderTest;
import de.keksuccino.persephone.media.video.decoder.VideoDecoderTest.Result;
import de.keksuccino.persephone.media.video.decoder.VideoSample;
import de.keksuccino.persephone.media.video.vp8.Vp8Sample;
import de.keksuccino.persephone.media.video.vp8.Vp8WarmUpVideo;
import de.keksuccino.persephone.media.video.vp9.Vp9Sample;
import de.keksuccino.persephone.media.video.vp9.Vp9WarmUpVideo;
import de.keksuccino.persephone.media.video.webm.WebmColorInfo;
import de.keksuccino.persephone.media.video.webm.WebmVideoTrack;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Timeout(60)
class VideoDecodersTest {

    private static final long WAIT_MILLIS = 20000L;
    private static final int BT_709 = 1;
    private static final int BT_601 = 6;
    private static final int PQ = 16;
    private static final int LIMITED_RANGE = 1;
    private static final int FULL_RANGE = 2;
    private static final byte[] NO_DATA = new byte[0];

    private static final Map<VideoCodec, VideoSample> SAMPLES = Map.of(VideoCodec.AV1, Av1Sample.SCREEN, VideoCodec.VP9, Vp9Sample.INTER, VideoCodec.VP8, Vp8Sample.INTER);
    /** The MD5s come from other decoders, like the ones of the samples. */
    private static final Map<VideoCodec, VideoSample> WARM_UP_VIDEOS = Map.of(VideoCodec.AV1, new VideoSample("c530ad481fe0a64144ebeb01aee4a9ea", 12, Av1WarmUpVideo.FILE), VideoCodec.VP9, new VideoSample("e0c71a4ffc4df4d422731541a682741e", 12, Vp9WarmUpVideo.FILE), VideoCodec.VP8, new VideoSample("79542150a3ec7950e989cbc36fe5871c", 12, Vp8WarmUpVideo.FILE));

    @Test
    void videosWithDifferentCodecsDecodeAtTheSameTime() {
        List<Result> expected = new ArrayList<>();
        List<CompletableFuture<Result>> results = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            for (VideoCodec codec : VideoCodec.values()) {
                for (VideoSample sample : List.of(SAMPLES.get(codec), WARM_UP_VIDEOS.get(codec))) {
                    expected.add(VideoDecoderTest.expected(sample));
                    results.add(CompletableFuture.supplyAsync(() -> {
                        try (VideoDecoder decoder = VideoDecoders.prepare(track(codec, 0, NO_DATA, WebmColorInfo.UNKNOWN)).create()) {
                            return VideoDecoderTest.decode(decoder, sample.packets());
                        } catch (Exception ex) {
                            throw new IllegalStateException(ex);
                        }
                    }));
                }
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
        assertEquals(BT_709, decodeFirst(codec, 720, WebmColorInfo.UNKNOWN).matrixCoefficients());
        assertEquals(BT_601, decodeFirst(codec, 480, WebmColorInfo.UNKNOWN).matrixCoefficients());
        // Without a size in the file, the pictures are all there is
        assertEquals(VideoColors.UNSPECIFIED, decodeFirst(codec, 0, WebmColorInfo.UNKNOWN).matrixCoefficients());
        assertEquals(BT_601, decodeFirst(codec, 720, colors(BT_601, LIMITED_RANGE)).matrixCoefficients());
        assertEquals(BT_709, decodeFirst(codec, 720, colors(VideoColors.IDENTITY, LIMITED_RANGE)).matrixCoefficients());
    }

    @Test
    void onlyTheFileKnowsTheRangeOfVp8() throws Exception {
        assertEquals(true, decodeFirst(VideoCodec.VP8, 720, colors(BT_709, FULL_RANGE)).fullRange());
        assertEquals(false, decodeFirst(VideoCodec.VP8, 720, colors(BT_709, LIMITED_RANGE)).fullRange());
        assertEquals(false, decodeFirst(VideoCodec.VP8, 720, WebmColorInfo.UNKNOWN).fullRange());
        assertEquals(false, decodeFirst(VideoCodec.VP9, 720, colors(BT_709, FULL_RANGE)).fullRange());
    }

    @Test
    void unsupportedVp9VideosGetRefusedWithoutDecoding() {
        // The bit depth has the ID 3 in the codec private data
        WebmVideoTrack track = track(VideoCodec.VP9, 720, new byte[]{3, 1, 10}, WebmColorInfo.UNKNOWN);
        assertEquals(Problem.BIT_DEPTH, assertThrows(VideoFormatException.class, () -> VideoDecoders.prepare(track)).getProblem());
    }

    @ParameterizedTest
    @EnumSource
    void hdrGetsRefusedWithoutDecoding(VideoCodec codec) {
        WebmColorInfo colors = new WebmColorInfo(9, PQ, 9, LIMITED_RANGE, 0);
        assertEquals(Problem.HDR, assertThrows(VideoFormatException.class, () -> VideoDecoders.prepare(track(codec, 720, NO_DATA, colors))).getProblem());
    }

    private static VideoColors decodeFirst(VideoCodec codec, int height, WebmColorInfo colors) throws Exception {
        try (VideoDecoder decoder = VideoDecoders.prepare(track(codec, height, NO_DATA, colors)).create()) {
            byte[] packet = SAMPLES.get(codec).packets().getFirst();
            decoder.submit(packet, 0, packet.length, 0L);
            DecodedPicture picture = decoder.await(WAIT_MILLIS);
            picture.release();
            return picture.colors;
        }
    }

    private static WebmColorInfo colors(int matrixCoefficients, int range) {
        return new WebmColorInfo(WebmColorInfo.UNSPECIFIED, WebmColorInfo.UNSPECIFIED, matrixCoefficients, range, 0);
    }

    private static WebmVideoTrack track(VideoCodec codec, int height, byte[] codecPrivate, WebmColorInfo colors) {
        int width = (height * 16) / 9;
        return new WebmVideoTrack(1L, codec.getId(), codecPrivate, width, height, width, height, 0L, colors);
    }

}
