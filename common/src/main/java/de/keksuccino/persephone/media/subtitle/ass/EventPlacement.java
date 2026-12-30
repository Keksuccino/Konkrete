package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.script.AssEffect;
import de.keksuccino.persephone.media.subtitle.ass.script.AssEvent;
import de.keksuccino.persephone.media.subtitle.ass.script.AssMarquee;
import de.keksuccino.persephone.media.subtitle.ass.script.AssStyle;
import org.jetbrains.annotations.NotNull;

/**
 * Where an event is on the screen at a certain time, before collisions move it.
 */
final class EventPlacement {

    /** The rotation of vertical text, see {@link de.keksuccino.persephone.media.subtitle.ass.script.AssStyle#angle()}. */
    private static final double VERTICAL = -90.0;

    /** Position of the origin of the text in pixels. X isn't stretched yet, see {@link ScreenGeometry#stretch(double)}. */
    double textX;
    double textY;
    /** The point that everything rotates around, relative to the origin of the text in pixels. */
    double centerX;
    double centerY;
    /** The rectangle where the event is visible, in pixels of the screen. For an inverse clip, it's the one where it isn't. */
    int clipLeft;
    int clipTop;
    int clipRight;
    int clipBottom;
    /** The box of the text with its borders, in pixels. Collisions get avoided with it. */
    int boxLeft;
    int boxTop;
    int boxWidth;
    int boxHeight;

    /**
     * If the event is tied to a place in the video, so it can't use the bars around it.
     */
    static boolean isPlaced(@NotNull AssEvent event) {
        return (event.getEffect() != null) || event.getLine().isPlaced();
    }

    private static int getLeftMargin(@NotNull AssEvent event, @NotNull AssStyle style) {
        return (event.getMarginLeft() != 0) ? event.getMarginLeft() : style.marginLeft();
    }

    private static int getRightMargin(@NotNull AssEvent event, @NotNull AssStyle style) {
        return (event.getMarginRight() != 0) ? event.getMarginRight() : style.marginRight();
    }

    /**
     * How wide a line can get, in pixels.
     */
    static double getMaxWidth(@NotNull AssEvent event, @NotNull EventState state, @NotNull ScreenGeometry geometry) {
        boolean placed = isPlaced(event);
        return geometry.right(geometry.scriptWidth - getRightMargin(event, state.lastStyle), placed) - geometry.left(getLeftMargin(event, state.lastStyle), placed);
    }

    void place(@NotNull AssEvent event, @NotNull EventState state, @NotNull LineLayout layout, @NotNull ScreenGeometry geometry) {
        AssEffect effect = event.getEffect();
        boolean placed = isPlaced(event);
        boolean scrollsHorizontally = (effect != null) && effect.isBanner();
        boolean scrollsVertically = (effect != null) && !effect.isBanner();
        double anchorX = getAnchorX(state, layout);
        double anchorY = getAnchorY(state, layout);
        if (scrollsHorizontally) {
            this.textX = (effect.type() == AssEffect.Type.BANNER_TO_LEFT) ? geometry.x(geometry.scriptWidth - state.scrolled) : (geometry.x(state.scrolled) - (layout.right - layout.left));
        } else {
            this.textX = state.hasPosition ? (geometry.x(state.positionX) - anchorX) : geometry.left(getLeftMargin(event, state.lastStyle), placed);
        }
        if (scrollsVertically) {
            this.textY = (effect.type() == AssEffect.Type.SCROLL_DOWN) ? (geometry.y(effect.top() + state.scrolled) - layout.bottom) : (geometry.y(effect.bottom() - state.scrolled) - layout.top);
        } else {
            this.textY = state.hasPosition ? (geometry.y(state.positionY) - anchorY) : this.getDialogueY(event, state, layout, geometry, placed);
        }
        this.centerX = state.hasOrigin ? (geometry.x(state.originX) - this.textX) : anchorX;
        this.centerY = state.hasOrigin ? (geometry.y(state.originY) - this.textY) : anchorY;
        if (event.getMarquee() != null) this.scroll(event.getMarquee(), state, layout, geometry);
        this.placeClip(state, geometry, placed);
        if (scrollsVertically) {
            this.clipTop = Math.max(this.clipTop, (int) Math.round(geometry.y(effect.top())));
            this.clipBottom = Math.min(this.clipBottom, (int) Math.round(geometry.y(effect.bottom())));
        }
        this.boxTop = (int) ((this.textY + layout.top) - layout.borderTop);
        this.boxHeight = (int) ((layout.bottom - layout.top) + layout.borderBottom + layout.borderTop);
        this.boxLeft = (int) ((geometry.stretch(this.textX + layout.left) - layout.borderSide) + 0.5);
        this.boxWidth = (int) (((layout.right - layout.left) * geometry.aspect) + (2 * layout.borderSide) + 0.5);
    }

    /**
     * If the text is at the same position and rotates around the same point.
     */
    boolean hasSamePlace(@NotNull EventPlacement other) {
        return (this.textX == other.textX) && (this.textY == other.textY) && (this.centerX == other.centerX) && (this.centerY == other.centerY);
    }

    /**
     * Moves the text away from its normal place. At both ends of the way, it's just outside of the box, together with its borders.
     */
    private void scroll(@NotNull AssMarquee marquee, @NotNull EventState state, @NotNull LineLayout layout, @NotNull ScreenGeometry geometry) {
        double top = (layout.top - layout.borderTop) - this.centerY;
        double bottom = (layout.bottom + layout.borderBottom) - this.centerY;
        double left = ((layout.left - this.centerX) * geometry.aspect) - layout.borderSide;
        double right = ((layout.right - this.centerX) * geometry.aspect) + layout.borderSide;
        if (state.lastLook.rotationZ == VERTICAL) {
            double oldTop = top;
            top = left;
            left = -bottom;
            bottom = right;
            right = -oldTop;
        }
        double x = geometry.stretch(this.textX + this.centerX);
        double y = this.textY + this.centerY;
        double toLeft = geometry.screenX(marquee.left()) - (x + right);
        double toRight = geometry.screenX(marquee.right()) - (x + left);
        double toTop = geometry.y(marquee.top()) - (y + bottom);
        double toBottom = geometry.y(marquee.bottom()) - (y + top);
        switch (marquee.direction()) {
            case UP -> this.textY += (state.marqueeIn * toBottom) + (state.marqueeOut * toTop);
            case DOWN -> this.textY += (state.marqueeIn * toTop) + (state.marqueeOut * toBottom);
            case LEFT -> this.textX += ((state.marqueeIn * toRight) + (state.marqueeOut * toLeft)) / geometry.aspect;
            case RIGHT -> this.textX += ((state.marqueeIn * toLeft) + (state.marqueeOut * toRight)) / geometry.aspect;
        }
    }

    private double getDialogueY(@NotNull AssEvent event, @NotNull EventState state, @NotNull LineLayout layout, @NotNull ScreenGeometry geometry, boolean placed) {
        int margin = (event.getMarginVertical() != 0) ? event.getMarginVertical() : state.lastStyle.marginVertical();
        return switch ((state.alignment - 1) / 3) {
            case 0 -> geometry.bottom(geometry.scriptHeight - margin, placed) - layout.bottom;
            case 1 -> geometry.middle(geometry.scriptHeight / 2.0, placed) - ((layout.bottom + layout.top) / 2.0);
            default -> geometry.top(margin, placed) - layout.top;
        };
    }

    /**
     * The point of the text that is at its position, and that it rotates around by default.
     */
    private static double getAnchorX(@NotNull EventState state, @NotNull LineLayout layout) {
        return switch ((state.alignment - 1) % 3) {
            case 0 -> layout.left;
            case 1 -> (layout.right + layout.left) / 2.0;
            default -> layout.right;
        };
    }

    private static double getAnchorY(@NotNull EventState state, @NotNull LineLayout layout) {
        return switch ((state.alignment - 1) / 3) {
            case 0 -> layout.bottom;
            case 1 -> (layout.bottom + layout.top) / 2.0;
            default -> layout.top;
        };
    }

    private void placeClip(@NotNull EventState state, @NotNull ScreenGeometry geometry, boolean placed) {
        if (!placed && geometry.useBars) {
            this.clipLeft = 0;
            this.clipTop = 0;
            this.clipRight = geometry.width;
            this.clipBottom = geometry.height;
            return;
        }
        this.clipLeft = (int) Math.round(geometry.screenX(state.clipLeft));
        this.clipTop = (int) Math.round(geometry.y(state.clipTop));
        this.clipRight = (int) Math.round(geometry.screenX(state.clipRight));
        this.clipBottom = (int) Math.round(geometry.y(state.clipBottom));
        if (!placed) return;
        this.clipLeft = Math.max(this.clipLeft, geometry.videoX);
        this.clipTop = Math.max(this.clipTop, geometry.videoY);
        this.clipRight = Math.min(this.clipRight, geometry.videoX + geometry.videoWidth);
        this.clipBottom = Math.min(this.clipBottom, geometry.videoY + geometry.videoHeight);
    }

}
