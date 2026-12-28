package de.keksuccino.persephone.rendering.pixel;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Sprites belong to the atlas that drew them, so every test needs its own ones.
 */
class PixelAtlasTest {

    private static final PixelPalette RED = PixelPalette.builder().rgb('x', 0xFF0000).build();
    private static final PixelPalette BLUE = PixelPalette.builder().rgb('x', 0x0000FF).build();

    private final FakePixelTexture.Factory textures = new FakePixelTexture.Factory();
    private final PixelAtlas atlas = new PixelAtlas(this.textures);

    @Test
    void spritesHaveTransparentPixelsAroundThem() {
        PixelSprite sprite = PixelSprite.of("xx", "xx");
        this.atlas.resolve(PixelSprite.of("x"), RED);
        PixelAtlas.Entry entry = this.atlas.resolve(sprite, RED);
        this.atlas.resolve(PixelSprite.of("x"), BLUE);
        assertNotNull(entry);
        FakePixelTexture page = this.textures.textures.getFirst();
        for (int y = -1; y <= 2; y++) {
            for (int x = -1; x <= 2; x++) {
                boolean inside = (x >= 0) && (y >= 0) && (x < 2) && (y < 2);
                assertEquals(inside ? 0xFFFF0000 : 0, page.getPixel(entry.u + x, entry.v + y), x + ", " + y);
            }
        }
    }

    @Test
    void everyPaletteOnlyGetsAddedOnce() {
        PixelSprite sprite = PixelSprite.of("x");
        PixelAtlas.Entry red = this.atlas.resolve(sprite, RED);
        PixelAtlas.Entry blue = this.atlas.resolve(sprite, BLUE);
        assertNotNull(red);
        assertNotNull(blue);
        assertNotSame(red, blue);
        assertSame(red, this.atlas.resolve(sprite, RED));
        assertSame(red, this.atlas.resolve(sprite, RED.toBuilder().build()));
        assertEquals(1, this.textures.textures.size());
        assertEquals(2, this.textures.textures.getFirst().uploads.size());
        assertEquals(0xFF0000FF, this.textures.textures.getFirst().getPixel(blue.u, blue.v));
    }

    @Test
    void invisibleSpritesNeedNoSpace() {
        assertNull(this.atlas.resolve(PixelSprite.of(".."), RED));
        assertNull(this.atlas.resolve(PixelSprite.of("y"), RED));
        assertTrue(this.textures.textures.isEmpty());
    }

    @Test
    void bigSpritesGetTheirOwnPage() {
        assertNotNull(this.atlas.resolve(createSprite(600, 2), RED));
        assertEquals(600 + (PixelAtlas.GUTTER * 2), this.textures.textures.getFirst().width);
    }

    @Test
    void unusedVariantsAndPagesDisappear() {
        PixelSprite used = PixelSprite.of("x");
        PixelSprite unused = PixelSprite.of("xx");
        this.atlas.resolve(unused, RED);
        this.removeUnused(used);
        assertEquals(1, this.atlas.getEntryCount());
        assertEquals(0, unused.variantCount);
        assertEquals(1, used.variantCount);
        assertFalse(this.textures.textures.getFirst().isClosed());
        this.removeUnused(null);
        assertEquals(0, this.atlas.getEntryCount());
        assertEquals(0, this.atlas.getPageCount());
        assertTrue(this.textures.textures.getFirst().isClosed());
        assertNotNull(this.atlas.resolve(unused, RED));
    }

    @Test
    void pagesFullOfRemovedVariantsGetReplaced() {
        PixelSprite big = createSprite(500, 300);
        PixelSprite small = PixelSprite.of("x");
        this.atlas.resolve(big, RED);
        this.atlas.resolve(big, BLUE);
        this.atlas.resolve(small, RED);
        assertEquals(2, this.atlas.getPageCount());
        this.removeUnused(small);
        assertTrue(this.textures.textures.stream().allMatch(FakePixelTexture::isClosed));
        PixelAtlas.Entry entry = this.atlas.resolve(small, RED);
        assertNotNull(entry);
        assertEquals(1, this.atlas.getPageCount());
        assertEquals(0xFFFF0000, this.textures.textures.getLast().getPixel(entry.u, entry.v));
    }

    @Test
    void closedPagesComeBack() {
        PixelSprite sprite = PixelSprite.of("x");
        this.atlas.resolve(sprite, RED);
        this.textures.textures.getFirst().close();
        PixelAtlas.Entry entry = this.atlas.resolve(sprite, RED);
        assertNotNull(entry);
        assertEquals(2, this.textures.textures.size());
        assertEquals(1, this.atlas.getPageCount());
        assertEquals(0xFFFF0000, this.textures.textures.getLast().getPixel(entry.u, entry.v));
    }

    @Test
    void thePackerStartsNewRowsBelowTheHighestBlock() {
        PixelAtlasPacker packer = new PixelAtlasPacker(10, 6);
        assertPosition(0, 0, packer.place(4, 3));
        assertPosition(4, 0, packer.place(4, 2));
        // Too high for a new row, but the place next to the others is still free after that
        assertEquals(PixelAtlasPacker.NO_ROOM, packer.place(4, 4));
        assertPosition(8, 0, packer.place(2, 1));
        assertPosition(0, 3, packer.place(4, 3));
        assertEquals(PixelAtlasPacker.NO_ROOM, packer.place(11, 1));
    }

    private static void assertPosition(int x, int y, int position) {
        assertEquals(x, PixelAtlasPacker.unpackX(position));
        assertEquals(y, PixelAtlasPacker.unpackY(position));
    }

    /**
     * New variants count as used in the first check, so this needs one more.
     */
    private void removeUnused(PixelSprite usedSprite) {
        for (int i = 0; i <= PixelAtlas.MAX_UNUSED_CHECKS; i++) {
            if (usedSprite != null) this.atlas.resolve(usedSprite, RED);
            this.atlas.removeUnused();
        }
    }

    @NotNull
    private static PixelSprite createSprite(int width, int height) {
        char[] codes = new char[width * height];
        Arrays.fill(codes, 'x');
        return PixelSprite.of(width, height, codes);
    }

}
