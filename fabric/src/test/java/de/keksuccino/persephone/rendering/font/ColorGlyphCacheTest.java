package de.keksuccino.persephone.rendering.font;

import de.keksuccino.persephone.rendering.font.color.ColorGlyph;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import org.junit.jupiter.api.Test;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ColorGlyphCacheTest {

    /** The clock can have any value, also negative ones. */
    private static final long START = Long.MAX_VALUE - (ColorGlyphCache.KEPT_NANOS / 2L);

    private static BufferedImage decode(ColorGlyphCache cache, float size) {
        ColorGlyphReader.EmbeddedBitmap bitmap = cache.reader().findBitmap(ColorFonts.GLYPH, size);
        assertNotNull(bitmap);
        return cache.decodeImage(ColorFonts.GLYPH, bitmap);
    }

    private static ColorGlyphCache createCache() throws Exception {
        OpenTypeTables tables = OpenTypeTables.parse(ColorFonts.cbdt(1, 17, 20, 40));
        assertNotNull(tables);
        ColorGlyphReader reader = ColorGlyphReader.create(tables, glyph -> new Rectangle());
        assertNotNull(reader);
        return new ColorGlyphCache(reader);
    }

    @Test
    void keepsGlyphsAsLongAsTheyGetUsed() throws Exception {
        ColorGlyphCache cache = createCache();
        BufferedImage small = decode(cache, 20.0F);
        BufferedImage large = decode(cache, 40.0F);
        assertEquals(20, small.getWidth());
        assertEquals(40, large.getWidth());
        long now = START;
        for (int i = 0; i < 5; i++) {
            cache.cleanUp(now);
            assertSame(small, decode(cache, 20.0F));
            now += ColorGlyphCache.KEPT_NANOS;
        }
        cache.cleanUp(now);
        cache.cleanUp(now + ColorGlyphCache.KEPT_NANOS);
        assertEquals(2, cache.size());
        cache.cleanUp(now + ColorGlyphCache.KEPT_NANOS + 1L);
        assertEquals(0, cache.size());
        assertNotSame(small, decode(cache, 20.0F));
    }

    @Test
    void remembersGlyphsWithoutShapes() throws Exception {
        ColorGlyphCache cache = createCache();
        assertNull(cache.findShapes(ColorFonts.GLYPH));
        assertNull(cache.findShapes(ColorFonts.GLYPH));
        assertEquals(1, cache.size());
    }

    @Test
    void brokenImagesDrawNothing() throws Exception {
        assertNull(createCache().decodeImage(ColorFonts.GLYPH, new ColorGlyphReader.EmbeddedBitmap(20, new byte[10], 0)));
    }

    @Test
    void neverKeepsMoreShapesThanAllowed() throws Exception {
        LoadedFace face = LoadedFace.read(TestFonts.open(TestFonts.COLOR_EMOJI));
        ColorGlyphCache cache = face.colorGlyphs();
        assertNotNull(cache);
        IntArrayList sizes = new IntArrayList();
        for (int glyph = 0; glyph < 2000; glyph++) {
            ColorGlyph shapes = cache.findShapes(glyph);
            sizes.add((shapes != null) ? shapes.memorySize() : 0);
        }
        // Only the last ones are left
        int kept = 0;
        for (int i = sizes.size() - cache.size(); i < sizes.size(); i++) kept += sizes.getInt(i);
        assertTrue(cache.size() < 2000);
        assertTrue(kept <= ColorGlyphCache.MAX_SHAPE_BYTES);
        assertTrue(kept > (ColorGlyphCache.MAX_SHAPE_BYTES * 0.7D));
    }

}
