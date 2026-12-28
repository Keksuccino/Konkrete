package de.keksuccino.persephone.rendering.font;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlyphAtlasTest {

    private static final int PAGE_SIZE = 64;
    private static final long FRAME = TimeUnit.MILLISECONDS.toNanos(16L);

    private final List<TestFonts.Texture> textures = new ArrayList<>();
    private final GlyphAtlas atlas = new GlyphAtlas(PAGE_SIZE, size -> {
        TestFonts.Texture texture = new TestFonts.Texture();
        this.textures.add(texture);
        return texture;
    });
    private long now = Long.MAX_VALUE - TimeUnit.SECONDS.toNanos(5L);
    private int nextGlyph;

    @AfterEach
    void close() {
        this.atlas.close();
        assertEquals(0L, this.openTextures());
    }

    @Test
    void everyKeyIsDifferent() {
        Set<Long> keys = new HashSet<>();
        int count = 0;
        for (int face : new int[]{0, 1, 32, 255}) {
            for (int glyph : new int[]{0, 1, 0xFFFF}) {
                for (int variant : new int[]{0, 3}) {
                    for (int size : new int[]{1, 256, 1023}) {
                        for (int subpixel : new int[]{0, 3}) {
                            for (int outline : new int[]{0, 1, GlyphAtlas.MAX_OUTLINE}) {
                                keys.add(GlyphAtlas.key(face, glyph, variant, size, subpixel, outline));
                                count++;
                            }
                        }
                    }
                }
                keys.add(GlyphAtlas.iconKey(face, glyph, 20));
                count++;
            }
        }
        assertEquals(count, keys.size());
    }

    @Test
    void smallGlyphsShareAPage() {
        GlyphAtlas.Glyph first = this.add(10);
        GlyphAtlas.Glyph second = this.add(10);
        assertSame(first.page(), second.page());
        assertSame(first, this.atlas.find(0L));
        // The corner is white, for underlines
        assertTrue(Math.max(first.u0(), first.v0()) >= (4.0F / PAGE_SIZE));
    }

    @Test
    void unusedPagesGetFreed() {
        GlyphAtlas.Glyph glyph = this.fillPage();
        GlyphAtlas.Page page = glyph.page();
        assertNotNull(page);
        this.now += GlyphAtlas.FREED_AFTER_NANOS;
        this.atlas.cleanUp(this.now);
        assertFalse(page.isClosed());
        this.atlas.cleanUp(this.now + 1L);
        assertTrue(page.isClosed());
        assertNull(this.atlas.find(0L));
        assertEquals(0, this.atlas.pageCount());
    }

    @Test
    void oldPagesGetReplacedBeforeThereAreTooMany() {
        for (int i = 0; i < 100; i++) {
            this.fillPage();
            this.now += GlyphAtlas.REPLACEABLE_AFTER_NANOS / 4L;
        }
        assertEquals(GlyphAtlas.DEFAULT_MAX_PAGES, this.atlas.pageCount());
        assertEquals(GlyphAtlas.DEFAULT_MAX_PAGES, this.openTextures());
    }

    @Test
    void pagesOfTheCurrentFrameNeverGetReplaced() {
        for (int i = 0; i < (GlyphAtlas.DEFAULT_MAX_PAGES + 3); i++) {
            this.fillPage();
        }
        assertEquals(GlyphAtlas.DEFAULT_MAX_PAGES + 3, this.openTextures());
    }

    @Test
    void startsOverIfTooManyPagesAreInUse() {
        List<GlyphAtlas.Page> pages = this.fillPages(GlyphAtlas.DEFAULT_MAX_PAGES + 2);
        this.now += FRAME;
        this.atlas.cleanUp(this.now);
        assertEquals(0, this.atlas.pageCount());
        assertTrue(pages.stream().allMatch(GlyphAtlas.Page::isClosed));
        // The visible text really needs that many, so starting over again and again would only make it slow
        this.fillPages(GlyphAtlas.DEFAULT_MAX_PAGES + 2);
        for (int i = 0; i < 10; i++) {
            this.now += FRAME;
            this.atlas.cleanUp(this.now);
        }
        assertEquals(GlyphAtlas.DEFAULT_MAX_PAGES + 2, this.atlas.pageCount());
        // The higher limit goes away together with the text
        this.now += GlyphAtlas.FREED_AFTER_NANOS + 1L;
        this.atlas.cleanUp(this.now);
        assertEquals(0, this.atlas.pageCount());
        this.now += GlyphAtlas.MIN_RESET_INTERVAL_NANOS;
        this.fillPages(GlyphAtlas.DEFAULT_MAX_PAGES + 1);
        this.atlas.cleanUp(this.now);
        assertEquals(0, this.atlas.pageCount());
    }

    @Test
    void invisibleAndExtremelyBigGlyphsNeedNoSpace() {
        assertNull(this.atlas.add(1L, GlyphRasterizer.EMPTY, this.now).page());
        assertNull(this.add(PAGE_SIZE).page());
        assertEquals(0, this.atlas.pageCount());
        assertNotNull(this.atlas.find(1L), "nothing gets drawn again in every frame");
    }

    private long openTextures() {
        return this.textures.stream().filter(texture -> !texture.closed).count();
    }

    private List<GlyphAtlas.Page> fillPages(int count) {
        List<GlyphAtlas.Page> pages = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            pages.add(this.fillPage().page());
        }
        return pages;
    }

    private GlyphAtlas.Glyph fillPage() {
        return this.add(PAGE_SIZE - 4);
    }

    private GlyphAtlas.Glyph add(int size) {
        return this.atlas.add(this.nextGlyph++, new GlyphRasterizer.GlyphBitmap(size, size, 0, 0, new byte[size * size], null), this.now);
    }

}
