package de.keksuccino.persephone.media.video.decoder;

import de.keksuccino.persephone.media.video.container.ChromaPosition;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.container.HdrMetadata;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VideoColorsTest {

    private static final int BT_709 = 1;
    private static final int UNSPECIFIED = VideoColors.UNSPECIFIED;
    private static final int BT_601 = 6;
    private static final int BT_2020 = 9;
    private static final int PQ = ColorInfo.TRANSFER_PQ;
    private static final HdrMetadata METADATA = new HdrMetadata(1000.0F, 600.0F);

    @Test
    void theFileOnlyFillsInWhatTheVideoDataDoesNotTell() {
        ColorInfo file = new ColorInfo(BT_2020, PQ, BT_2020, 1, 10, ChromaPosition.TOP_LEFT, METADATA);
        VideoColors unknown = new VideoColors(UNSPECIFIED, UNSPECIFIED, UNSPECIFIED, true, false, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN);
        assertEquals(new VideoColors(BT_2020, PQ, BT_2020, true, false, ChromaPosition.TOP_LEFT, METADATA), unknown.withMissingFrom(file));
        VideoColors known = new VideoColors(BT_709, BT_709, BT_601, true, false, ChromaPosition.CENTER, new HdrMetadata(400.0F, 300.0F));
        assertEquals(known, known.withMissingFrom(file));
        assertEquals(unknown, unknown.withMissingFrom(ColorInfo.UNKNOWN));
        // Every value of the metadata counts on its own
        VideoColors half = unknown.withHdrMetadata(new HdrMetadata(0.0F, 300.0F));
        assertEquals(new HdrMetadata(1000.0F, 300.0F), half.withMissingFrom(file).hdrMetadata());
    }

    @Test
    void ignoresMatricesThatCanNotBeRight() {
        ColorInfo rgb = ColorInfo.UNKNOWN.withMatrix(VideoColors.IDENTITY);
        assertEquals(UNSPECIFIED, VideoColors.UNKNOWN.withMissingFrom(rgb).matrixCoefficients());
        // The matrix of a normal video is only a guess for HDR videos
        VideoColors hdr = new VideoColors(UNSPECIFIED, PQ, UNSPECIFIED, false, false, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN);
        assertEquals(UNSPECIFIED, hdr.withMissingFrom(ColorInfo.UNKNOWN.withMatrix(BT_709)).matrixCoefficients());
        assertEquals(BT_709, VideoColors.UNKNOWN.withMissingFrom(ColorInfo.UNKNOWN.withMatrix(BT_709)).matrixCoefficients());
    }

    /**
     * Films with 1280x536 are HD videos without their black bars. Phones make videos that are high and narrow.
     */
    @ParameterizedTest
    @CsvSource({"720, 480, false", "1024, 576, false", "1279, 536, false", "1280, 536, true", "1280, 720, true", "480, 854, true", "1920, 1080, true"})
    void theSizeDecidesIfNobodyTellsTheMatrix(int width, int height, boolean bt709) {
        assertEquals(bt709 ? BT_709 : BT_601, YuvMatrix.guess(width, height));
        assertEquals(bt709, YuvMatrix.isLimitedBt709(VideoColors.UNKNOWN, width, height));
        assertTrue(YuvMatrix.isLimitedBt709(VideoColors.UNKNOWN.withMissingFrom(ColorInfo.UNKNOWN.withMatrix(BT_709)), width, height));
        assertFalse(YuvMatrix.isLimitedBt709(VideoColors.UNKNOWN.withMissingFrom(ColorInfo.UNKNOWN.withMatrix(BT_601)), width, height));
    }

    @Test
    void anythingFromBt2020IsEnoughToRecognizeIt() {
        assertFalse(VideoColors.UNKNOWN.isBt2020());
        assertEquals(ChromaPosition.LEFT, VideoColors.UNKNOWN.findChromaPosition());
        for (ColorInfo file : new ColorInfo[]{ColorInfo.UNKNOWN.withMatrix(BT_2020), new ColorInfo(BT_2020, BT_709, UNSPECIFIED, 0, 0, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN), new ColorInfo(UNSPECIFIED, ColorInfo.TRANSFER_HLG, UNSPECIFIED, 0, 0, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN)}) {
            VideoColors colors = VideoColors.UNKNOWN.withMissingFrom(file);
            assertTrue(colors.isBt2020());
            assertEquals(ChromaPosition.TOP_LEFT, colors.findChromaPosition());
        }
    }

}
