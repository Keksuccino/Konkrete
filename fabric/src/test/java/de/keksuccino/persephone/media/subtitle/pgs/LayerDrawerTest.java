package de.keksuccino.persephone.media.subtitle.pgs;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayerDrawerTest {

    private static final int WIDTH = 160;
    private static final int HEIGHT = 90;
    private static final int[] SCALED_WIDTHS = {53, 107, 120, 159, 161, 213, 320, 500};

    @Test
    void originalSizeIsExact() {
        byte[] pixels = randomPixels(40 * 30);
        int[] colors = randomColors();
        LayerGroup group = group(new Layer(image(pixels, 40, 30), 5, 3, 20, 10, 30, 20), colors, WIDTH);
        int[] result = draw(group);
        assertEquals(List.of(20, 10, 30, 20), List.of(group.targetLeft, group.targetTop, group.getTargetWidth(), group.getTargetHeight()));
        for (int y = 0; y < 20; y++) {
            for (int x = 0; x < 30; x++) assertEquals(colors[pixels[(y + 3) * 40 + x + 5] & 0xFF], result[y * 30 + x]);
        }
    }

    @Test
    void scalingNeverMakesColorsBrighterThanTheirAlpha() {
        for (int width : SCALED_WIDTHS) {
            LayerGroup group = group(new Layer(image(randomPixels(40 * 30), 40, 30), 0, 0, 20, 10, 40, 30), randomColors(), width);
            int[] result = draw(group);
            for (int i = 0; i < group.getTargetWidth() * group.getTargetHeight(); i++) {
                int alpha = result[i] >>> 24;
                assertTrue((result[i] & 0xFF) <= alpha && ((result[i] >> 8) & 0xFF) <= alpha && ((result[i] >> 16) & 0xFF) <= alpha, Integer.toHexString(result[i]));
            }
        }
    }

    /**
     * Without premultiplied alpha, the edges of a white image would get darker.
     */
    @Test
    void edgesKeepTheirColor() {
        int[] colors = new int[256];
        colors[1] = -1;
        byte[] pixels = new byte[20 * 20];
        Arrays.fill(pixels, (byte) 1);
        for (int width : SCALED_WIDTHS) {
            LayerGroup group = group(new Layer(image(pixels, 20, 20), 0, 0, 50, 30, 20, 20), colors, width);
            int[] result = draw(group);
            double scale = (double) width / WIDTH;
            double sum = 0.0;
            for (int i = 0; i < group.getTargetWidth() * group.getTargetHeight(); i++) {
                int alpha = result[i] >>> 24;
                assertEquals(alpha * 0x01010101, result[i]);
                sum += alpha / 255.0;
            }
            // The image covers the same part of the canvas in all sizes
            assertEquals(20.0 * 20.0 * scale * scale, sum, 20.0 * scale + 2.0, "Width " + width);
            int middle = (group.getTargetHeight() / 2) * group.getTargetWidth() + group.getTargetWidth() / 2;
            assertEquals(-1, result[middle]);
        }
    }

    @Test
    void imagesThatFillTheFrameHaveNoSoftEdges() {
        int[] colors = new int[256];
        colors[1] = 0xFF102030;
        byte[] pixels = new byte[WIDTH * HEIGHT];
        Arrays.fill(pixels, (byte) 1);
        for (int width : SCALED_WIDTHS) {
            LayerGroup group = group(new Layer(image(pixels, WIDTH, HEIGHT), 0, 0, 0, 0, WIDTH, HEIGHT), colors, width);
            assertEquals(width, group.getTargetWidth());
            int[] result = draw(group);
            for (int i = 0; i < group.getTargetWidth() * group.getTargetHeight(); i++) assertEquals(0xFF102030, result[i]);
        }
    }

    /**
     * A single row of pixels has to stay visible, no matter where it is.
     */
    @Test
    void thinLinesSurviveSmallSizes() {
        int[] colors = new int[256];
        colors[1] = -1;
        byte[] pixels = new byte[40];
        Arrays.fill(pixels, (byte) 1);
        for (int y = 20; y < 26; y++) {
            LayerGroup group = group(new Layer(image(pixels, 40, 1), 0, 0, 50, y, 40, 1), colors, 40);
            int[] result = draw(group);
            int sum = 0;
            for (int row = 0; row < group.getTargetHeight(); row++) sum += result[row * group.getTargetWidth() + group.getTargetWidth() / 2] >>> 24;
            assertEquals(64, sum, 6);
        }
    }

    @Test
    void halvesOfAnImageHaveNoGap() {
        int[] colors = new int[256];
        colors[1] = -1;
        byte[] pixels = new byte[40 * 20];
        Arrays.fill(pixels, (byte) 1);
        IndexedImage image = image(pixels, 40, 20);
        List<Layer> halves = List.of(new Layer(image, 0, 0, 30, 20, 20, 20), new Layer(image, 20, 0, 50, 20, 20, 20));
        for (int width : SCALED_WIDTHS) {
            SubtitleCanvas canvas = canvas(width);
            LayerGroup whole = group(new Layer(image, 0, 0, 30, 20, 40, 20), colors, width);
            List<LayerGroup> groups = LayerGroup.create(halves, colors, FrameGeometry.of(WIDTH, HEIGHT, canvas), canvas);
            assertEquals(1, groups.size());
            assertArrayEquals(draw(whole), draw(groups.get(0)));
        }
    }

    @Test
    void laterLayersAreInFront() {
        int[] colors = new int[256];
        colors[1] = 0xFF0000FF;
        colors[2] = 0x80008000;
        IndexedImage back = image(new byte[] {1, 1, 1, 1}, 4, 1);
        IndexedImage front = image(new byte[] {2, 0, 2, 2}, 4, 1);
        SubtitleCanvas canvas = canvas(WIDTH);
        List<LayerGroup> groups = LayerGroup.create(List.of(new Layer(back, 0, 0, 10, 10, 4, 1), new Layer(front, 0, 0, 12, 10, 4, 1)), colors, FrameGeometry.of(WIDTH, HEIGHT, canvas), canvas);
        assertEquals(1, groups.size());
        int[] result = draw(groups.get(0));
        // Half of the red is still there behind the green
        int[] expected = {0xFF0000FF, 0xFF0000FF, 0xFF00807F, 0xFF0000FF, 0x80008000, 0x80008000};
        for (int i = 0; i < expected.length; i++) assertEquals(Integer.toHexString(expected[i]), Integer.toHexString(result[i]));
    }

    @Test
    void imagesNeverOverlap() {
        int[] colors = new int[256];
        colors[1] = -1;
        byte[] pixels = new byte[60 * 60];
        Arrays.fill(pixels, (byte) 1);
        IndexedImage image = image(pixels, 60, 60);
        SubtitleCanvas canvas = canvas(WIDTH);
        // The last one only touches the second one, but the rectangle around both contains the first one
        List<Layer> layers = List.of(new Layer(image, 0, 0, 106, 40, 4, 4), new Layer(image, 0, 0, 100, 0, 10, 10), new Layer(image, 0, 0, 50, 0, 55, 60));
        assertEquals(2, LayerGroup.create(layers.subList(0, 2), colors, FrameGeometry.of(WIDTH, HEIGHT, canvas), canvas).size());
        assertEquals(1, LayerGroup.create(layers, colors, FrameGeometry.of(WIDTH, HEIGHT, canvas), canvas).size());
    }

    @Test
    void nothingGoesOverTheEdgesOfTheCanvas() {
        IndexedImage image = image(randomPixels(40 * 30), 40, 30);
        SubtitleCanvas canvas = new SubtitleCanvas(100, 50, -60, -40, 320, 180, WIDTH, HEIGHT, true);
        List<LayerGroup> groups = LayerGroup.create(List.of(new Layer(image, 0, 0, 20, 10, 40, 30), new Layer(image, 0, 0, 100, 60, 40, 30)), randomColors(), FrameGeometry.of(WIDTH, HEIGHT, canvas), canvas);
        // The second one isn't visible at all
        assertEquals(1, groups.size());
        LayerGroup group = groups.get(0);
        assertEquals(List.of(0, 0), List.of(group.targetLeft, group.targetTop));
        assertTrue(group.targetRight <= 100 && group.targetBottom <= 50);
        draw(group);
    }

    private static SubtitleCanvas canvas(int width) {
        return new SubtitleCanvas(width, width * HEIGHT / WIDTH, 0, 0);
    }

    private static LayerGroup group(Layer layer, int[] colors, int width) {
        SubtitleCanvas canvas = canvas(width);
        FrameGeometry geometry = new FrameGeometry(WIDTH, HEIGHT, (double) canvas.width() / WIDTH, (double) canvas.height() / HEIGHT, 0, 0);
        return LayerGroup.create(List.of(layer), colors, geometry, canvas).get(0);
    }

    private static int[] draw(LayerGroup group) {
        int[] pixels = new int[group.getTargetWidth() * group.getTargetHeight()];
        new LayerDrawer().draw(group, pixels);
        return pixels;
    }

    private static IndexedImage image(byte[] pixels, int width, int height) {
        byte[] packet = new PgsWriter(0).object(0, width, height, PgsWriter.rows(pixels, width)).toPacket();
        SegmentReader segment = new SegmentReader(packet, 0, packet.length);
        segment.next();
        return new IndexedImage(GraphicsObject.start(segment), new byte[0]);
    }

    private static byte[] randomPixels(int count) {
        byte[] pixels = new byte[count];
        new Random(4).nextBytes(pixels);
        return pixels;
    }

    private static int[] randomColors() {
        Random random = new Random(5);
        int[] palette = new int[256];
        for (int i = 0; i < 256; i++) palette[i] = random.nextInt();
        int[] colors = new int[256];
        PaletteColors.convert(palette, 1080, colors);
        return colors;
    }

}
