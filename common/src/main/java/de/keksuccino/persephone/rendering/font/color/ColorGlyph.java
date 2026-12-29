package de.keksuccino.persephone.rendering.font.color;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * The picture of a glyph that consists of colored shapes, so {@link ColorPainter} can draw it at every size.
 */
@ApiStatus.Internal
public final class ColorGlyph {

    private final ColorPaint paint;
    private final int memorySize;

    ColorGlyph(@NotNull ColorPaint paint, int memorySize) {
        this.paint = paint;
        this.memorySize = memorySize;
    }

    @NotNull
    ColorPaint paint() {
        return this.paint;
    }

    /** The left edge of the picture, in the units of the font. */
    public float left() {
        return this.paint.area().left();
    }

    /** The bottom edge of the picture, in the units of the font and relative to the baseline. It's negative if it's below the baseline. */
    public float bottom() {
        return this.paint.area().bottom();
    }

    public float right() {
        return this.paint.area().right();
    }

    public float top() {
        return this.paint.area().top();
    }

    /**
     * About how many bytes of memory the glyph needs, for caches. Most emojis have less than 20 KB, but detailed flags can have 1 MB.
     */
    public int memorySize() {
        return this.memorySize;
    }

}
