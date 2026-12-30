package de.keksuccino.persephone.media.subtitle.glyph;

import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.jetbrains.annotations.NotNull;

/**
 * An outline that never changes, with its box. The same object stands for the same shape in all caches.<br><br>
 *
 * The box and everything that gets calculated with it are 1/64 pixels at a fixed size: for glyphs, the one of {@link de.keksuccino.persephone.media.subtitle.font.OpenTypeFont#scale(int)}, and for drawings, one pixel is one unit of
 * the drawing.
 */
public final class ShapeOutline {

    public final Outline outline;
    /** How many 1/64 pixels one unit of the outline has. */
    public final double unit;
    /** The box around all control points, in whole numbers. {@link MaskTransform} rounds positions with it, so even a tiny difference can move a text by 1/8 pixel. */
    public final double left;
    public final double top;
    public final double right;
    public final double bottom;

    public ShapeOutline(@NotNull Outline outline, double unit) {
        float[] bounds = new float[4];
        outline.getBounds(bounds);
        this.outline = outline;
        this.unit = unit;
        this.left = Math.rint(bounds[0] * unit);
        this.top = Math.rint(bounds[1] * unit);
        this.right = Math.rint(bounds[2] * unit);
        this.bottom = Math.rint(bounds[3] * unit);
    }

    public int getMemorySize() {
        return this.outline.getMemorySize();
    }

}
