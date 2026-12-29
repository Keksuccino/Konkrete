package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import org.jetbrains.annotations.NotNull;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * What has to change in the texture with the subtitles from one moment to the next: only the parts that really look different, because most of the texture is empty and most subtitles don't move.
 *
 * @param complete If the texture has to be empty before this, because nothing of its old content fits anymore.
 * @param regions The parts that get replaced. They never overlap, because the order in which a GPU copies them isn't defined.
 * @param images Where there is something visible afterwards.
 */
record SubtitleUpdate(@NotNull SubtitleCanvas canvas, boolean complete, @NotNull List<Region> regions, @NotNull List<Region> images) {

    /**
     * @param oldImages What the texture shows before.
     * @param complete If the canvas is another one, so the old images don't matter.
     */
    @NotNull
    static SubtitleUpdate create(@NotNull SubtitleCanvas canvas, boolean complete, @NotNull List<SubtitleImage> oldImages, @NotNull List<SubtitleImage> newImages) {
        List<Region> regions = new ArrayList<>();
        for (SubtitleImage image : newImages) {
            if (complete || !contains(oldImages, image)) addRegion(regions, Region.of(image));
        }
        if (!complete) {
            for (SubtitleImage image : oldImages) {
                if (!contains(newImages, image)) addRegion(regions, Region.of(image));
            }
        }
        return new SubtitleUpdate(canvas, complete, regions, newImages.stream().map(Region::of).toList());
    }

    /**
     * Compares the objects and not their pixels, see {@link de.keksuccino.persephone.media.subtitle.SubtitleRenderer#render(long, SubtitleCanvas)}.
     */
    private static boolean contains(@NotNull List<SubtitleImage> images, @NotNull SubtitleImage image) {
        for (SubtitleImage other : images) {
            if (other == image) return true;
        }
        return false;
    }

    /**
     * Regions that overlap get merged. The merged one can touch others that were fine before.
     */
    private static void addRegion(@NotNull List<Region> regions, @NotNull Region region) {
        for (int i = 0; i < regions.size(); i++) {
            if (!regions.get(i).overlaps(region)) continue;
            region = region.merge(regions.remove(i));
            i = -1;
        }
        regions.add(region);
    }

    boolean isEmpty() {
        return !this.complete && this.regions.isEmpty();
    }

    /**
     * The number of pixels of all regions.
     */
    int getSize() {
        int size = 0;
        for (Region region : this.regions) size += region.width * region.height;
        return size;
    }

    /**
     * Writes the new pixels of all regions behind each other, row by row and without gaps.
     *
     * @param newImages The same ones that the update got created with.
     */
    void write(@NotNull List<SubtitleImage> newImages, @NotNull IntBuffer target) {
        int start = 0;
        for (Region region : this.regions) {
            boolean covered = false;
            for (SubtitleImage image : newImages) covered |= region.equals(Region.of(image));
            // Video memory can be slow for the CPU, so nothing gets written twice if possible
            if (!covered) clear(target, start, region.width * region.height);
            for (SubtitleImage image : newImages) write(image, region, target, start);
            start += region.width * region.height;
        }
    }

    private static void write(@NotNull SubtitleImage image, @NotNull Region region, @NotNull IntBuffer target, int start) {
        int left = Math.max(image.x(), region.x);
        int top = Math.max(image.y(), region.y);
        int width = Math.min(image.x() + image.width(), region.x + region.width) - left;
        int bottom = Math.min(image.y() + image.height(), region.y + region.height);
        if (width <= 0) return;
        for (int y = top; y < bottom; y++) {
            target.put(start + ((y - region.y) * region.width) + (left - region.x), image.pixels(), ((y - image.y()) * image.width()) + (left - image.x()), width);
        }
    }

    private static void clear(@NotNull IntBuffer target, int start, int size) {
        for (int i = start; i < (start + size); i++) target.put(i, 0);
    }

    record Region(int x, int y, int width, int height) {

        @NotNull
        static Region of(@NotNull SubtitleImage image) {
            return new Region(image.x(), image.y(), image.width(), image.height());
        }

        boolean overlaps(@NotNull Region other) {
            return (this.x < (other.x + other.width)) && (other.x < (this.x + this.width)) && (this.y < (other.y + other.height)) && (other.y < (this.y + this.height));
        }

        @NotNull
        Region merge(@NotNull Region other) {
            int left = Math.min(this.x, other.x);
            int top = Math.min(this.y, other.y);
            int right = Math.max(this.x + this.width, other.x + other.width);
            int bottom = Math.max(this.y + this.height, other.y + other.height);
            return new Region(left, top, right - left, bottom - top);
        }

    }

}
