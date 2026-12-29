package de.keksuccino.persephone.rendering.font;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.IntFunction;

/**
 * Collects the drawn glyphs of a {@link SmoothFont} in textures. All of its files, sizes and variants share the same textures ("pages"), so most texts render with a single one, even if they contain emojis.
 *
 * <p>Glyphs get drawn for one exact size, so changing the GUI scale or zooming makes all old ones useless. Pages that weren't used for a moment get freed for that reason.
 * The atlas keeps no copy of the pixels in memory.</p>
 */
final class GlyphAtlas {

    static final int DEFAULT_MAX_PAGES = 8;
    /** How long a page has to be unused before it gets replaced by a new one if there are already too many. Has to be much longer than one frame, because the current frame can still draw it. */
    static final long REPLACEABLE_AFTER_NANOS = TimeUnit.SECONDS.toNanos(1L);
    static final long FREED_AFTER_NANOS = TimeUnit.SECONDS.toNanos(30L);
    /** If all pages are full again this soon after starting over, the visible text really needs that many. */
    static final long MIN_RESET_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(60L);

    /** Every page starts with a small white area, so underlines can get drawn together with the glyphs. */
    private static final int WHITE_AREA_SIZE = 4;
    private static final int MIN_BUFFER_SIZE = 64 * 64 * 4;

    private static final int GLYPH_BITS = 16;
    private static final int FACE_BITS = 8;
    private static final int VARIANT_BITS = 2;
    private static final int SUBPIXEL_BITS = 2;
    private static final int SIZE_BITS = 10;
    private static final int OUTLINE_BITS = 6;
    private static final long ICON_FLAG = 1L << (GLYPH_BITS + FACE_BITS + VARIANT_BITS + SUBPIXEL_BITS + SIZE_BITS + OUTLINE_BITS);
    static final int MAX_FACES = 1 << FACE_BITS;
    static final int MAX_OUTLINE = (1 << OUTLINE_BITS) - 1;

    private final int pageSize;
    private final IntFunction<GlyphTexture> textures;
    private final Long2ObjectOpenHashMap<Glyph> glyphs = new Long2ObjectOpenHashMap<>();
    private final List<Page> pages = new ArrayList<>();
    private int maxPages = DEFAULT_MAX_PAGES;
    private long lastResetNanos;
    private boolean everReset;
    @Nullable
    private ByteBuffer buffer;

    /**
     * @param pageSize the width and height of the pages in pixels
     * @param textures creates the texture of a page with the given size
     */
    GlyphAtlas(int pageSize, @NotNull IntFunction<GlyphTexture> textures) {
        this.pageSize = pageSize;
        this.textures = textures;
    }

    /**
     * Everything that makes a drawn glyph different from others.
     *
     * @param pixelSize the text size in pixels, up to 1023
     * @param subpixel how many quarters of a pixel the glyph is moved to the right, up to 3
     * @param outline the thickness of the outline in quarters of a pixel, up to {@link #MAX_OUTLINE}. 0 is the normal glyph.
     */
    static long key(int face, int glyph, int variant, int pixelSize, int subpixel, int outline) {
        long key = outline;
        key = (key << SIZE_BITS) | pixelSize;
        key = (key << SUBPIXEL_BITS) | subpixel;
        key = (key << VARIANT_BITS) | variant;
        key = (key << FACE_BITS) | face;
        return (key << GLYPH_BITS) | glyph;
    }

    /**
     * Icons get drawn by the size of their visible part instead of the text size, so they must never share a glyph with text.
     *
     * @param inkSize the size of the longer side of the visible part in pixels, up to 1023
     */
    static long iconKey(int face, int glyph, int inkSize) {
        return key(face, glyph, 0, inkSize, 0, 0) | ICON_FLAG;
    }

    @Nullable
    Glyph find(long key) {
        return this.glyphs.get(key);
    }

    /**
     * Uploads a drawn glyph.
     */
    @NotNull
    Glyph add(long key, @NotNull GlyphRasterizer.GlyphBitmap bitmap, long nowNanos) {
        Glyph glyph = this.upload(bitmap, nowNanos);
        this.glyphs.put(key, glyph);
        if (glyph.page() != null) glyph.page().glyphKeys.add(key);
        return glyph;
    }

    @NotNull
    private Glyph upload(@NotNull GlyphRasterizer.GlyphBitmap bitmap, long nowNanos) {
        int width = bitmap.width();
        int height = bitmap.height();
        // Glyphs that don't even fit into an empty page are extremely rare, because the size of drawn glyphs is limited. Only characters that are many times wider than high can get there.
        if (bitmap.isEmpty() || (width > (this.pageSize - WHITE_AREA_SIZE)) || (height > (this.pageSize - WHITE_AREA_SIZE))) return Glyph.EMPTY;
        Page page = null;
        long position = AtlasPacker.NO_SPACE;
        for (int i = 0; (i < this.pages.size()) && (position == AtlasPacker.NO_SPACE); i++) {
            page = this.pages.get(i);
            position = page.packer.allocate(width, height);
        }
        if (position == AtlasPacker.NO_SPACE) {
            page = this.addPage(nowNanos);
            position = page.packer.allocate(width, height);
        }
        int x = AtlasPacker.x(position);
        int y = AtlasPacker.y(position);
        page.texture.write(this.toRgba(bitmap), x, y, width, height);
        float size = this.pageSize;
        return new Glyph(page, x / size, y / size, (x + width) / size, (y + height) / size, bitmap.left(), bitmap.top(), width, height);
    }

    @NotNull
    private ByteBuffer toRgba(@NotNull GlyphRasterizer.GlyphBitmap bitmap) {
        int pixelCount = bitmap.width() * bitmap.height();
        ByteBuffer buffer = this.buffer(pixelCount * 4);
        byte[] coverage = bitmap.coverage();
        int[] argb = bitmap.argb();
        // The buffer is little-endian, so an integer in the format ABGR has the bytes red, green, blue, alpha
        if (coverage != null) {
            for (int i = 0; i < pixelCount; i++) {
                buffer.putInt(i * 4, ((coverage[i] & 0xFF) << 24) | 0x00FFFFFF);
            }
        } else if (argb != null) {
            for (int i = 0; i < pixelCount; i++) {
                int color = argb[i];
                buffer.putInt(i * 4, (color & 0xFF00FF00) | ((color >> 16) & 0xFF) | ((color & 0xFF) << 16));
            }
        }
        return buffer;
    }

    /**
     * Returns the page to draw lines on if the text has no glyphs.
     */
    @NotNull
    Page anyPage(long nowNanos) {
        return this.pages.isEmpty() ? this.addPage(nowNanos) : this.pages.getFirst();
    }

    @NotNull
    private Page addPage(long nowNanos) {
        if (this.pages.size() >= this.maxPages) {
            Page oldest = this.pages.getFirst();
            for (Page page : this.pages) {
                if ((page.lastUsedNanos - oldest.lastUsedNanos) < 0L) oldest = page;
            }
            // If all of them are in use, there simply is one more until the next clean up
            if ((nowNanos - oldest.lastUsedNanos) > REPLACEABLE_AFTER_NANOS) this.removePage(oldest);
        }
        Page page = new Page(this.textures.apply(this.pageSize), this.pageSize, nowNanos);
        ByteBuffer white = this.buffer(WHITE_AREA_SIZE * WHITE_AREA_SIZE * 4);
        for (int i = 0; i < white.limit(); i++) {
            white.put(i, (byte)0xFF);
        }
        // Always ends up in the corner, because the page is empty
        page.packer.allocate(WHITE_AREA_SIZE, WHITE_AREA_SIZE);
        page.texture.write(white, 0, 0, WHITE_AREA_SIZE, WHITE_AREA_SIZE);
        this.pages.add(page);
        return page;
    }

    private void removePage(@NotNull Page page) {
        for (int i = 0; i < page.glyphKeys.size(); i++) {
            this.glyphs.remove(page.glyphKeys.getLong(i));
        }
        this.pages.remove(page);
        page.close();
    }

    /**
     * Frees pages that nobody needs anymore. Only call this between two frames.
     *
     * <p>Pages stay in use if only one of their glyphs still is, so there can be more and more of them that are nearly empty. Starting over with only the glyphs that are visible right now gets rid of them.</p>
     */
    void cleanUp(long nowNanos) {
        if (this.pages.size() > this.maxPages) {
            if (this.everReset && ((nowNanos - this.lastResetNanos) < MIN_RESET_INTERVAL_NANOS)) {
                this.maxPages = this.pages.size();
            } else {
                this.everReset = true;
                this.lastResetNanos = nowNanos;
                this.clear();
            }
            return;
        }
        for (int i = this.pages.size() - 1; i >= 0; i--) {
            Page page = this.pages.get(i);
            if ((nowNanos - page.lastUsedNanos) > FREED_AFTER_NANOS) this.removePage(page);
        }
        this.maxPages = Math.max(DEFAULT_MAX_PAGES, Math.min(this.maxPages, this.pages.size()));
    }

    int pageCount() {
        return this.pages.size();
    }

    @NotNull
    private ByteBuffer buffer(int bytes) {
        if ((this.buffer == null) || (this.buffer.capacity() < bytes)) {
            if (this.buffer != null) MemoryUtil.memFree(this.buffer);
            this.buffer = MemoryUtil.memAlloc(Math.max(bytes, MIN_BUFFER_SIZE)).order(ByteOrder.LITTLE_ENDIAN);
        }
        this.buffer.clear().limit(bytes);
        return this.buffer;
    }

    private void clear() {
        this.pages.forEach(Page::close);
        this.pages.clear();
        this.glyphs.clear();
    }

    void close() {
        this.clear();
        if (this.buffer != null) MemoryUtil.memFree(this.buffer);
        this.buffer = null;
    }

    static final class Page {

        private final GlyphTexture texture;
        private final AtlasPacker packer;
        private final LongArrayList glyphKeys = new LongArrayList();
        private final float whiteUv;
        private long lastUsedNanos;
        private boolean closed;

        private Page(@NotNull GlyphTexture texture, int size, long nowNanos) {
            this.texture = texture;
            this.packer = new AtlasPacker(size, size);
            this.whiteUv = (WHITE_AREA_SIZE / 2.0F) / size;
            this.lastUsedNanos = nowNanos;
        }

        /** Has to get called in every frame that draws something of the page, also if the mesh comes from a cache. Otherwise, the page gets freed while it's still visible. */
        void markUsed(long nowNanos) {
            this.lastUsedNanos = nowNanos;
        }

        @NotNull
        GlyphTexture texture() {
            return this.texture;
        }

        /** The U and V coordinate of a white pixel. */
        float whiteUv() {
            return this.whiteUv;
        }

        /** Nothing is allowed to draw glyphs of a closed page anymore. */
        boolean isClosed() {
            return this.closed;
        }

        private void close() {
            this.closed = true;
            this.texture.close();
        }

    }

    /**
     * Where a glyph is in its page, and where to draw it relative to the position on the baseline, in pixels.
     *
     * @param page NULL if there is nothing to draw, like for spaces
     */
    record Glyph(@Nullable Page page, float u0, float v0, float u1, float v1, int left, int top, int width, int height) {

        private static final Glyph EMPTY = new Glyph(null, 0.0F, 0.0F, 0.0F, 0.0F, 0, 0, 0, 0);

    }

}
