package de.keksuccino.persephone.media.subtitle.pgs;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * What a decoder has to remember. An epoch is a part of the track in which display sets can use the images and colors of the ones before them. This class goes through them in their order and keeps the latest version of
 * everything. Images stay compressed here.
 */
final class Epoch {

    private static final int PALETTE_HEAD_SIZE = 2;
    private static final int PALETTE_ENTRY_SIZE = 5;

    @Nullable
    private Composition composition;
    private final Map<Integer, GraphicsObject> objects = new HashMap<>();
    /** See {@link #getPalette()}. NULL for the ones that don't exist. */
    private final int[][] palettes = new int[256][];

    /**
     * Forgets everything. Has to be called before the first display set of another epoch.
     */
    void clear() {
        this.composition = null;
        this.objects.clear();
        Arrays.fill(this.palettes, null);
    }

    /**
     * Applies the next display set.
     *
     * @param data Must not change anymore, because images don't get copied out of it.
     */
    void apply(byte @NotNull [] data) {
        SegmentReader segment = new SegmentReader(data, 0, data.length);
        while (segment.next()) {
            switch (segment.type) {
                case SegmentReader.COMPOSITION -> this.composition = Composition.read(segment);
                case SegmentReader.PALETTE -> this.applyPalette(segment);
                case SegmentReader.OBJECT -> this.applyObject(segment);
                default -> {}
            }
        }
    }

    /**
     * Every entry has 5 bytes: its number, Y, Cr, Cb and alpha. Entries that the segment doesn't have keep their old color.
     */
    private void applyPalette(SegmentReader segment) {
        if (segment.size() < PALETTE_HEAD_SIZE) return;
        int id = segment.readByte(0);
        int[] palette = this.palettes[id];
        if (palette == null) {
            palette = new int[256];
            this.palettes[id] = palette;
        }
        for (int entry = PALETTE_HEAD_SIZE; entry + PALETTE_ENTRY_SIZE <= segment.size(); entry += PALETTE_ENTRY_SIZE) {
            palette[segment.readByte(entry)] = (segment.readShort(entry + 1) << 16) | segment.readShort(entry + 3);
        }
    }

    private void applyObject(SegmentReader segment) {
        if (GraphicsObject.isStart(segment)) {
            this.objects.put(segment.readShort(0), GraphicsObject.start(segment));
        } else if (segment.size() >= 2) {
            this.objects.computeIfPresent(segment.readShort(0), (id, object) -> object.append(segment));
        }
    }

    /**
     * If everything exists that the current composition needs.
     */
    boolean isComplete() {
        if (this.composition == null || this.composition.elements().isEmpty()) return true;
        if (this.getPalette() == null) return false;
        for (Composition.Element element : this.composition.elements()) {
            if (!this.objects.containsKey(element.object())) return false;
        }
        return true;
    }

    @Nullable
    Composition getComposition() {
        return this.composition;
    }

    @Nullable
    GraphicsObject getObject(int id) {
        return this.objects.get(id);
    }

    /**
     * Returns the 256 colors of the current composition, or NULL if they are missing. The highest byte is Y, then Cr, Cb and alpha. Colors that nobody defined are 0, which is transparent.
     */
    int @Nullable [] getPalette() {
        return (this.composition != null) ? this.palettes[this.composition.palette()] : null;
    }

}
