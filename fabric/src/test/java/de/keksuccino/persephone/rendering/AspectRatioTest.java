package de.keksuccino.persephone.rendering;

import de.keksuccino.persephone.rendering.AspectRatio.Size;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AspectRatioTest {

    @ParameterizedTest
    @CsvSource({
            "1920, 1080, 300, 300, 300, 168, 533, 300",
            "1080, 1920, 300, 300, 168, 300, 300, 533",
            "64, 64, 300, 200, 200, 200, 300, 300",
            "400, 200, 100, 50, 100, 50, 100, 50",
            // Wider than the area by less than a pixel
            "201, 100, 100, 50, 100, 50, 100, 50",
            // Wider than the area by exactly one pixel, so a rounding error would stretch the image to the size of the area
            "12, 147, 15, 196, 15, 183, 16, 196"
    })
    void fitsIntoAndCoversAreas(int width, int height, int areaWidth, int areaHeight, int fitWidth, int fitHeight, int coverWidth, int coverHeight) {
        AspectRatio ratio = new AspectRatio(width, height);
        assertEquals(new Size(fitWidth, fitHeight), ratio.fit(areaWidth, areaHeight));
        assertEquals(new Size(coverWidth, coverHeight), ratio.cover(areaWidth, areaHeight));
    }

    // Results without decimals have to be exact. A rounding error would cut off a whole pixel, for example with 1x49.
    @Test
    void wholeResultsAreExact() {
        for (int width = 1; width <= 200; width++) {
            for (int height = 1; height <= 200; height++) {
                AspectRatio ratio = new AspectRatio(width, height);
                for (int scale = 1; scale <= 3; scale++) {
                    Size scaled = new Size(width * scale, height * scale);
                    assertEquals(scaled, new Size(ratio.getWidthFor(scaled.height()), ratio.getHeightFor(scaled.width())));
                    assertEquals(scaled, ratio.fit(scaled.width(), scaled.height()));
                    assertEquals(scaled, ratio.cover(scaled.width(), scaled.height()));
                }
            }
        }
    }

    // The size of a texture is 0 until it is loaded
    @ParameterizedTest
    @CsvSource({"0, 0", "0, 50", "50, 0"})
    void unknownSizesHaveNoSurface(int width, int height) {
        AspectRatio ratio = new AspectRatio(width, height);
        assertEquals(0, ratio.getWidthFor(100));
        assertEquals(0, ratio.getHeightFor(100));
        Size fit = ratio.fit(300, 200);
        Size cover = ratio.cover(300, 200);
        assertTrue((fit.width() == 0) || (fit.height() == 0));
        assertTrue((cover.width() == 0) || (cover.height() == 0));
    }

}
