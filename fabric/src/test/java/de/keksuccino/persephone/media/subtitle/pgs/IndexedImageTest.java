package de.keksuccino.persephone.media.subtitle.pgs;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IndexedImageTest {

    @Test
    void decodesAllCodes() {
        IndexedImage image = decode(100, 5, 7, 0, 0x80 | 5, 9, 0, 3, 0, 0xC0, 80, 200, 0, 0x80 | 11, 1, 0, 0, /* row */ 0, 0x40, 100, 0, 0, /* row */ 0, 0xC0, 100, 3, 0, 0, /* row */ 0, 0x40, 70, 0, 30, 0, 0, /* row */ 0, 0xC0, 100, 4);
        byte[] first = new byte[100];
        first[0] = 7;
        Arrays.fill(first, 1, 6, (byte) 9);
        Arrays.fill(first, 9, 89, (byte) 200);
        Arrays.fill(first, 89, 100, (byte) 1);
        assertArrayEquals(first, row(image, 0));
        assertArrayEquals(new byte[100], row(image, 1));
        assertArrayEquals(filled(100, 3), row(image, 2));
        assertArrayEquals(new byte[100], row(image, 3));
        assertArrayEquals(filled(100, 4), row(image, 4));
    }

    @Test
    void runsCanBeLongerThan255() {
        IndexedImage image = decode(1000, 1, 0, 0xC0 | (1000 >> 8), 1000 & 0xFF, 5, 0, 0);
        assertArrayEquals(filled(1000, 5), row(image, 0));
    }

    @Test
    void repairsBrokenRows() {
        // Too short, too long, without an end, and missing
        IndexedImage image = decode(4, 5, 1, 1, 0, 0, 0, 0x80 | 9, 2, 0, 0, 3, 3, 3, 3, 4, 4, 4, 4);
        assertArrayEquals(new byte[] {1, 1, -1, -1}, row(image, 0));
        assertArrayEquals(filled(4, 2), row(image, 1));
        assertArrayEquals(filled(4, 3), row(image, 2));
        assertArrayEquals(filled(4, 4), row(image, 3));
        assertArrayEquals(filled(4, -1), row(image, 4));
    }

    @Test
    void cutOffCodesAreIgnored() {
        for (int[] end : new int[][] {{0}, {0, 0x41}, {0, 0x85}, {0, 0xC1}, {0, 0xC1, 5}}) {
            int[] data = Arrays.copyOf(new int[] {1, 1, 1}, 3 + end.length);
            System.arraycopy(end, 0, data, 3, end.length);
            assertArrayEquals(new byte[] {1, 1, 1, -1}, row(decode(4, 1, data), 0));
        }
    }

    @Test
    void smallDataNeverNeedsMuchMemory() {
        assertTrue(decode(65535, 65535, 1, 0, 0).pixels.length <= 65535 * 3);
        // More pixels than any disc can have
        byte[] rows = new byte[65535 * 2];
        assertEquals(0, new IndexedImage(object(65535, 65535, rows), new byte[0]).pixels.length);
    }

    @Test
    void reusesMemoryThatIsLargeEnough() {
        byte[] memory = filled(10, 8);
        IndexedImage image = new IndexedImage(object(3, 2, PgsWriter.rows(3, 2, 6)), memory);
        assertSame(memory, image.pixels);
        assertArrayEquals(filled(3, 6), row(image, 1));
        assertEquals(12, new IndexedImage(object(4, 3, PgsWriter.rows(4, 3, 6)), memory).pixels.length);
    }

    @Test
    void layersOnlyContainWhatIsVisible() {
        int[] colors = new int[256];
        colors[2] = 0xFF0000FF;
        // Two parts with 70 empty rows between them, where 0 and 1 are transparent
        byte[] pixels = new byte[10 * 100];
        Arrays.fill(pixels, 0, 50, (byte) 1);
        pixels[10 * 5 + 3] = 2;
        pixels[10 * 8 + 6] = 2;
        pixels[10 * 79 + 9] = 2;
        IndexedImage image = new IndexedImage(object(10, 100, PgsWriter.rows(pixels, 10)), new byte[0]);
        List<Layer> layers = new ArrayList<>();
        image.addLayers(layers, 0, 0, 500, 300, 10, 100, colors);
        assertEquals(List.of(new Layer(image, 3, 5, 503, 305, 4, 4), new Layer(image, 9, 79, 509, 379, 1, 1)), layers);
        // Only a part of the image
        layers.clear();
        image.addLayers(layers, 4, 6, 500, 300, 5, 50, colors);
        assertEquals(List.of(new Layer(image, 6, 8, 502, 302, 1, 1)), layers);
        layers.clear();
        image.addLayers(layers, 0, 0, 0, 0, 10, 100, new int[256]);
        assertEquals(List.of(), layers);
    }

    @Test
    void onlyUsedColorsMatter() {
        IndexedImage image = decode(4, 1, 1, 1, 0, 2, 0, 0);
        int[] colors = new int[256];
        int[] others = new int[256];
        others[2] = 5;
        assertTrue(image.isSame(colors, others));
        others[1] = 5;
        assertFalse(image.isSame(colors, others));
    }

    private static byte[] row(IndexedImage image, int row) {
        return Arrays.copyOfRange(image.pixels, row * image.width, (row + 1) * image.width);
    }

    private static byte[] filled(int length, int value) {
        byte[] row = new byte[length];
        Arrays.fill(row, (byte) value);
        return row;
    }

    private static IndexedImage decode(int width, int height, int... data) {
        return new IndexedImage(object(width, height, PgsWriter.bytes(data).toByteArray()), new byte[0]);
    }

    private static GraphicsObject object(int width, int height, byte[] rows) {
        byte[] packet = new PgsWriter(0).object(0, width, height, rows, 60000).toPacket();
        SegmentReader segment = new SegmentReader(packet, 0, packet.length);
        segment.next();
        GraphicsObject object = GraphicsObject.start(segment);
        while (segment.next()) object = object.append(segment);
        return object;
    }

}
