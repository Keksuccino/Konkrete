package de.keksuccino.persephone.media.subtitle.raster;

import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CanvasTest {

    private static final int WIDTH = 300;
    private static final int HEIGHT = 200;
    private static final int RED = 0xFF0000FF;
    private static final int HALF_BLUE = 0x80FF0000;

    private final Canvas canvas = new Canvas();

    private static Mask solid(int x, int y, int width, int height) {
        Mask mask = new Mask();
        mask.reset(x, y, width, height);
        for (int row = 0; row < height; row++) Arrays.fill(mask.data, row * mask.stride, (row * mask.stride) + width, (byte) 255);
        return mask;
    }

    /**
     * Puts the images together, and checks that they don't overlap and stay inside of the canvas.
     */
    private static int[] assemble(List<SubtitleImage> images, int width, int height) {
        int[] pixels = new int[width * height];
        boolean[] used = new boolean[width * height];
        for (SubtitleImage image : images) {
            assertTrue((image.x() >= 0) && (image.y() >= 0) && ((image.x() + image.width()) <= width) && ((image.y() + image.height()) <= height));
            for (int row = 0; row < image.height(); row++) {
                for (int column = 0; column < image.width(); column++) {
                    int target = ((image.y() + row) * width) + image.x() + column;
                    assertTrue(!used[target]);
                    used[target] = true;
                    pixels[target] = image.pixels()[(row * image.width()) + column];
                }
            }
        }
        return pixels;
    }

    private static int blend(int pixel, int color, int coverage) {
        int opacity = Math.round((coverage * (color >>> 24)) / 255.0F);
        int result = 0;
        for (int shift = 0; shift < 32; shift += 8) {
            int channel = (shift == 24) ? 255 : ((color >>> shift) & 0xFF);
            result |= Math.round(((channel * opacity) + (((pixel >>> shift) & 0xFF) * (255 - opacity))) / 255.0F) << shift;
        }
        return result;
    }

    @Test
    void drawsEverythingInOrderWithItsClips() {
        Random random = new Random(3);
        for (int frame = 0; frame < 40; frame++) {
            int[] expected = new int[WIDTH * HEIGHT];
            this.canvas.begin(WIDTH, HEIGHT);
            for (int i = 0; i < 12; i++) {
                Mask mask = MaskOperationsTest.randomMask(random, random.nextInt(WIDTH) - 20, random.nextInt(HEIGHT) - 20, 1 + random.nextInt(200), 1 + random.nextInt(40));
                Mask clip = (random.nextInt(2) == 0) ? null : MaskOperationsTest.randomMask(random, mask.getX() - 10 + random.nextInt(30), mask.getY() - 10 + random.nextInt(30), 1 + random.nextInt(150), 1 + random.nextInt(30));
                boolean solid = random.nextInt(4) == 0;
                boolean inverse = random.nextBoolean();
                int color = random.nextInt() | ((random.nextInt(3) == 0) ? 0xFF000000 : 0);
                int left = mask.getX() + random.nextInt(20) - 10;
                int right = left + random.nextInt(250);
                this.canvas.clearClip();
                this.canvas.setClip(left, -50, right, 150);
                this.canvas.setClipMask(clip, 3, -2, inverse);
                if (solid) {
                    this.canvas.drawRectangle(mask.getX() - 5, mask.getY() + 4, mask.getX() + 50, mask.getY() + 20, color);
                } else {
                    this.canvas.draw(mask, -5, 4, color);
                }
                for (int y = 0; y < Math.min(HEIGHT, 150); y++) {
                    for (int x = Math.max(0, left); x < Math.min(WIDTH, right); x++) {
                        int coverage = solid ? (((x >= (mask.getX() - 5)) && (x < (mask.getX() + 50)) && (y >= (mask.getY() + 4)) && (y < (mask.getY() + 20))) ? 255 : 0) : mask.get(x + 5, y - 4);
                        if (clip != null) coverage = ((coverage * (inverse ? (255 - clip.get(x - 3, y + 2)) : clip.get(x - 3, y + 2))) + 255) >> 8;
                        expected[(y * WIDTH) + x] = blend(expected[(y * WIDTH) + x], color, coverage);
                    }
                }
            }
            assertArrayEquals(expected, assemble(this.canvas.finish(), WIDTH, HEIGHT));
        }
    }

    @Test
    void thingsFarAwayFromEachOtherGetTheirOwnImages() {
        this.canvas.begin(1920, 1080);
        this.canvas.draw(solid(100, 50, 300, 80), 0, 0, RED);
        // The words of a line belong together
        for (int i = 0; i < 6; i++) this.canvas.draw(solid(600 + (i * 120), 1000, 100, 40), 0, 0, RED);
        List<SubtitleImage> images = this.canvas.finish();
        assertEquals(2, images.size());
        assertEquals((300 * 80) + (700 * 40), images.stream().mapToInt(image -> image.width() * image.height()).sum());

        // Boxes that touch each other can still be better on their own
        this.canvas.begin(1920, 1080);
        this.canvas.draw(solid(0, 0, 1920, 32), 0, 0, RED);
        this.canvas.draw(solid(0, 32, 32, 1048), 0, 0, RED);
        images = this.canvas.finish();
        assertEquals(2, images.size());
        assertEquals((1920 * 32) + (32 * 1048), images.stream().mapToInt(image -> image.width() * image.height()).sum());
        this.canvas.begin(1920, 1080);
        assertTrue(this.canvas.finish().isEmpty());
    }

    @Test
    void unchangedImagesAreTheSameObjects() {
        Mask text = solid(700, 980, 500, 60);
        Mask sign = solid(100, 100, 200, 100);
        List<SubtitleImage> first = this.render(text, sign, 0, RED);
        List<SubtitleImage> same = this.render(text, sign, 0, RED);
        assertSame(first, same);
        List<SubtitleImage> moved = this.render(text, sign, 1, RED);
        assertEquals(2, moved.size());
        assertSame(find(first, 700), find(moved, 700));
        assertNotSame(find(first, 100), find(moved, 101));

        // Other pixels in the same mask, another color, and another clip
        Mask half = new Mask();
        half.reset(100, 100, 200, 100);
        MaskOperations.add(half, solid(100, 100, 50, 100), 0, 0);
        sign.copyFrom(half);
        List<SubtitleImage> copied = this.render(text, sign, 1, RED);
        assertNotSame(find(moved, 101), find(copied, 101));
        MaskOperations.subtract(sign, solid(100, 100, 10, 100));
        List<SubtitleImage> changed = this.render(text, sign, 1, RED);
        assertNotSame(find(copied, 101), find(changed, 101));
        assertEquals(0, find(changed, 101).pixels()[60]);
        assertNotSame(find(changed, 101), find(this.render(text, sign, 1, HALF_BLUE), 101));
    }

    private List<SubtitleImage> render(Mask text, Mask sign, int offset, int color) {
        this.canvas.begin(1920, 1080);
        this.canvas.draw(text, 0, 0, RED);
        this.canvas.draw(sign, offset, 0, color);
        return this.canvas.finish();
    }

    private static SubtitleImage find(List<SubtitleImage> images, int x) {
        return images.stream().filter(image -> image.x() == x).findFirst().orElseThrow();
    }

    @Test
    void memoryGetsReusedAfterTheNextFrame() {
        Mask mask = solid(0, 0, 200, 100);
        Set<int[]> arrays = new HashSet<>();
        List<List<SubtitleImage>> results = new ArrayList<>();
        for (int frame = 0; frame < 50; frame++) {
            this.canvas.begin(1920, 1080);
            this.canvas.draw(mask, frame, 0, 0xFF000000 | frame);
            List<SubtitleImage> images = this.canvas.finish();
            arrays.add(images.get(0).pixels());
            results.add(images);
            if (frame == 0) continue;
            SubtitleImage last = results.get(frame - 1).get(0);
            assertEquals(0xFF000000 | (frame - 1), last.pixels()[0]);
            assertEquals(0xFF000000 | (frame - 1), last.pixels()[(200 * 100) - 1]);
        }
        assertEquals(2, arrays.size());
    }

    @Test
    void manyThingsCanStartInTheSameRow() {
        this.canvas.begin(WIDTH, HEIGHT);
        // In front of some and behind others that start in another row
        this.canvas.drawRectangle(0, 0, 10, 10, HALF_BLUE);
        for (int i = 0; i < 200_000; i++) this.canvas.drawRectangle(i % 10, 5, (i % 10) + 1, 6, 0xFF000000 | i);
        this.canvas.drawRectangle(0, 0, 5, 10, HALF_BLUE);
        int[] pixels = assertTimeoutPreemptively(Duration.ofSeconds(5L), () -> assemble(this.canvas.finish(), WIDTH, HEIGHT));
        assertEquals(blend(0xFF000000 | 199_990, HALF_BLUE, 255), pixels[5 * WIDTH]);
        assertEquals(0xFF000000 | 199_999, pixels[(5 * WIDTH) + 9]);
        assertEquals(blend(0, HALF_BLUE, 255), pixels[(6 * WIDTH) + 9]);
    }

    @Test
    void groupsGetBlendedTogether() {
        this.canvas.begin(WIDTH, HEIGHT);
        this.canvas.drawRectangle(0, 0, 100, 50, HALF_BLUE);
        this.canvas.beginGroup();
        this.canvas.drawRectangle(10, 10, 40, 40, RED);
        this.canvas.draw(solid(0, 0, 30, 30), 20, 20, 0xFF00FF00);
        this.canvas.endGroup(128);
        int[] pixels = assemble(this.canvas.finish(), WIDTH, HEIGHT);
        int below = blend(0, HALF_BLUE, 255);
        assertEquals(below, pixels[0]);
        // The green part covers the red one completely before both get transparent
        assertEquals(blend(below, 0x800000FF, 255), pixels[(15 * WIDTH) + 15]);
        assertEquals(blend(below, 0x8000FF00, 255), pixels[(30 * WIDTH) + 30]);
        assertEquals(blend(below, 0x8000FF00, 255), pixels[(45 * WIDTH) + 45]);
    }

    @Test
    void groupsCanBeInsideOfEachOther() {
        this.canvas.begin(WIDTH, HEIGHT);
        this.canvas.beginGroup();
        this.canvas.beginGroup();
        this.canvas.endGroup(255);
        this.canvas.beginGroup();
        this.canvas.drawRectangle(0, 0, 10, 10, RED);
        // Too far away for the same image
        this.canvas.drawRectangle(250, 150, 260, 160, RED);
        this.canvas.endGroup(128);
        this.canvas.drawRectangle(5, 0, 10, 10, 0xFF00FF00);
        this.canvas.endGroup(128);
        List<SubtitleImage> images = this.canvas.finish();
        assertEquals(2, images.size());
        int[] pixels = assemble(images, WIDTH, HEIGHT);
        assertEquals(64, pixels[0] >>> 24, 1);
        assertEquals(64, pixels[(155 * WIDTH) + 255] >>> 24, 1);
        assertEquals(0x80008000, pixels[7]);
        // Nothing of an invisible group is left
        this.canvas.begin(WIDTH, HEIGHT);
        this.canvas.beginGroup();
        this.canvas.drawRectangle(0, 0, 10, 10, RED);
        this.canvas.endGroup(0);
        assertTrue(this.canvas.finish().isEmpty());
    }

    @Test
    void groupsKeepTheirImages() {
        List<List<SubtitleImage>> frames = new ArrayList<>();
        for (int opacity : new int[] {100, 100, 101}) {
            this.canvas.begin(WIDTH, HEIGHT);
            this.canvas.beginGroup();
            this.canvas.drawRectangle(0, 0, 10, 10, RED);
            this.canvas.endGroup(opacity);
            frames.add(this.canvas.finish());
        }
        assertSame(frames.get(0).get(0), frames.get(1).get(0));
        assertNotSame(frames.get(1).get(0), frames.get(2).get(0));
    }

}
