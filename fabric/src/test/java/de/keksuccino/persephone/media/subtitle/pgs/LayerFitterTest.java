package de.keksuccino.persephone.media.subtitle.pgs;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LayerFitterTest {

    private static final SubtitleCanvas CROPPED = new SubtitleCanvas(1920, 800, 1920, 800);

    @Test
    void movesTextOutOfTheCutOffBars() {
        // 140 rows are missing at the top and at the bottom
        check(CROPPED, 0, -140, text(400, 950, 1000, 90));
        check(CROPPED, 0, 140, text(400, 50, 1000, 90));
        // A part of it would be visible, and it moves as far as the others
        check(CROPPED, 0, -140, text(400, 870, 1000, 90));
    }

    @Test
    void leavesVisibleTextAlone() {
        check(CROPPED, 0, 0, text(400, 700, 1000, 90));
        check(CROPPED, 0, 0, text(400, 200, 1000, 90));
        check(new SubtitleCanvas(1920, 1080, 1920, 1080), 0, 0, text(0, 1070, 1000, 10));
        // There is a bar for it on the canvas
        check(new SubtitleCanvas(1920, 1080, 0, 140, 1920, 800, 1920, 800, true), 0, 0, text(400, 950, 1000, 90));
    }

    @Test
    void movesLinesTogether() {
        List<Layer> layers = new ArrayList<>(List.of(text(400, 100, 300, 90), text(400, 700, 1000, 90), text(400, 950, 1000, 90)));
        List<Layer> expected = List.of(layers.get(0).move(0, 140), layers.get(1).move(0, -140), layers.get(2).move(0, -140));
        LayerFitter.fit(layers, FrameGeometry.of(1920, 1080, CROPPED), CROPPED);
        assertEquals(expected, layers);
    }

    @Test
    void movesTextSidewaysToo() {
        SubtitleCanvas canvas = new SubtitleCanvas(1440, 1080, -240, 0, 1920, 1080, 1920, 1080, true);
        check(canvas, 240, 0, text(100, 500, 300, 90));
        check(canvas, -240, 0, text(1600, 500, 300, 90));
        check(canvas, 0, 0, text(300, 500, 1320, 90));
        // Only as far as there is space at the other side
        check(canvas, 1440 - 14 - (1500 - 240), 0, text(200, 500, 1300, 90));
    }

    @Test
    void shrinksTextThatIsTooWide() {
        SubtitleCanvas canvas = new SubtitleCanvas(1000, 1080, -460, 0, 1920, 1080, 1920, 1080, true);
        List<Layer> layers = new ArrayList<>(List.of(text(210, 950, 1500, 90)));
        FrameGeometry geometry = LayerFitter.fit(layers, FrameGeometry.of(1920, 1080, canvas), canvas);
        assertEquals(960.0, 1500 * geometry.scaleX(), 1e-6);
        assertEquals(geometry.scaleX(), geometry.scaleY());
        double left = geometry.x() + layers.get(0).x() * geometry.scaleX();
        assertTrue(left >= 0.0 && left + 960.0 <= 1000.0, "Starts at " + left);
    }

    @Test
    void backgroundsGetCutOffLikeTheVideo() {
        check(CROPPED, 0, 0, text(0, 0, 1920, 1080));
        SubtitleCanvas canvas = new SubtitleCanvas(1000, 1080, -460, 0, 1920, 1080, 1920, 1080, true);
        check(canvas, 0, 0, text(0, 0, 1920, 1080));
    }

    private static void check(SubtitleCanvas canvas, int moveX, int moveY, Layer layer) {
        List<Layer> layers = new ArrayList<>(List.of(layer));
        FrameGeometry geometry = FrameGeometry.of(1920, 1080, canvas);
        assertEquals(geometry, LayerFitter.fit(layers, geometry, canvas));
        assertEquals(List.of(layer.move(moveX, moveY)), layers);
    }

    private static Layer text(int x, int y, int width, int height) {
        return new Layer(IMAGE, 0, 0, x, y, width, height);
    }

    private static final IndexedImage IMAGE = createImage();

    private static IndexedImage createImage() {
        byte[] packet = new PgsWriter(0).object(0, 1920, 1080, new byte[] {1}).toPacket();
        SegmentReader segment = new SegmentReader(packet, 0, packet.length);
        segment.next();
        return new IndexedImage(GraphicsObject.start(segment), new byte[0]);
    }

}
