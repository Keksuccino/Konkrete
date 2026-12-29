package de.keksuccino.persephone.rendering.font.color;

import org.jetbrains.annotations.NotNull;

/**
 * A part of the picture of a colored glyph. The parts form a tree. All transformations of the font are already applied, so everything is in the coordinates of the glyph.
 */
sealed interface ColorPaint {

    ColorPaint NOTHING = new Layers(new ColorPaint[0], Area.EMPTY);

    /**
     * Everything outside of this area is transparent.
     */
    @NotNull
    Area area();

    /**
     * A color or gradient that covers everything.
     */
    record Fill(@NotNull ColorBrush brush) implements ColorPaint {

        @Override
        @NotNull
        public Area area() {
            return Area.EVERYWHERE;
        }

    }

    /**
     * Only shows what is inside of a shape. Nearly all parts of emojis are a shape with a {@link Fill}.
     */
    record Clip(@NotNull ColorShape shape, @NotNull ColorPaint content, @NotNull Area area) implements ColorPaint {
    }

    /**
     * Several parts on top of each other, starting with the lowest one.
     */
    record Layers(@NotNull ColorPaint @NotNull [] layers, @NotNull Area area) implements ColorPaint {
    }

    /**
     * Two parts that get combined in a special way.
     */
    record Composite(@NotNull ColorPaint source, @NotNull BlendMode mode, @NotNull ColorPaint backdrop, @NotNull Area area) implements ColorPaint {
    }

}
