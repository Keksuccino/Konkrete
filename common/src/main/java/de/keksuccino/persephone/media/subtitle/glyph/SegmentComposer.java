package de.keksuccino.persephone.media.subtitle.glyph;

import de.keksuccino.persephone.media.subtitle.raster.Blur;
import de.keksuccino.persephone.media.subtitle.raster.Mask;
import de.keksuccino.persephone.media.subtitle.raster.MaskOperations;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Combines the masks of all glyphs of a segment, which is a piece of text that gets drawn at once. Also blurs them together, and makes the shadow. Doing that for every glyph alone would make the places too dark where two of them overlap. Keeps the results.<br><br>
 *
 * Usage: {@link #begin()}, then {@link #add} for every glyph, then {@link #compose}.
 */
public final class SegmentComposer {

    /** The glyphs of a segment all have to be there at the same time. If they need more memory than this, the rest of them is missing. That only happens if many letters are as large as the screen. */
    private static final long MAX_GLYPH_MEMORY = 128L << 20;

    private final MemoryCache<Key, SegmentMasks> cache;
    private final Blur blur = new Blur();
    private final Key probe = new Key();

    /**
     * @param maxSize In bytes.
     */
    public SegmentComposer(long maxSize) {
        this.cache = new MemoryCache<>(maxSize);
    }

    public void nextFrame() {
        this.cache.nextFrame();
    }

    public void clear() {
        this.cache.clear();
    }

    void begin() {
        this.probe.count = 0;
        this.probe.glyphMemory = 0;
    }

    /**
     * Adds a glyph. All positions are pixels of the screen. Null if there is no text or no border.
     */
    void add(@Nullable Mask text, int textX, int textY, @Nullable Mask border, int borderX, int borderY) {
        if (this.probe.glyphMemory < MAX_GLYPH_MEMORY) this.probe.add(text, textX, textY, border, borderX, borderY);
    }

    boolean isEmpty() {
        return this.probe.count == 0;
    }

    /**
     * The position of the segment, which all of its masks are relative to.
     */
    int getX() {
        return this.probe.x;
    }

    int getY() {
        return this.probe.y;
    }

    /**
     * Must only be called if something got added.
     */
    @NotNull
    SegmentMasks compose(@NotNull SegmentFilter filter, @NotNull DrawArea area) {
        Key probe = this.probe;
        probe.finish(filter, area);
        SegmentMasks masks = this.cache.get(probe);
        if (masks == null) {
            masks = this.create(probe);
            this.cache.put(new Key(probe), masks, masks.getMemorySize() + probe.glyphMemory + (probe.count * 24L));
        }
        return masks;
    }

    @NotNull
    private SegmentMasks create(@NotNull Key key) {
        SegmentFilter filter = key.filter;
        boolean blurred = filter.hasBlur();
        // The text only gets blurred if there is no border around it that can be soft
        boolean blursText = blurred && (!filter.hasBorder || filter.box);
        SegmentMasks.Layer text = this.combine(key, key.texts, 0, blursText, filter);
        SegmentMasks.Layer border = this.combine(key, key.borders, 2, blurred, filter);

        SegmentMasks result = new SegmentMasks();
        if (!filter.fillsBorder && !filter.fillsShadow) border = subtract(border, text);
        if (filter.hasShadow) {
            if (filter.hasBorder) {
                result.shadow = shift(border, filter);
            } else if (filter.box) {
                // Without a border there is only a shadow behind the box
                result.shadow = shift(border, filter);
                border = null;
            } else {
                result.shadow = shift(text, filter);
            }
        }
        if (filter.fillsShadow && !filter.fillsBorder) border = subtract(border, text);
        result.text = text;
        result.border = border;
        return result;
    }

    /**
     * Puts the masks of all glyphs into one.
     *
     * @param offset 0 for the positions of the texts, 2 for the ones of the borders.
     */
    @Nullable
    private SegmentMasks.Layer combine(@NotNull Key key, @Nullable Mask @NotNull [] masks, int offset, boolean blurred, @NotNull SegmentFilter filter) {
        int left = Integer.MAX_VALUE;
        int top = Integer.MAX_VALUE;
        int right = Integer.MIN_VALUE;
        int bottom = Integer.MIN_VALUE;
        int count = 0;
        int last = 0;
        for (int i = 0; i < key.count; i++) {
            Mask mask = masks[i];
            if (mask == null) continue;
            int x = key.positions[(i * 4) + offset] + mask.getX();
            int y = key.positions[(i * 4) + offset + 1] + mask.getY();
            left = Math.min(left, x);
            top = Math.min(top, y);
            right = Math.max(right, x + mask.getWidth());
            bottom = Math.max(bottom, y + mask.getHeight());
            count++;
            last = i;
        }
        if (count == 0) return null;
        if ((count == 1) && !blurred) return new SegmentMasks.Layer(masks[last], key.positions[(last * 4) + offset], key.positions[(last * 4) + offset + 1], true);
        DrawArea area = key.area;
        if (area != null) {
            left = Math.max(left, -area.padding() - key.x);
            top = Math.max(top, -area.padding() - key.y);
            right = Math.min(right, (area.width() + area.padding()) - key.x);
            bottom = Math.min(bottom, (area.height() + area.padding()) - key.y);
            if ((left >= right) || (top >= bottom)) return null;
        }

        Mask result = new Mask();
        result.reset(left, top, right - left, bottom - top);
        for (int i = 0; i < key.count; i++) {
            if (masks[i] != null) MaskOperations.add(result, masks[i], key.positions[(i * 4) + offset], key.positions[(i * 4) + offset + 1]);
        }
        if (blurred) {
            this.blur.gaussian(result, filter.getDeviationX(), filter.getDeviationY());
            if (filter.edgeBlur > 0) this.blur.box(result, filter.edgeBlur);
        }
        return new SegmentMasks.Layer(result, 0, 0, false);
    }

    /**
     * Removes the text from the border.
     */
    @Nullable
    private static SegmentMasks.Layer subtract(@Nullable SegmentMasks.Layer border, @Nullable SegmentMasks.Layer text) {
        if ((border == null) || (text == null)) return border;
        Mask result = new Mask();
        result.copyFrom(border.mask());
        // Both have to use the same origin
        result.move(border.x() - text.x(), border.y() - text.y());
        MaskOperations.subtract(result, text.mask());
        return new SegmentMasks.Layer(result, text.x(), text.y(), false);
    }

    /**
     * Makes the shadow out of the thing that throws it.
     */
    @Nullable
    private static SegmentMasks.Layer shift(@Nullable SegmentMasks.Layer source, @NotNull SegmentFilter filter) {
        if (source == null) return null;
        // Rounds down, so the rest is always positive
        int x = source.x() + (filter.shadowX >> 6);
        int y = source.y() + (filter.shadowY >> 6);
        int fractionX = filter.shadowX & 63;
        int fractionY = filter.shadowY & 63;
        if ((fractionX | fractionY) == 0) return new SegmentMasks.Layer(source.mask(), x, y, true);
        Mask result = new Mask();
        result.copyFrom(source.mask());
        MaskOperations.shift(result, fractionX, fractionY);
        return new SegmentMasks.Layer(result, x, y, false);
    }

    /**
     * What the masks of a segment look like. The probe for looking something up gets reused, so nothing has to be created for masks that are there already.
     */
    private static final class Key {

        private int count;
        private Mask[] texts = {};
        private Mask[] borders = {};
        /** X and Y of the text, then X and Y of the border of every glyph. {@link #finish} makes them relative to the smallest position of a text. */
        private int[] positions = {};
        private int x;
        private int y;
        /** Of the masks of the glyphs in bytes. A key keeps them alive. */
        private long glyphMemory;
        private final SegmentFilter filter = new SegmentFilter();
        /** Only if the masks would be too large. Then the position belongs to the look. */
        @Nullable
        private DrawArea area;
        private int hash;

        private Key() {
        }

        private Key(@NotNull Key other) {
            this.count = other.count;
            this.texts = Arrays.copyOf(other.texts, other.count);
            this.borders = Arrays.copyOf(other.borders, other.count);
            this.positions = Arrays.copyOf(other.positions, other.count * 4);
            this.x = other.x;
            this.y = other.y;
            this.filter.copyFrom(other.filter);
            this.area = other.area;
            this.hash = other.hash;
        }

        private void add(@Nullable Mask text, int textX, int textY, @Nullable Mask border, int borderX, int borderY) {
            if (this.count == this.texts.length) {
                int size = Math.max(16, this.count * 2);
                this.texts = Arrays.copyOf(this.texts, size);
                this.borders = Arrays.copyOf(this.borders, size);
                this.positions = Arrays.copyOf(this.positions, size * 4);
            }
            int position = this.count * 4;
            this.texts[this.count] = text;
            this.borders[this.count] = border;
            this.positions[position] = textX;
            this.positions[position + 1] = textY;
            this.positions[position + 2] = borderX;
            this.positions[position + 3] = borderY;
            this.x = (this.count == 0) ? textX : Math.min(this.x, textX);
            this.y = (this.count == 0) ? textY : Math.min(this.y, textY);
            this.count++;
            this.glyphMemory += ((text != null) ? text.getMemorySize() : 0) + ((border != null) ? border.getMemorySize() : 0);
        }

        private void finish(@NotNull SegmentFilter filter, @NotNull DrawArea area) {
            this.filter.copyFrom(filter);
            int hash = filter.hash();
            long left = Long.MAX_VALUE;
            long top = Long.MAX_VALUE;
            long right = Long.MIN_VALUE;
            long bottom = Long.MIN_VALUE;
            for (int i = 0; i < (this.count * 4); i += 2) {
                this.positions[i] -= this.x;
                this.positions[i + 1] -= this.y;
                Mask mask = ((i & 2) == 0) ? this.texts[i >> 2] : this.borders[i >> 2];
                // Positions of masks that aren't there must not matter
                if (mask == null) {
                    this.positions[i] = 0;
                    this.positions[i + 1] = 0;
                    continue;
                }
                hash = (((((hash * 31) + mask.hashCode()) * 31) + this.positions[i]) * 31) + this.positions[i + 1];
                left = Math.min(left, (long) this.positions[i] + mask.getX());
                top = Math.min(top, (long) this.positions[i + 1] + mask.getY());
                right = Math.max(right, (long) this.positions[i] + mask.getX() + mask.getWidth());
                bottom = Math.max(bottom, (long) this.positions[i + 1] + mask.getY() + mask.getHeight());
            }
            this.area = area.isTooLarge(right - left, bottom - top) ? area : null;
            if (this.area != null) hash = (((hash * 31) + this.x) * 31) + this.y;
            this.hash = hash;
        }

        @Override
        public boolean equals(Object object) {
            if (!(object instanceof Key other) || (this.hash != other.hash) || (this.count != other.count) || !this.filter.isSame(other.filter)) return false;
            for (int i = 0; i < this.count; i++) {
                if ((this.texts[i] != other.texts[i]) || (this.borders[i] != other.borders[i])) return false;
            }
            if (!Arrays.equals(this.positions, 0, this.count * 4, other.positions, 0, this.count * 4)) return false;
            if (this.area == null) return other.area == null;
            return this.area.equals(other.area) && (this.x == other.x) && (this.y == other.y);
        }

        @Override
        public int hashCode() {
            return this.hash;
        }

    }

}
