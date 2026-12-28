package de.keksuccino.persephone.rendering.pixel;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Holds every {@link PixelSprite} in every {@link PixelPalette} it gets drawn with. A sprite gets added the first time it gets drawn with a palette, so all sprites end up on a few textures,
 * and Minecraft can draw many of them at once. The transparent pixels around every sprite keep its neighbors out of it.
 *
 * <p>Variants that nobody drew for a few seconds get removed, for example the old colors after the user picked new ones. If most of the space belongs to removed variants, all pages get closed,
 * and the variants that are still in use come back when they get drawn the next time.</p>
 */
final class PixelAtlas {

    static final int PAGE_SIZE = 512;
    /** Transparent pixels around every baked sprite */
    static final int GUTTER = 1;
    /** About 10 seconds */
    static final int MAX_UNUSED_CHECKS = 5;

    private static final PixelAtlas INSTANCE = new PixelAtlas(PixelTextures::create);

    private final PixelTexture.Factory textureFactory;
    private final List<Page> pages = new ArrayList<>();
    private final List<Entry> entries = new ArrayList<>();
    private int[] bakeBuffer = new int[256];

    /**
     * The variants are part of the sprites, so a sprite must only ever get drawn by one atlas. That's why there is only one for the whole game, see {@link #get()}.
     */
    PixelAtlas(@NotNull PixelTexture.Factory textureFactory) {
        this.textureFactory = textureFactory;
    }

    @NotNull
    static PixelAtlas get() {
        return INSTANCE;
    }

    /**
     * Returns the sprite with the colors of the palette, and adds it first if needed. Returns NULL if there is no visible pixel.
     */
    @Nullable
    Entry resolve(@NotNull PixelSprite sprite, @NotNull PixelPalette palette) {
        Entry entry = findVariant(sprite, palette);
        if (entry == null) {
            entry = new Entry(sprite, palette);
            addVariant(sprite, entry);
            this.entries.add(entry);
        }
        entry.used = true;
        if (entry.empty) return null;
        if ((entry.page == null) || entry.page.texture.isClosed()) {
            if (entry.page != null) this.dropPage(entry.page);
            this.place(entry);
            if (entry.empty) return null;
        }
        return entry;
    }

    @Nullable
    private static Entry findVariant(@NotNull PixelSprite sprite, @NotNull PixelPalette palette) {
        Entry[] variants = sprite.variants;
        int count = sprite.variantCount;
        // This is faster and almost always enough
        for (int i = 0; i < count; i++) {
            if (variants[i].palette == palette) return variants[i];
        }
        for (int i = 0; i < count; i++) {
            if (variants[i].palette.equals(palette)) return variants[i];
        }
        return null;
    }

    private static void addVariant(@NotNull PixelSprite sprite, @NotNull Entry entry) {
        if (sprite.variantCount == sprite.variants.length) {
            Entry[] grown = new Entry[Math.max(2, sprite.variants.length * 2)];
            System.arraycopy(sprite.variants, 0, grown, 0, sprite.variantCount);
            sprite.variants = grown;
        }
        sprite.variants[sprite.variantCount++] = entry;
    }

    private static void removeVariant(@NotNull PixelSprite sprite, @NotNull Entry entry) {
        Entry[] variants = sprite.variants;
        for (int i = 0; i < sprite.variantCount; i++) {
            if (variants[i] == entry) {
                System.arraycopy(variants, i + 1, variants, i, sprite.variantCount - i - 1);
                variants[--sprite.variantCount] = null;
                return;
            }
        }
    }

    private void place(@NotNull Entry entry) {
        PixelSprite sprite = entry.sprite;
        int w = sprite.getWidth();
        int h = sprite.getHeight();
        int blockWidth = w + GUTTER * 2;
        int blockHeight = h + GUTTER * 2;
        int pixelCount = blockWidth * blockHeight;
        if (this.bakeBuffer.length < pixelCount) this.bakeBuffer = new int[Math.max(pixelCount, this.bakeBuffer.length * 2)];
        int[] buffer = this.bakeBuffer;
        Arrays.fill(buffer, 0, pixelCount, 0);
        boolean visible = sprite.bakeInto(entry.palette, buffer, GUTTER * blockWidth + GUTTER, blockWidth);
        if (!visible) {
            entry.empty = true;
            entry.page = null;
            return;
        }
        Page page = null;
        int packed = PixelAtlasPacker.NO_ROOM;
        for (int i = this.pages.size() - 1; i >= 0; i--) {
            Page candidate = this.pages.get(i);
            if (candidate.texture.isClosed()) continue;
            packed = candidate.packer.place(blockWidth, blockHeight);
            if (packed != PixelAtlasPacker.NO_ROOM) {
                page = candidate;
                break;
            }
        }
        if (page == null) {
            // Big sprites get their own page
            int pageWidth = Math.max(PAGE_SIZE, blockWidth);
            int pageHeight = Math.max(PAGE_SIZE, blockHeight);
            page = new Page(this.textureFactory.create("atlas", pageWidth, pageHeight), pageWidth, pageHeight);
            this.pages.add(page);
            packed = page.packer.place(blockWidth, blockHeight);
        }
        int blockX = PixelAtlasPacker.unpackX(packed);
        int blockY = PixelAtlasPacker.unpackY(packed);
        page.texture.upload(buffer, 0, blockWidth, blockX, blockY, blockWidth, blockHeight);
        page.usedArea += pixelCount;
        entry.page = page;
        entry.u = blockX + GUTTER;
        entry.v = blockY + GUTTER;
        entry.area = pixelCount;
    }

    private void dropPage(@NotNull Page page) {
        page.texture.close();
        this.pages.remove(page);
        for (Entry entry : this.entries) {
            if (entry.page == page) entry.page = null;
        }
    }

    /**
     * Removes variants that nobody drew for a while. Gets called every few seconds between two frames.
     */
    void removeUnused() {
        long liveArea = 0L;
        for (int i = this.entries.size() - 1; i >= 0; i--) {
            Entry entry = this.entries.get(i);
            if (entry.used) {
                entry.used = false;
                entry.unusedChecks = 0;
            } else if (++entry.unusedChecks >= MAX_UNUSED_CHECKS) {
                this.entries.remove(i);
                removeVariant(entry.sprite, entry);
                entry.page = null;
                continue;
            }
            if (entry.page != null) liveArea += entry.area;
        }
        long pageArea = 0L;
        long usedArea = 0L;
        for (Page page : this.pages) {
            pageArea += (long)page.width * page.height;
            usedArea += page.usedArea;
        }
        // The space of removed variants never gets used again, so too much of it would lead to more and more pages
        boolean mostlyRemoved = (this.pages.size() > 1) && (((usedArea - liveArea) * 2L) > pageArea);
        if ((liveArea == 0L) || mostlyRemoved) this.closePages();
    }

    private void closePages() {
        for (Page page : this.pages) page.texture.close();
        this.pages.clear();
        for (Entry entry : this.entries) entry.page = null;
    }

    int getPageCount() {
        return this.pages.size();
    }

    int getEntryCount() {
        return this.entries.size();
    }

    static final class Entry {

        final PixelSprite sprite;
        final PixelPalette palette;
        @Nullable
        Page page;
        int u;
        int v;
        /** With the pixels around the sprite */
        int area;
        boolean empty = false;
        boolean used = true;
        int unusedChecks = 0;

        private Entry(@NotNull PixelSprite sprite, @NotNull PixelPalette palette) {
            this.sprite = sprite;
            this.palette = palette;
        }

    }

    static final class Page {

        final PixelTexture texture;
        final int width;
        final int height;
        final PixelAtlasPacker packer;
        /** Also contains the area of variants that got removed */
        long usedArea = 0L;

        private Page(@NotNull PixelTexture texture, int width, int height) {
            this.texture = texture;
            this.width = width;
            this.height = height;
            this.packer = new PixelAtlasPacker(width, height);
        }

    }

}
