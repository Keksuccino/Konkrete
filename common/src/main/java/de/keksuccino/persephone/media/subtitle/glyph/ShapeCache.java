package de.keksuccino.persephone.media.subtitle.glyph;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.font.SelectedFont;
import de.keksuccino.persephone.media.subtitle.raster.Outline;
import de.keksuccino.persephone.media.subtitle.raster.OutlineStroker;
import org.jetbrains.annotations.NotNull;

/**
 * Makes the outlines of glyphs, drawings and their borders, and keeps them. They don't depend on the size of the text or the screen.
 */
public final class ShapeCache {

    private static final long MAX_SIZE = 16L << 20;
    /** One unit of a drawing in the units of {@link ShapeOutline}. */
    private static final double DRAWING_UNIT = 64.0;
    /** How exact borders are, in the units of the outline that gets enlarged for it, see {@link Border}. */
    public static final int BORDER_PRECISION = 16;
    /** Added before rounding to the nearest whole number to get the next lower one. All coordinates are whole numbers before they get shrunk by a power of 2, so nothing else can be in the small gap. */
    private static final double ROUND_DOWN = -0.499;

    private final MemoryCache<Object, ShapeOutline> shapes = new MemoryCache<>(MAX_SIZE);
    private final OutlineStroker stroker = new OutlineStroker();
    private final Outline enlarged = new Outline();
    /** The box that border style 3 of ASS draws behind every glyph. One pixel large, everything else is a matter of its scale. */
    private final ShapeOutline box;

    public ShapeCache() {
        Outline outline = new Outline();
        outline.addRectangle(0.0F, 0.0F, 64.0F, 64.0F);
        this.box = new ShapeOutline(outline, 1.0);
    }

    public void nextFrame() {
        this.shapes.nextFrame();
    }

    public void clear() {
        this.shapes.clear();
    }

    @NotNull
    public ShapeOutline getBox() {
        return this.box;
    }

    /**
     * @param rotated If the glyph lies on its side for vertical text.
     */
    @NotNull
    public ShapeOutline getGlyph(@NotNull SelectedFont font, int glyph, boolean rotated, boolean underline, boolean strikeout) {
        GlyphKey key = new GlyphKey(font, glyph, rotated, underline, strikeout);
        ShapeOutline shape = this.shapes.get(key);
        if (shape == null) {
            shape = new ShapeOutline(makeGlyph(key), 1.0);
            this.shapes.put(key, shape, shape.getMemorySize());
        }
        return shape;
    }

    @NotNull
    private static Outline makeGlyph(@NotNull GlyphKey key) {
        OpenTypeFont font = key.font.font();
        Outline outline = new Outline();
        font.getOutline(key.glyph, outline);
        double scale = getScale(font);
        outline.transform(scale, 0.0, 0.0, 0.0, scale, 0.0);
        outline.round();
        // A fake italic moves everything above the baseline to the right, which has a negative Y
        if (key.font.fakeItalic()) {
            outline.transform(1.0, -key.font.getShear(), 0.0, 0.0, 1.0, 0.0);
            outline.round();
        }
        if (key.font.fakeBold()) outline.embolden((int) (font.getUnitsPerEm() * scale) / 64);
        boolean clockwise = outline.isClockwise();
        int advance = (int) Math.rint((key.rotated ? font.getVerticalAdvance(key.glyph) : font.getAdvance(key.glyph)) * scale);
        if (key.rotated) {
            double descent = Math.rint(font.getTypoDescender() * scale);
            outline.transform(0.0, 1.0, advance + descent, -1.0, 0.0, -descent);
        }
        if (key.underline) addLine(outline, font.getUnderlinePosition() * scale, font.getUnderlineThickness() * scale, advance, clockwise);
        if (key.strikeout) addLine(outline, font.getStrikeoutPosition() * scale, font.getStrikeoutThickness() * scale, advance, clockwise);
        return outline;
    }

    /**
     * From units of a font to the units of {@link ShapeOutline}. It only has 16 bits behind the point. That's not enough to see a difference in a letter, but the box of a glyph can become one unit larger by it, and that decides about
     * which 1/8 pixel a complete line gets rounded to.
     */
    public static double getScale(@NotNull OpenTypeFont font) {
        return Math.rint((256.0 * 64.0 * 65536.0) / font.getLineHeight()) / 65536.0;
    }

    /**
     * Adds a line with the length of the glyph. It must have the same direction as the outside contours of the glyph, otherwise both would cut holes into each other.
     *
     * @param position Of its middle above the baseline.
     * @param thickness 0 if the font has no such line.
     */
    private static void addLine(@NotNull Outline outline, double position, double thickness, int advance, boolean clockwise) {
        // Whole numbers like all other coordinates of a glyph
        int height = (int) Math.rint(thickness);
        int top = -(int) Math.rint(position) - (height >> 1);
        int bottom = top + height;
        if ((advance > 0) && (height > 0)) outline.addRectangle(0.0F, clockwise ? top : bottom, advance, clockwise ? bottom : top);
    }

    /**
     * For drawings and the shapes of clips.
     *
     * @param key Stands for the outline. The same key always gives the same shape.
     * @param outline In pixels. Nobody is allowed to change it afterwards.
     */
    @NotNull
    public ShapeOutline getDrawing(@NotNull Object key, @NotNull Outline outline) {
        ShapeOutline shape = this.shapes.get(key);
        if (shape == null) {
            shape = new ShapeOutline(outline, DRAWING_UNIT);
            this.shapes.put(key, shape, shape.getMemorySize());
        }
        return shape;
    }

    /**
     * Makes the outline of a shape together with its border, enlarged like {@link Border} says.
     */
    @NotNull
    public ShapeOutline getBorder(@NotNull Border border) {
        ShapeOutline shape = this.shapes.get(border);
        if (shape == null) {
            double unit = border.shape().unit;
            this.enlarged.clear();
            this.enlarged.add(border.shape().outline, Math.scalb(unit, border.enlargementX()), 0.0, ROUND_DOWN, 0.0, Math.scalb(unit, border.enlargementY()), ROUND_DOWN);
            this.enlarged.round();
            Outline outline = new Outline();
            this.stroker.stroke(this.enlarged, border.radiusX() * BORDER_PRECISION, border.radiusY() * BORDER_PRECISION, BORDER_PRECISION, outline);
            shape = new ShapeOutline(outline, 1.0);
            this.shapes.put(border, shape, shape.getMemorySize());
        }
        return shape;
    }

    /**
     * A border around a shape. How exact it has to be depends on how large it gets drawn, so the shape first gets enlarged so much that a fixed precision is always enough.
     *
     * @param enlargementX The shape gets enlarged by {@code 2 ^ enlargementX}. Negative if it gets smaller.
     * @param radiusX In steps of {@link #BORDER_PRECISION}, in the units of the enlarged shape.
     */
    public record Border(@NotNull ShapeOutline shape, int enlargementX, int enlargementY, int radiusX, int radiusY) {
    }

    private record GlyphKey(@NotNull SelectedFont font, int glyph, boolean rotated, boolean underline, boolean strikeout) {
    }

}
