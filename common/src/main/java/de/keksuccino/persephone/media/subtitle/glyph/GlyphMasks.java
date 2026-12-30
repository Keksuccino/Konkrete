package de.keksuccino.persephone.media.subtitle.glyph;

import de.keksuccino.persephone.media.subtitle.raster.Mask;
import de.keksuccino.persephone.media.subtitle.raster.Outline;
import de.keksuccino.persephone.media.subtitle.raster.Rasterizer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Draws single shapes into masks and keeps them, so the same letter with the same size only gets drawn once.
 */
public final class GlyphMasks {

    /** Stands for shapes that are too large to get drawn completely. Their masks depend on the position. */
    private static final Mask TOO_LARGE = new Mask();
    /** For shapes outside of the screen. Doesn't get kept, because the same shape can be visible at another place. */
    private static final Mask OUTSIDE = new Mask();
    private static final int NO_LIMIT = 1 << 24;

    private final MemoryCache<Key, Mask> masks;
    private final Rasterizer rasterizer = new Rasterizer();
    private final Outline transformed = new Outline();
    private final double[] matrix = new double[9];
    private final float[] bounds = new float[4];
    private final Key probe = new Key();

    /**
     * @param maxSize In bytes.
     */
    public GlyphMasks(long maxSize) {
        this.masks = new MemoryCache<>(maxSize);
    }

    public void nextFrame() {
        this.masks.nextFrame();
    }

    public void clear() {
        this.masks.clear();
    }

    /**
     * @param transform The whole pixels of its position aren't part of the mask, the caller has to add them.
     * @return Null if nothing is visible. It must not be changed.
     */
    @Nullable
    public Mask get(@NotNull ShapeOutline shape, @NotNull MaskTransform transform, @NotNull DrawArea area) {
        Key probe = this.probe;
        probe.set(shape, transform, null);
        Mask mask = this.masks.get(probe);
        if (mask == null) mask = this.draw(probe, transform.pixelX, transform.pixelY, area);
        if (mask == TOO_LARGE) {
            probe.set(shape, transform, area);
            mask = this.masks.get(probe);
            if (mask == null) mask = this.draw(probe, transform.pixelX, transform.pixelY, area);
        }
        return mask.isEmpty() ? null : mask;
    }

    @NotNull
    private Mask draw(@NotNull Key key, int pixelX, int pixelY, @NotNull DrawArea area) {
        ShapeOutline shape = key.shape;
        MaskTransform transform = key.transform;
        double[] matrix = this.matrix;
        transform.restore(shape, matrix);
        // From 1/64 pixels to pixels, and from units of the outline to the ones of the matrix
        for (int i = 0; i < 6; i++) matrix[i] /= 64.0;
        for (int i = 0; i < 9; i += 3) {
            matrix[i] *= shape.unit;
            matrix[i + 1] *= shape.unit;
        }
        Outline outline = this.transformed;
        outline.clear();
        if (transform.hasPerspective()) {
            outline.add(shape.outline);
            outline.transformPerspective(matrix);
        } else {
            // The depth is always 1
            outline.add(shape.outline, matrix[0], matrix[1], matrix[2], matrix[3], matrix[4], matrix[5]);
        }

        Mask mask = new Mask();
        if (key.area != null) {
            int left = -area.padding() - pixelX;
            int top = -area.padding() - pixelY;
            this.rasterizer.fill(outline, left, top, left + area.width() + (2 * area.padding()), top + area.height() + (2 * area.padding()), mask);
        } else if (outline.getBounds(this.bounds)) {
            if (area.isOutside(this.bounds[0] + pixelX, this.bounds[1] + pixelY, this.bounds[2] + pixelX, this.bounds[3] + pixelY)) return OUTSIDE;
            if (area.isTooLarge(this.bounds[2] - this.bounds[0], this.bounds[3] - this.bounds[1])) {
                mask = TOO_LARGE;
            } else {
                this.rasterizer.fill(outline, -NO_LIMIT, -NO_LIMIT, NO_LIMIT, NO_LIMIT, mask);
            }
        }
        this.masks.put(new Key(key), mask, (mask == TOO_LARGE) ? 0 : mask.getMemorySize());
        return mask;
    }

    /**
     * What a mask looks like. The probe for looking something up gets reused, so nothing has to be created for masks that are there already.
     */
    private static final class Key {

        private ShapeOutline shape;
        private final MaskTransform transform = new MaskTransform();
        /** Only for masks that are too large. Then the position belongs to the look. */
        @Nullable
        private DrawArea area;
        private int hash;

        private Key() {
        }

        private Key(@NotNull Key other) {
            this.set(other.shape, other.transform, other.area);
        }

        private void set(@NotNull ShapeOutline shape, @NotNull MaskTransform transform, @Nullable DrawArea area) {
            this.shape = shape;
            this.area = area;
            this.transform.copyLook(transform);
            this.transform.pixelX = (area != null) ? transform.pixelX : 0;
            this.transform.pixelY = (area != null) ? transform.pixelY : 0;
            int hash = (shape.hashCode() * 31) + transform.lookHash();
            if (area != null) hash = (((hash * 31) + transform.pixelX) * 31) + transform.pixelY;
            this.hash = hash;
        }

        @Override
        public boolean equals(Object object) {
            if (!(object instanceof Key other) || (this.shape != other.shape) || !this.transform.looksLike(other.transform)) return false;
            if (this.area == null) return other.area == null;
            return this.area.equals(other.area) && (this.transform.pixelX == other.transform.pixelX) && (this.transform.pixelY == other.transform.pixelY);
        }

        @Override
        public int hashCode() {
            return this.hash;
        }

    }

}
