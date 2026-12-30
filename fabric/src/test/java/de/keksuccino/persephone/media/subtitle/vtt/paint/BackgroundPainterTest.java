package de.keksuccino.persephone.media.subtitle.vtt.paint;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Frame;
import de.keksuccino.persephone.media.subtitle.raster.Canvas;
import de.keksuccino.persephone.media.subtitle.vtt.css.CssColor;
import de.keksuccino.persephone.media.subtitle.vtt.css.CueStyle;
import de.keksuccino.persephone.media.subtitle.vtt.css.Gradient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class BackgroundPainterTest {

    private static final int WIDTH = 400;
    private static final int HEIGHT = 300;
    private static final int BLACK = 0xFF000000;
    private static final int WHITE = 0xFFFFFFFF;

    private final FrameBudget budget = new FrameBudget();

    BackgroundPainterTest() {
        this.budget.setCanvas(WIDTH, HEIGHT);
        this.budget.nextFrame();
    }

    /**
     * Fills the canvas with a gradient from black to white on top of red.
     */
    private Frame paint(double degrees) {
        CueStyle style = new CueStyle();
        style.backgroundColor = CssColor.of(0xFFFF0000);
        style.backgroundGradient = new Gradient(Math.toRadians(degrees), 0, 0, List.of(new Gradient.Stop(CssColor.of(BLACK), 0.0, 0.0), new Gradient.Stop(CssColor.of(WHITE), 1.0, 0.0)), false);
        CuePicture picture = new CuePicture(this.budget);
        int[] area = {0, 0, WIDTH, HEIGHT};
        BackgroundPainter.paint(area, area, style, WIDTH, HEIGHT, 0, picture);
        Canvas canvas = new Canvas();
        canvas.begin(WIDTH, HEIGHT);
        picture.draw(canvas, 0, 0);
        return Frame.of(canvas.finish(), new SubtitleCanvas(WIDTH, HEIGHT, WIDTH, HEIGHT));
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.0, 45.0, 90.0, 100.0, 180.0, 269.5, 300.0})
    void everyPixelHasItsColor(double degrees) {
        Frame frame = this.paint(degrees);
        double x = Math.sin(Math.toRadians(degrees));
        double y = -Math.cos(Math.toRadians(degrees));
        double length = Math.abs(WIDTH * x) + Math.abs(HEIGHT * y);
        for (int row = 0; row < HEIGHT; row++) {
            for (int column = 0; column < WIDTH; column++) {
                double place = (((column + 0.5 - (WIDTH / 2.0)) * x) + ((row + 0.5 - (HEIGHT / 2.0)) * y)) / length;
                int gray = frame.get(column, row) & 0xFF;
                assertEquals((place + 0.5) * 255.0, gray, 2.0);
                assertEquals(BLACK | (gray * 0x010101), frame.get(column, row));
            }
        }
    }

    @Test
    void onlyTheColorIsLeftIfThereIsNoTimeForAGradient() {
        CuePicture other = new CuePicture(this.budget);
        long left = (1L << 31) - (this.budget.getCost(WIDTH, HEIGHT) * 2L);
        for (long i = left / this.budget.getCost(WIDTH, HEIGHT); i > 0L; i--) other.addRectangle(0, 0, WIDTH, HEIGHT, WHITE);
        Frame frame = this.paint(45.0);
        assertFalse(other.isTooLarge());
        for (int row = 0; row < HEIGHT; row++) {
            for (int column = 0; column < WIDTH; column++) assertEquals(0xFF0000FF, frame.get(column, row));
        }
    }

}
