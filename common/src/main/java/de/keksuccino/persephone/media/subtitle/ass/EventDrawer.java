package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.glyph.DrawArea;
import de.keksuccino.persephone.media.subtitle.glyph.GlyphMasks;
import de.keksuccino.persephone.media.subtitle.glyph.MaskTransform;
import de.keksuccino.persephone.media.subtitle.glyph.SegmentMasks;
import de.keksuccino.persephone.media.subtitle.glyph.ShapeCache;
import de.keksuccino.persephone.media.subtitle.glyph.ShapeOutline;
import de.keksuccino.persephone.media.subtitle.raster.Canvas;
import de.keksuccino.persephone.media.subtitle.raster.Mask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Draws finished events on the canvas, with their clips.
 */
final class EventDrawer {

    private static final int NO_COLUMN = 1 << 28;

    private final EventRenderer renderer;
    private final ShapeCache shapes;
    private final GlyphMasks glyphMasks;
    private final Canvas canvas;
    private final MaskTransform clipTransform = new MaskTransform();
    private final double[] clipMatrix = new double[9];
    /** Left, top, right and bottom of the rectangles where the event is visible. Up to four, around the inverse clip. */
    private final int[] visible = new int[16];
    private int visibleCount;

    EventDrawer(@NotNull EventRenderer renderer, @NotNull ShapeCache shapes, @NotNull GlyphMasks glyphMasks, @NotNull Canvas canvas) {
        this.renderer = renderer;
        this.shapes = shapes;
        this.glyphMasks = glyphMasks;
        this.canvas = canvas;
    }

    /**
     * Draws all shadows, then all borders, then all texts, so nothing covers the text next to it.
     */
    void draw(@NotNull VisibleEvent event, @NotNull ScreenGeometry geometry) {
        this.canvas.clearClip();
        // The clips of the script don't count for it
        if (event.state.lastLook.borderStyle == EventRenderer.BOX_BEHIND_LINES) this.drawBox(event, geometry);
        this.findVisibleArea(event, geometry);
        if (!this.applyShapeClip(event, geometry)) return;
        int count = event.layout.segmentCount;
        for (int i = 0; i < count; i++) {
            PaintedSegment painted = event.painted[i];
            if (painted.masks != null) this.draw(painted.masks.shadow, painted, event.shift, painted.shadowColor, -NO_COLUMN, NO_COLUMN);
        }
        for (int i = 0; i < count; i++) {
            PaintedSegment painted = event.painted[i];
            if (painted.masks != null) this.draw(painted.masks.border, painted, event.shift, painted.borderColor, -NO_COLUMN, NO_COLUMN);
        }
        for (int i = 0; i < count; i++) {
            PaintedSegment painted = event.painted[i];
            if (painted.masks == null) continue;
            this.draw(painted.masks.text, painted, event.shift, painted.textColor, -NO_COLUMN, painted.partlySung ? painted.fillEdge : NO_COLUMN);
            if (painted.partlySung) this.draw(painted.masks.text, painted, event.shift, painted.unsungColor, painted.fillEdge, NO_COLUMN);
        }
    }

    /**
     * Collisions move the clip of a script together with its event. Without one, an event that had to move can leave the video, because that's better than losing a part of the dialogue.
     */
    private void findVisibleArea(@NotNull VisibleEvent event, @NotNull ScreenGeometry geometry) {
        EventPlacement placement = event.placement;
        this.visibleCount = 0;
        if ((event.shift != 0) && !event.state.hasClip) {
            this.addVisibleArea(0, 0, geometry.width, geometry.height);
            return;
        }
        int left = placement.clipLeft;
        int top = placement.clipTop + event.shift;
        int right = placement.clipRight;
        int bottom = placement.clipBottom + event.shift;
        if (!event.state.clipInverse) {
            this.addVisibleArea(left, top, right, bottom);
            return;
        }
        int videoRight = geometry.videoX + geometry.videoWidth;
        int videoBottom = geometry.videoY + geometry.videoHeight;
        this.addVisibleArea(geometry.videoX, geometry.videoY, left, videoBottom);
        this.addVisibleArea(left, geometry.videoY, right, top);
        this.addVisibleArea(left, bottom, right, videoBottom);
        this.addVisibleArea(right, geometry.videoY, videoRight, videoBottom);
    }

    private void addVisibleArea(int left, int top, int right, int bottom) {
        if ((left >= right) || (top >= bottom)) return;
        int index = this.visibleCount * 4;
        this.visible[index] = left;
        this.visible[index + 1] = top;
        this.visible[index + 2] = right;
        this.visible[index + 3] = bottom;
        this.visibleCount++;
    }

    /**
     * @return False if the clip hides everything.
     */
    private boolean applyShapeClip(@NotNull VisibleEvent event, @NotNull ScreenGeometry geometry) {
        EventState state = event.state;
        if (state.shapeClip == null) return true;
        EventScale scale = geometry.getScale(true);
        double[] matrix = this.clipMatrix;
        matrix[0] = scale.x() * state.shapeClipScale;
        matrix[1] = 0.0;
        matrix[2] = geometry.videoX * 64.0;
        matrix[3] = 0.0;
        matrix[4] = scale.y() * state.shapeClipScale;
        matrix[5] = geometry.videoY * 64.0;
        matrix[6] = 0.0;
        matrix[7] = 0.0;
        matrix[8] = 1.0;
        ShapeOutline shape = this.shapes.getDrawing(state.shapeClip, state.shapeClip.outline());
        // A clip that is too large to make sense does nothing
        if (!this.clipTransform.round(matrix, shape, 0.0, 0.0)) return true;
        Mask mask = this.glyphMasks.get(shape, this.clipTransform, DrawArea.of(geometry.width, geometry.height, 0));
        if (mask == null) return state.shapeClipInverse;
        this.canvas.setClipMask(mask, this.clipTransform.pixelX, this.clipTransform.pixelY + event.shift, state.shapeClipInverse);
        return true;
    }

    /**
     * Draws one box behind all lines together.
     */
    private void drawBox(@NotNull VisibleEvent event, @NotNull ScreenGeometry geometry) {
        TextStyle style = event.state.lastLook;
        EventScale scale = geometry.getScale(EventPlacement.isPlaced(event.event));
        EventPlacement placement = event.placement;
        int extraX = (style.shadowX > 0.0) ? (int) Math.round(style.shadowX * scale.borderX()) : 0;
        int extraY = (style.shadowY > 0.0) ? (int) Math.round(style.shadowY * scale.borderY()) : 0;
        int top = placement.boxTop + event.shift;
        int color = this.renderer.getColor(style.shadowColor, event.state.lastFade);
        this.canvas.drawRectangle(placement.boxLeft - extraX, top - extraY, placement.boxLeft + placement.boxWidth + extraX, top + placement.boxHeight + extraY, color);
    }

    /**
     * @param left Nothing before this column is visible.
     * @param right The first column that isn't visible anymore.
     */
    private void draw(@Nullable SegmentMasks.Layer layer, @NotNull PaintedSegment painted, int shift, int color, int left, int right) {
        if ((layer == null) || ((color >>> 24) == 0)) return;
        for (int i = 0; i < (this.visibleCount * 4); i += 4) {
            int clipLeft = Math.max(this.visible[i], left);
            int clipRight = Math.min(this.visible[i + 2], right);
            if (clipLeft >= clipRight) continue;
            this.canvas.setClip(clipLeft, this.visible[i + 1], clipRight, this.visible[i + 3]);
            this.canvas.draw(layer.mask(), painted.x + layer.x(), painted.y + layer.y() + shift, color);
        }
    }

}
