package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.script.ColorMatrix;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VideoColorsTest {

    @Test
    void onlyOldScriptsOnHdVideosNeedACorrection() {
        for (ColorMatrix matrix : ColorMatrix.values()) {
            assertFalse(VideoColors.needsCorrection(matrix, false));
            assertEquals((matrix == ColorMatrix.DEFAULT) || (matrix == ColorMatrix.BT601_LIMITED), VideoColors.needsCorrection(matrix, true));
        }
    }

    @Test
    void grayStaysTheSame() {
        for (int gray = 0; gray < 256; gray++) {
            int corrected = VideoColors.correct(gray * 0x010101);
            // The brightness of a video has fewer steps
            assertEquals(gray, corrected & 0xFF, 1);
            assertEquals(corrected & 0xFF, (corrected >> 8) & 0xFF);
            assertEquals(corrected & 0xFF, (corrected >> 16) & 0xFF);
        }
    }

    @Test
    void colorsChangeLikeInAnOldRenderer() {
        // Pure red is Y 81.5, Cr 240 in BT.601. BT.709 has a larger part of the red in its brightness, so it gets darker for the same numbers.
        assertColor(0x0000FF, 255, 24, 0);
        assertColor(0x00FF00, 0, 216, 0);
        assertColor(0xFF0000, 0, 15, 255);
        assertEquals(0x7F000000, VideoColors.correct(0x7F000000));
    }

    private static void assertColor(int color, int red, int green, int blue) {
        int corrected = VideoColors.correct(color);
        assertEquals(red, corrected & 0xFF, 2);
        assertEquals(green, (corrected >> 8) & 0xFF, 2);
        assertEquals(blue, (corrected >> 16) & 0xFF, 2);
    }

    @Test
    void resultsStayInTheirRange() {
        for (int color = 0; color < 0x1000000; color += 0x10305) assertTrue((VideoColors.correct(color) >>> 24) == 0);
    }

}
