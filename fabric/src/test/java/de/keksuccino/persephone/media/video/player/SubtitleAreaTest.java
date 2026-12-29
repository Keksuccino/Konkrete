package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubtitleAreaTest {

    @NotNull
    private static SubtitleCanvas createCanvas(@NotNull SubtitleArea area, float scale, double videoScaleX, double videoScaleY) {
        return area.createCanvas(scale, videoScaleX, videoScaleY, 1920, 1080, true);
    }

    @ParameterizedTest
    @CsvSource({"13.4, 27.6, 701.3, 394.5, 1, 702, 394", "0, 0, 640, 360, 3, 1920, 1080", "10.5, 10.5, 33.3, 21.7, 3, 99, 65", "0.1, 0.4, 0.2, 5, 1, 0, 5"})
    void theAreaCoversTheClosestPixels(float x, float y, float width, float height, float scale, float pixelWidth, float pixelHeight) {
        SubtitleArea area = new SubtitleArea(x, y, width, height).alignToPixels(scale, 0.0F, 0.0F);
        assertEquals(pixelWidth, area.width() * scale, 0.001F);
        assertEquals(pixelHeight, area.height() * scale, 0.001F);
        if (pixelWidth == 0.0F) assertNull(area.createCanvas(scale, 1.0D, 1.0D, 1920, 1080, true));
    }

    /**
     * Without this, subtitles would be blurry, or a pixel smaller than the video.
     */
    @Test
    void everyPixelOfTheCanvasIsOnePixelOfTheScreen() {
        Random random = new Random(5L);
        for (int i = 0; i < 20_000; i++) {
            float scale = random.nextBoolean() ? (1.0F + random.nextInt(6)) : (0.3F + (random.nextFloat() * 6.0F));
            float translationX = (random.nextFloat() - 0.5F) * 2000.0F;
            float translationY = (random.nextFloat() - 0.5F) * 2000.0F;
            float x = (random.nextFloat() - 0.3F) * 500.0F;
            float y = (random.nextFloat() - 0.3F) * 500.0F;
            float width = 1.0F + (random.nextFloat() * 700.0F);
            float height = 1.0F + (random.nextFloat() * 400.0F);
            SubtitleArea area = new SubtitleArea(x, y, width, height).alignToPixels(scale, translationX, translationY);
            SubtitleCanvas canvas = area.createCanvas(scale, 1.0D, 1.0D, 1920, 1080, true);
            if (canvas == null) continue;
            double left = ((double) area.x() * scale) + translationX;
            double right = ((double) (area.x() + area.width()) * scale) + translationX;
            assertEquals(Math.round(left), left, 0.01D);
            assertEquals(Math.round(right), right, 0.01D);
            if ((canvas.width() * (long) canvas.height()) < 9_000_000L) assertEquals(Math.round(right) - Math.round(left), canvas.width());
            assertEquals(((double) x * scale) + translationX, left, 0.51D);
            assertEquals(((double) (x + width) * scale) + translationX, right, 0.51D);
            // Nothing is cut off, so the video is exactly as large as the area
            assertEquals(new SubtitleCanvas(canvas.width(), canvas.height(), 0, 0, canvas.width(), canvas.height(), 1920, 1080, true), canvas);
        }
    }

    @Test
    void videosThatAreCutOffStayInTheCenter() {
        SubtitleCanvas canvas = createCanvas(new SubtitleArea(0.0F, 0.0F, 101.0F, 100.0F), 1.0F, 2.0D, 1.0D);
        assertEquals(202, canvas.videoWidth());
        assertEquals(100, canvas.videoHeight());
        assertEquals(-50, canvas.videoX());
        assertEquals(0, canvas.videoY());
    }

    @ParameterizedTest
    @CsvSource({"5120, 2880", "30000, 100", "100, 30000", "20000, 20000"})
    void hugeAreasGetASmallerCanvasWithTheSameProportions(float width, float height) {
        SubtitleCanvas canvas = createCanvas(new SubtitleArea(0.0F, 0.0F, width, height), 1.0F, 1.0D, 1.5D);
        assertTrue((canvas.width() * (long) canvas.height()) <= 9_440_000L);
        assertTrue(Math.max(canvas.width(), canvas.height()) <= 8192);
        assertEquals(width / height, canvas.width() / (double) canvas.height(), (width / height) * 0.02D);
        assertEquals(canvas.width(), canvas.videoWidth());
        assertEquals(canvas.height() * 1.5D, canvas.videoHeight(), 0.51D);
    }

}
