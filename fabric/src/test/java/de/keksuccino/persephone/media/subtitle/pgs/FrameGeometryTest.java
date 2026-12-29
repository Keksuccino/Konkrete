package de.keksuccino.persephone.media.subtitle.pgs;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FrameGeometryTest {

    @Test
    void coversVideosWithTheSameShape() {
        check(new SubtitleCanvas(1920, 1080, 1920, 1080), 1.0, 1.0, 0, 0);
        check(new SubtitleCanvas(2560, 1440, 1280, 720), 4.0 / 3.0, 4.0 / 3.0, 0, 0);
        // The sizes don't have exactly the same shape
        check(new SubtitleCanvas(854, 480, 854, 480), 854.0 / 1920.0, 480.0 / 1080.0, 0, 0);
        check(new SubtitleCanvas(1000, 900, -30, 90, 1280, 720, 1920, 1080, true), 2.0 / 3.0, 2.0 / 3.0, -30, 90);
    }

    @Test
    void isLargerThanVideosWithoutTheirBars() {
        check(new SubtitleCanvas(1920, 800, 1920, 800), 1.0, 1.0, 0, -140);
        check(new SubtitleCanvas(1920, 1080, 0, 140, 1920, 800, 1920, 800, true), 1.0, 1.0, 0, 0);
        check(new SubtitleCanvas(1440, 1080, 1440, 1080), 1.0, 1.0, -240, 0);
        check(new SubtitleCanvas(640, 480, 640, 480), 480.0 / 1080.0, 480.0 / 1080.0, -107, 0);
        // A few missing rows must not make the graphics blurry
        check(new SubtitleCanvas(1920, 1072, 1920, 1072), 1.0, 1.0, 0, -4);
        check(new SubtitleCanvas(1920, 800, 0, 0), 1.0, 1.0, 0, -140);
    }

    @Test
    void stretchesTogetherWithPixelsThatAreNotSquare() {
        // HD video with 1440 columns that fill the same width
        check(new SubtitleCanvas(1920, 1080, 1440, 1080), 1.0, 1.0, 0, 0);
        // Graphics of a DVD
        assertEquals(new FrameGeometry(720, 576, 1024.0 / 720.0, 1.0, 0, 0), FrameGeometry.of(720, 576, new SubtitleCanvas(1024, 576, 720, 576)));
        FrameGeometry cropped = FrameGeometry.of(720, 576, new SubtitleCanvas(1024, 432, 720, 432));
        assertEquals(1024.0 / 720.0, cropped.scaleX(), 1e-9);
        assertEquals(1.0, cropped.scaleY(), 1e-9);
        assertEquals(-72, cropped.y());
    }

    @Test
    void compositionsWithoutASizeUseTheOneOfTheVideo() {
        SubtitleCanvas canvas = new SubtitleCanvas(1280, 720, 1920, 1080);
        assertEquals(FrameGeometry.of(1920, 1080, canvas), FrameGeometry.of(new Composition(0, 0, 0, List.of()), canvas));
        // If that isn't known either, it's the one on the screen
        assertEquals(new FrameGeometry(1280, 720, 1.0, 1.0, 0, 0), FrameGeometry.of(new Composition(1920, 0, 0, List.of()), new SubtitleCanvas(1280, 720, 0, 0)));
    }

    @Test
    void shrinksAroundTheMiddleOfTheCanvas() {
        SubtitleCanvas canvas = new SubtitleCanvas(1000, 1000, -500, 0, 2000, 1000, 1920, 1080, true);
        assertEquals(new FrameGeometry(1920, 1080, 0.5, 1.0, 0, 250), new FrameGeometry(1920, 1080, 1.0, 2.0, -500, 0).shrink(0.5, canvas));
    }

    private static void check(SubtitleCanvas canvas, double scaleX, double scaleY, int x, int y) {
        FrameGeometry geometry = FrameGeometry.of(1920, 1080, canvas);
        assertEquals(scaleX, geometry.scaleX(), 1e-9);
        assertEquals(scaleY, geometry.scaleY(), 1e-9);
        assertEquals(x, geometry.x());
        assertEquals(y, geometry.y());
    }

}
