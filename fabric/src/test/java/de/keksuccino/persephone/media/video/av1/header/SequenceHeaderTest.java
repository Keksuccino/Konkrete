package de.keksuccino.persephone.media.video.av1.header;

import de.keksuccino.persephone.media.video.decoder.VideoColors;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SequenceHeaderTest {

    private static final int BT_709 = 1;

    /**
     * If YUV pixels were shown as RGB, the whole video would be green and pink.
     */
    @ParameterizedTest
    @CsvSource({"0, 0, true", "1, 0, false", "1, 1, false"})
    void onlyVideosWithAllChromaPixelsCanBeRgb(int subsamplingX, int subsamplingY, boolean rgb) {
        SequenceHeader header = new SequenceHeader();
        header.subsamplingX = subsamplingX;
        header.subsamplingY = subsamplingY;
        header.matrixCoefficients = VideoColors.IDENTITY;
        assertEquals(rgb ? VideoColors.IDENTITY : VideoColors.UNSPECIFIED, header.getColors().matrixCoefficients());
        header.matrixCoefficients = BT_709;
        assertEquals(BT_709, header.getColors().matrixCoefficients());
    }

}
