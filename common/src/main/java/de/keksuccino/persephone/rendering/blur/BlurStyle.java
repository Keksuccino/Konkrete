package de.keksuccino.persephone.rendering.blur;

import de.keksuccino.persephone.rendering.shape.CornerRadii;
import net.minecraft.util.ARGB;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;

/**
 * How a blurred area looks, see {@link GuiBlur}. Start with {@link #of(float)} and add what you need:
 *
 * <pre>{@code
 * private static final BlurStyle WINDOW = BlurStyle.of(2.6F).withCorners(6.0F).withTint(0x26000000);
 * }</pre>
 *
 * <p>Styles never change, every method returns a new one, so keep them in a constant if you can. All colors are ARGB, and all sizes are in GUI units and get bigger and smaller with the pose.</p>
 *
 * @param radius how strong the blur is, 2.6 is a good start. It's as strong as Minecraft's menu blur with the same number, but in GUI units instead of pixels of the window, so it looks the same at every
 * GUI scale. 0 only draws the tint. Negative numbers and NaN count as 0, and there is a limit at 170 pixels of the window.
 * @param corners get ignored if the area is an ellipse
 * @param ellipseExponent the shape of the ellipse, see {@link #withEllipse(float)}, or 0 if the area is a rectangle
 * @param tint gets mixed into the blur, as much as its alpha channel says. An opaque tint hides the blur completely.
 * @param opacity fades the whole area in and out, from 0 to 1
 * @param headerHeight the height of the header, or 0 if there is none, see {@link #withHeader(float, int)}
 * @param headerTint the tint of the header
 */
public record BlurStyle(float radius, @NotNull CornerRadii corners, float ellipseExponent, int tint, float opacity, float headerHeight, int headerTint) {

    private static final float MIN_EXPONENT = 0.1F;
    private static final float MAX_EXPONENT = 100.0F;

    public BlurStyle {
        Objects.requireNonNull(corners);
        // All of these conditions also catch NaN
        radius = (radius > 0.0F) ? radius : 0.0F;
        ellipseExponent = (ellipseExponent > 0.0F) ? Math.clamp(ellipseExponent, MIN_EXPONENT, MAX_EXPONENT) : 0.0F;
        opacity = (opacity > 0.0F) ? Math.min(opacity, 1.0F) : 0.0F;
        headerHeight = (headerHeight > 0.0F) ? headerHeight : 0.0F;
    }

    /**
     * A rectangle with sharp corners and no tint.
     *
     * @param radius how strong the blur is, in GUI units. 2.6 is a good start, and 0 doesn't blur at all.
     */
    @NotNull
    public static BlurStyle of(float radius) {
        return new BlurStyle(radius, CornerRadii.NONE, 0.0F, 0, 1.0F, 0.0F, 0);
    }

    @NotNull
    public BlurStyle withRadius(float radius) {
        return new BlurStyle(radius, this.corners, this.ellipseExponent, this.tint, this.opacity, this.headerHeight, this.headerTint);
    }

    /**
     * Makes the area a rectangle with the given corners. Corners that are too big for it get smaller.
     */
    @NotNull
    public BlurStyle withCorners(@NotNull CornerRadii corners) {
        return new BlurStyle(this.radius, corners, 0.0F, this.tint, this.opacity, this.headerHeight, this.headerTint);
    }

    /**
     * Makes the area a rectangle with the given radius for all of its corners.
     */
    @NotNull
    public BlurStyle withCorners(float radius) {
        return this.withCorners(CornerRadii.all(radius));
    }

    /**
     * Makes the area an ellipse, which is a circle if its width and height are the same.
     */
    @NotNull
    public BlurStyle withEllipse() {
        return this.withEllipse(2.0F);
    }

    /**
     * Makes the area an ellipse that can also be more angular than usual.
     *
     * @param exponent 1 is a diamond, 2 is a normal ellipse, 4 is a squircle, and bigger numbers get closer and closer to a rectangle. From 0.1 to 100.
     */
    @NotNull
    public BlurStyle withEllipse(float exponent) {
        // Never 0, because that would make it a rectangle
        float safeExponent = (exponent > MIN_EXPONENT) ? exponent : MIN_EXPONENT;
        return new BlurStyle(this.radius, this.corners, safeExponent, this.tint, this.opacity, this.headerHeight, this.headerTint);
    }

    /**
     * Mixes a color into the blur, as much as its alpha channel says: {@code 0x26000000} makes the area a bit darker, and {@code 0xFF000000} is so opaque that nothing of the blur is left. Colors
     * without alpha, like {@code 0x000000}, change nothing. A header has its own tint, see {@link #withHeader(float, int)}.
     */
    @NotNull
    public BlurStyle withTint(int tint) {
        return new BlurStyle(this.radius, this.corners, this.ellipseExponent, tint, this.opacity, this.headerHeight, this.headerTint);
    }

    /**
     * Fades the whole area, including its tints. Use this for fade animations instead of the radius, which would make everything behind the area sharper while it fades.
     */
    @NotNull
    public BlurStyle withOpacity(float opacity) {
        return new BlurStyle(this.radius, this.corners, this.ellipseExponent, this.tint, opacity, this.headerHeight, this.headerTint);
    }

    /**
     * Gives the upper part of the area its own tint, for example for the title bar of a window. Both parts share the same blur, which is faster than two areas and leaves no seam between them.
     *
     * @param height 0 removes the header
     */
    @NotNull
    public BlurStyle withHeader(float height, int tint) {
        return new BlurStyle(this.radius, this.corners, this.ellipseExponent, this.tint, this.opacity, height, tint);
    }

    boolean isEllipse() {
        return this.ellipseExponent > 0.0F;
    }

    /**
     * False if the area would change nothing on the screen.
     */
    boolean isVisible() {
        return (this.opacity > 0.0F) && ((this.radius > 0.0F) || (ARGB.alpha(this.tint) > 0) || (this.hasHeader() && (ARGB.alpha(this.headerTint) > 0)));
    }

    /**
     * False if there is no blur, or if opaque tints hide it completely.
     */
    boolean showsBlur() {
        return (this.radius > 0.0F) && ((ARGB.alpha(this.tint) < 255) || (this.hasHeader() && (ARGB.alpha(this.headerTint) < 255)));
    }

    private boolean hasHeader() {
        return this.headerHeight > 0.0F;
    }

}
