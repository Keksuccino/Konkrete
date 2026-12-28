package de.keksuccino.persephone.rendering.pixel;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PixelCanvasTest {

    private static final int RED = 0xFFFF0000;

    private final FakePixelTexture.Factory textures = new FakePixelTexture.Factory();

    @Test
    void blankCanvasesNeedNoTexture() {
        PixelCanvas canvas = new PixelCanvas("test", this.textures);
        assertNull(canvas.updateTexture());
        canvas.resize(8, 4);
        canvas.clear();
        assertNull(canvas.updateTexture());
        assertTrue(this.textures.textures.isEmpty());
    }

    @Test
    void onlyUploadsTheChangedAreaAndOnlyOnce() {
        PixelCanvas canvas = this.createCanvas(8, 6);
        canvas.setPixel(0, 0, RED);
        canvas.updateTexture();
        canvas.setPixel(2, 1, RED);
        canvas.fillRect(5, 3, 2, 2, RED);
        canvas.updateTexture();
        canvas.updateTexture();
        FakePixelTexture texture = this.textures.textures.getFirst();
        assertEquals(List.of(new FakePixelTexture.Upload(0, 0, 8, 6), new FakePixelTexture.Upload(2, 1, 5, 4)), texture.uploads);
        assertEquals(RED, texture.getPixel(2, 1));
        assertEquals(RED, texture.getPixel(6, 4));
        assertEquals(0, texture.getPixel(3, 2));
    }

    @Test
    void directChangesNeedMarkDirty() {
        PixelCanvas canvas = this.createCanvas(4, 4);
        canvas.getPixels()[(2 * 4) + 1] = RED;
        assertFalse(canvas.isDirty());
        canvas.markDirty(1, 2, 100, 100);
        canvas.updateTexture();
        assertEquals(RED, this.textures.textures.getFirst().getPixel(1, 2));
        // The canvas knows that it's not blank anymore
        canvas.clear();
        assertEquals(0, canvas.getPixel(1, 2));
    }

    @Test
    void clearedCanvasesDrawNothingButKeepTheirTextureUpToDate() {
        PixelCanvas canvas = this.createCanvas(4, 4);
        canvas.fillRect(0, 0, 4, 4, RED);
        canvas.updateTexture();
        canvas.clear();
        assertNull(canvas.updateTexture());
        canvas.setPixel(3, 3, RED);
        canvas.updateTexture();
        assertEquals(1, this.textures.textures.size());
        assertEquals(0, this.textures.textures.getFirst().getPixel(0, 0));
        assertEquals(RED, this.textures.textures.getFirst().getPixel(3, 3));
    }

    @Test
    void resizeClearsTheCanvasAndClosesTheTexture() {
        PixelCanvas canvas = this.createCanvas(4, 4);
        canvas.setPixel(0, 0, RED);
        canvas.updateTexture();
        assertFalse(canvas.resize(4, 4));
        assertEquals(RED, canvas.getPixel(0, 0));
        assertTrue(canvas.resize(6, 3));
        assertTrue(this.textures.textures.getFirst().isClosed());
        assertEquals(0, canvas.getPixel(0, 0));
        canvas.setPixel(5, 2, RED);
        canvas.updateTexture();
        assertEquals(6, this.textures.textures.getLast().width);
        assertEquals(3, this.textures.textures.getLast().height);
        canvas.close();
        assertTrue(this.textures.textures.getLast().isClosed());
        assertNull(canvas.updateTexture());
    }

    @Test
    void closedTexturesComeBackWithAllPixels() {
        PixelCanvas canvas = this.createCanvas(4, 2);
        canvas.setPixel(3, 1, RED);
        canvas.updateTexture();
        // For example because nobody drew it for a while
        this.textures.textures.getFirst().close();
        canvas.updateTexture();
        assertEquals(RED, this.textures.textures.getLast().getPixel(3, 1));
        canvas.releaseTexture();
        assertTrue(this.textures.textures.getLast().isClosed());
        canvas.updateTexture();
        assertEquals(3, this.textures.textures.size());
        assertEquals(RED, this.textures.textures.getLast().getPixel(3, 1));
    }

    @Test
    void everythingOutsideOfTheCanvasGetsIgnored() {
        PixelCanvas canvas = this.createCanvas(4, 4);
        canvas.setPixel(-1, 0, RED);
        canvas.blendPixel(4, 2, RED);
        canvas.fillRect(10, 10, 5, 5, RED);
        canvas.blendRect(0, 0, 0, 5, 0x80FF0000);
        canvas.markDirty(4, 0, 1, 1);
        assertFalse(canvas.isDirty());
        assertEquals(0, canvas.getPixel(4, 4));
        canvas.fillRect(-2, -2, 3, 3, RED);
        canvas.blendRect(3, 3, 9, 9, RED);
        canvas.blendLine(-5, 1, 20, 1, RED);
        assertEquals(List.of("#...", "####", "....", "...#"), toRows(canvas));
    }

    @Test
    void transparentColorsOnlyReplaceWithTheSetAndFillMethods() {
        PixelCanvas canvas = this.createCanvas(4, 1);
        canvas.fillRect(0, 0, 4, 1, 0xFF000000);
        canvas.setPixel(0, 0, 0x80FFFFFF);
        canvas.blendPixel(1, 0, 0x80FFFFFF);
        canvas.blendRect(2, 0, 1, 1, 0x80FFFFFF);
        canvas.fillRect(3, 0, 1, 1, 0x80FFFFFF);
        assertEquals(0x80FFFFFF, canvas.getPixel(0, 0));
        assertEquals(0xFF808080, canvas.getPixel(1, 0));
        assertEquals(0xFF808080, canvas.getPixel(2, 0));
        assertEquals(0x80FFFFFF, canvas.getPixel(3, 0));
    }

    @Test
    void spritesCanGetFlippedAndScaled() {
        PixelPalette palette = PixelPalette.builder().argb('#', RED).build();
        PixelSprite sprite = PixelSprite.of("##.", "..#");
        PixelCanvas canvas = this.createCanvas(8, 4);
        canvas.blendSprite(sprite, palette, 1, 0, true, false, 2);
        assertEquals(List.of("...####.", "...####.", ".##.....", ".##....."), toRows(canvas));
        canvas.clear();
        canvas.blendSprite(sprite, palette, -1, 3, false, true, 1);
        canvas.blendSprite(sprite, palette, 5, 0);
        assertEquals(List.of(".....##.", ".......#", "........", ".#......"), toRows(canvas));
    }

    @NotNull
    private PixelCanvas createCanvas(int width, int height) {
        PixelCanvas canvas = new PixelCanvas("test", this.textures);
        canvas.resize(width, height);
        return canvas;
    }

    @NotNull
    private static List<String> toRows(@NotNull PixelCanvas canvas) {
        String[] rows = new String[canvas.getHeight()];
        for (int y = 0; y < rows.length; y++) {
            StringBuilder row = new StringBuilder();
            for (int x = 0; x < canvas.getWidth(); x++) row.append((canvas.getPixel(x, y) == 0) ? '.' : '#');
            rows[y] = row.toString();
        }
        return List.of(rows);
    }

}
