package de.keksuccino.persephone.media.subtitle.vtt.paint;

import de.keksuccino.persephone.media.subtitle.glyph.DrawArea;
import de.keksuccino.persephone.media.subtitle.glyph.SegmentFilter;
import de.keksuccino.persephone.media.subtitle.glyph.SegmentMasks;
import de.keksuccino.persephone.media.subtitle.glyph.ShapeCache;
import de.keksuccino.persephone.media.subtitle.glyph.ShapeOutline;
import de.keksuccino.persephone.media.subtitle.glyph.ShapePainter;
import de.keksuccino.persephone.media.subtitle.raster.Outline;
import de.keksuccino.persephone.media.subtitle.vtt.css.LineStyle;
import de.keksuccino.persephone.media.subtitle.vtt.css.TextShadow;
import de.keksuccino.persephone.media.subtitle.vtt.layout.ElementFont;
import de.keksuccino.persephone.media.subtitle.vtt.layout.LineBox;
import de.keksuccino.persephone.media.subtitle.vtt.layout.TextFragment;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * Makes the masks for the text of a cue and for the lines below it, and for their shadows.
 */
final class MaskPainter {

    /** Shadows can't get softer than this. It's the radius of the blur in pixels, and the blur would need too much time otherwise. */
    private static final double MAX_BLUR = 512.0;
    /** Four curves that are as close to a circle as possible have their control points at this part of the radius. */
    private static final double CIRCLE = (4.0 / 3.0) * (Math.sqrt(2.0) - 1.0);
    /** How many straight lines one wave consists of. */
    private static final int WAVE_STEPS = 24;

    private final ShapeCache shapes;
    private final ShapePainter painter;
    private final SegmentFilter filter = new SegmentFilter();
    private final double[] matrix = new double[9];
    private CuePlace place;
    private CuePicture picture;
    private int width;
    private int height;
    /** The area for everything without a shadow. */
    private DrawArea area;
    private int movement;

    MaskPainter(@NotNull ShapeCache shapes, @NotNull ShapePainter painter) {
        this.shapes = shapes;
        this.painter = painter;
    }

    /**
     * Starts with a new cue.
     *
     * @param width The size of the canvas in pixels.
     * @param movement How many pixels the picture can move later, so more than the canvas has to get drawn.
     */
    void begin(@NotNull CuePlace place, @NotNull CuePicture picture, int width, int height, int movement) {
        this.place = place;
        this.picture = picture;
        this.width = width;
        this.height = height;
        this.movement = movement;
        this.area = DrawArea.of(width, height, movement);
    }

    @NotNull
    DrawArea getArea() {
        return this.area;
    }

    /**
     * Makes the masks for a text without its shadow.
     *
     * @param border Width of a line around the letters in pixels. 0 for none.
     * @param opaque If the text covers everything behind it. Otherwise, the border must not be there, because it would shine through.
     * @return NULL if nothing is visible.
     */
    @Nullable
    PlacedMasks paintText(@NotNull TextFragment fragment, double border, boolean opaque) {
        this.setFilter(border > 0.0, opaque);
        return this.paint(fragment, border, this.area);
    }

    /**
     * Makes the shadow of a text, which is {@link SegmentMasks#shadow} of the result.
     *
     * @return NULL if nothing is visible.
     */
    @Nullable
    PlacedMasks paintShadow(@NotNull TextFragment fragment, double border, @NotNull TextShadow shadow) {
        DrawArea area = this.setShadow(shadow, border > 0.0);
        return (area == null) ? null : this.paint(fragment, border, area);
    }

    private void setFilter(boolean hasBorder, boolean opaque) {
        this.filter.hasBorder = hasBorder;
        this.filter.fillsBorder = opaque;
        this.filter.hasShadow = false;
        this.filter.fillsShadow = false;
        this.filter.setBlur(0.0, 0.0);
        this.filter.setShadow(0.0, 0.0, 0.0, 0.0);
    }

    /**
     * @return The area where something has an influence on the canvas. NULL if the shadow is too far away to be visible.
     */
    @Nullable
    private DrawArea setShadow(@NotNull TextShadow shadow, boolean hasBorder) {
        if ((Math.abs(shadow.x()) > (2.0 * this.width)) || (Math.abs(shadow.y()) > (2.0 * this.height))) return null;
        double deviation = Math.min(shadow.blur(), MAX_BLUR) / 2.0;
        this.filter.hasBorder = hasBorder;
        this.filter.fillsBorder = true;
        this.filter.hasShadow = true;
        this.filter.fillsShadow = true;
        this.filter.setBlur(deviation, deviation);
        this.filter.setShadow(shadow.x(), shadow.y(), deviation, deviation);
        return DrawArea.of(this.width, this.height, this.movement + this.filter.getReach());
    }

    @Nullable
    private PlacedMasks paint(@NotNull TextFragment fragment, double border, @NotNull DrawArea area) {
        if (this.picture.isTooLarge()) return null;
        double scale = ElementFont.getScale(fragment.font().font(), fragment.size());
        this.painter.begin();
        for (int i = 0; i < fragment.glyphs().length; i++) {
            ShapeOutline shape = this.shapes.getGlyph(fragment.font(), fragment.glyphs()[i], false, false, false);
            double across = fragment.upright() ? (fragment.baseline() - fragment.y()[i]) : (fragment.baseline() + fragment.y()[i]);
            this.place.setMatrix(fragment.line(), fragment.x()[i], across, !fragment.upright(), scale * fragment.scaleX(), scale, this.matrix);
            this.add(shape, border / (scale * fragment.scaleX()), border / scale, area);
        }
        return this.finish(area);
    }

    private void add(@NotNull ShapeOutline shape, double borderX, double borderY, @NotNull DrawArea area) {
        if (borderX > 0.0) {
            this.painter.addWithBorder(shape, this.matrix, borderX, borderY, area);
        } else {
            this.painter.add(shape, this.matrix, area);
        }
    }

    @Nullable
    private PlacedMasks finish(@NotNull DrawArea area) {
        SegmentMasks masks = this.painter.finish(this.filter, area);
        return ((masks == null) || !this.picture.addMasks(masks)) ? null : new PlacedMasks(masks, this.painter.getX(), this.painter.getY());
    }

    /**
     * Makes the mask for a line with a certain style.
     *
     * @param parts The start and the end of every part of the line, along the line of text and in pixels.
     * @param top The top edge of the line, relative to the one of the line of text.
     * @param shadow NULL for the line itself, which is {@link SegmentMasks#text} of the result or {@link SegmentMasks#border} for waves. Otherwise it's {@link SegmentMasks#shadow}.
     */
    @Nullable
    PlacedMasks paintLine(@NotNull LineBox line, @NotNull List<double[]> parts, double top, double thickness, @NotNull LineStyle style, @Nullable TextShadow shadow) {
        boolean wavy = style == LineStyle.WAVY;
        DrawArea area = this.area;
        if (shadow != null) {
            area = this.setShadow(shadow, wavy);
        } else {
            this.setFilter(wavy, true);
        }
        if ((area == null) || this.picture.isTooLarge()) return null;
        ShapeOutline shape = switch (style) {
            case DOTTED -> this.getDot();
            default -> this.shapes.getBox();
        };
        this.painter.begin();
        for (double[] part : parts) {
            if (wavy) shape = this.getWave(thickness, part[1] - part[0]);
            double scale = wavy ? (1.0 / 64.0) : ((part[1] - part[0]) / 64.0);
            this.place.setMatrix(line, part[0], top, true, scale, wavy ? scale : (thickness / 64.0), this.matrix);
            this.add(shape, wavy ? (thickness * 32.0) : 0.0, thickness * 32.0, area);
        }
        return this.finish(area);
    }

    /**
     * A circle with a diameter of 1 pixel, starting at the origin.
     */
    @NotNull
    private ShapeOutline getDot() {
        Outline outline = new Outline();
        float control = (float) ((1.0 - CIRCLE) / 2.0);
        float end = 1.0F - control;
        outline.moveTo(0.5F, 0.0F);
        outline.cubicTo(end, 0.0F, 1.0F, control, 1.0F, 0.5F);
        outline.cubicTo(1.0F, end, end, 1.0F, 0.5F, 1.0F);
        outline.cubicTo(control, 1.0F, 0.0F, end, 0.0F, 0.5F);
        outline.cubicTo(0.0F, control, control, 0.0F, 0.5F, 0.0F);
        return this.shapes.getDrawing("dot", outline);
    }

    /**
     * How long one wave is, for a line with a certain thickness in pixels.
     */
    static double getWaveLength(double thickness) {
        return (4.0 * thickness) + 2.0;
    }

    /**
     * One wave with a thickness of 0, which only becomes visible by its border. It goes down first, and is as high above its start as it's below it.
     *
     * @param length Less than {@link #getWaveLength(double)} if the end of the wave is missing.
     */
    @NotNull
    private ShapeOutline getWave(double thickness, double length) {
        Outline outline = new Outline();
        double part = length / getWaveLength(thickness);
        outline.moveTo(0.0F, 0.0F);
        for (int i = 1; i < (WAVE_STEPS * 2); i++) {
            // Goes to the end and back to the start
            double position = (double) Math.min(i, (WAVE_STEPS * 2) - i) / WAVE_STEPS;
            outline.lineTo((float) (position * length), (float) (Math.sin(position * part * 2.0 * Math.PI) * thickness * 0.8));
        }
        return this.shapes.getDrawing(new Wave(thickness, length), outline);
    }

    /**
     * Stands for the shape of a wave in the {@link ShapeCache}.
     */
    private record Wave(double thickness, double length) {
    }

}
