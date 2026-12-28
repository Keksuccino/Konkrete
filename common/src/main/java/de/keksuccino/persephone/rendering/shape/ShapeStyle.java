package de.keksuccino.persephone.rendering.shape;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;

/**
 * How a shape looks, see {@link GuiShapes}. Start with {@link #filled(int)}, {@link #outlined(float, int)} or {@link #textured(Identifier)} and add what you need:
 *
 * <pre>{@code
 * private static final ShapeStyle BUTTON = ShapeStyle.filled(0xFF303030).withCorners(4.0F).withOutline(1.0F, 0xFF606060).withShadow(0x80000000, 6.0F, 0.0F, 2.0F);
 * private static final ShapeStyle PROGRESS_RING = ShapeStyle.outlined(3.0F, 0xFF55FF55).withEllipse();
 *
 * GuiShapes.render(graphics, x, y, width, height, BUTTON);
 * GuiShapes.render(graphics, x, y, 24.0F, 24.0F, PROGRESS_RING.withArc(-90.0F, progress * 360.0F));
 * }</pre>
 *
 * <p>Styles never change, every method returns a new one, so keep them in a constant if you can. All colors are ARGB, and all sizes are in GUI units and get bigger and smaller with the pose.</p>
 *
 * <p>Everything a style contains gets drawn in one go. This is faster than drawing a fill, an outline and a shadow on their own, and nothing shines through between them.</p>
 */
public final class ShapeStyle {

    private static final float MIN_EXPONENT = 0.1F;
    private static final float MAX_EXPONENT = 100.0F;
    private static final int WHITE = 0xFFFFFFFF;

    CornerRadii corners = CornerRadii.NONE;
    // 0 for rectangles
    float ellipseExponent = 0.0F;
    // In radians
    float arcMiddle = 0.0F;
    float arcHalfLength = (float)Math.PI;
    int fillTopLeft = 0;
    int fillTopRight = 0;
    int fillBottomRight = 0;
    int fillBottomLeft = 0;
    float outlineThickness = 0.0F;
    int outlineColor = 0;
    int shadowColor = 0;
    float shadowBlur = 0.0F;
    float shadowOffsetX = 0.0F;
    float shadowOffsetY = 0.0F;
    float shadowSpread = 0.0F;
    @Nullable
    Identifier texture = null;
    float minU = 0.0F;
    float minV = 0.0F;
    float maxU = 1.0F;
    float maxV = 1.0F;
    float opacity = 1.0F;

    private ShapeStyle() {
    }

    // The fields only get changed on fresh copies, before anything else can see them
    private ShapeStyle(@NotNull ShapeStyle style) {
        this.corners = style.corners;
        this.ellipseExponent = style.ellipseExponent;
        this.arcMiddle = style.arcMiddle;
        this.arcHalfLength = style.arcHalfLength;
        this.fillTopLeft = style.fillTopLeft;
        this.fillTopRight = style.fillTopRight;
        this.fillBottomRight = style.fillBottomRight;
        this.fillBottomLeft = style.fillBottomLeft;
        this.outlineThickness = style.outlineThickness;
        this.outlineColor = style.outlineColor;
        this.shadowColor = style.shadowColor;
        this.shadowBlur = style.shadowBlur;
        this.shadowOffsetX = style.shadowOffsetX;
        this.shadowOffsetY = style.shadowOffsetY;
        this.shadowSpread = style.shadowSpread;
        this.texture = style.texture;
        this.minU = style.minU;
        this.minV = style.minV;
        this.maxU = style.maxU;
        this.maxV = style.maxV;
        this.opacity = style.opacity;
    }

    /**
     * A rectangle with sharp corners in one color.
     */
    @NotNull
    public static ShapeStyle filled(int color) {
        ShapeStyle style = new ShapeStyle();
        style.setFill(color, color, color, color);
        return style;
    }

    /**
     * The outline of a rectangle with sharp corners and nothing inside of it.
     */
    @NotNull
    public static ShapeStyle outlined(float thickness, int color) {
        ShapeStyle style = new ShapeStyle();
        style.setOutline(thickness, color);
        return style;
    }

    /**
     * A rectangle with sharp corners that shows the whole texture.
     */
    @NotNull
    public static ShapeStyle textured(@NotNull Identifier texture) {
        ShapeStyle style = new ShapeStyle();
        style.setFill(WHITE, WHITE, WHITE, WHITE);
        style.texture = Objects.requireNonNull(texture);
        return style;
    }

    /**
     * Makes the shape a rectangle with the given corners. Corners that are too big for it get smaller.
     */
    @NotNull
    public ShapeStyle withCorners(@NotNull CornerRadii corners) {
        ShapeStyle style = new ShapeStyle(this);
        style.corners = Objects.requireNonNull(corners);
        style.ellipseExponent = 0.0F;
        return style;
    }

    /**
     * Makes the shape a rectangle with the given radius for all of its corners.
     */
    @NotNull
    public ShapeStyle withCorners(float radius) {
        return this.withCorners(CornerRadii.all(radius));
    }

    /**
     * Makes the shape an ellipse, which is a circle if its width and height are the same.
     */
    @NotNull
    public ShapeStyle withEllipse() {
        return this.withEllipse(2.0F);
    }

    /**
     * Makes the shape an ellipse that can also be more angular than usual.
     *
     * @param exponent 1 is a diamond, 2 is a normal ellipse, 4 is a squircle, and bigger numbers get closer and closer to a rectangle. From 0.1 to 100.
     */
    @NotNull
    public ShapeStyle withEllipse(float exponent) {
        ShapeStyle style = new ShapeStyle(this);
        // Never 0, because that would make it a rectangle. Written this way, it also catches NaN.
        style.ellipseExponent = (exponent > MIN_EXPONENT) ? Math.min(exponent, MAX_EXPONENT) : MIN_EXPONENT;
        return style;
    }

    /**
     * Only shows a part of the ellipse, like a slice of a pie, or a part of a ring if the style only has an outline. Rectangles turn into an ellipse.
     *
     * @param start in degrees, clockwise. 0 is on the right side, -90 at the top.
     * @param length in degrees, clockwise, or counterclockwise if it's negative. 0 shows nothing, 360 the whole ellipse.
     */
    @NotNull
    public ShapeStyle withArc(float start, float length) {
        ShapeStyle style = new ShapeStyle(this);
        if (style.ellipseExponent == 0.0F) style.ellipseExponent = 2.0F;
        // The remainder keeps the shader precise for angles that grow forever, like the ones of a spinning animation
        style.arcMiddle = (float)Math.toRadians((start + (length * 0.5D)) % 360.0D);
        style.arcHalfLength = (float)Math.min(Math.toRadians(Math.abs(length) * 0.5D), Math.PI);
        return style;
    }

    /**
     * The color inside of the shape. If it has a texture, this tints the texture instead.
     */
    @NotNull
    public ShapeStyle withFill(int color) {
        return this.withGradient(color, color, color, color);
    }

    /**
     * Same as {@link #withFill(int)}, but the color changes from top to bottom.
     */
    @NotNull
    public ShapeStyle withVerticalGradient(int top, int bottom) {
        return this.withGradient(top, top, bottom, bottom);
    }

    /**
     * Same as {@link #withFill(int)}, but the color changes from left to right.
     */
    @NotNull
    public ShapeStyle withHorizontalGradient(int left, int right) {
        return this.withGradient(left, right, right, left);
    }

    /**
     * Same as {@link #withFill(int)}, but with one color per corner of the area. The corners of an ellipse are outside of it, so their colors never show up in full strength.
     */
    @NotNull
    public ShapeStyle withGradient(int topLeft, int topRight, int bottomRight, int bottomLeft) {
        ShapeStyle style = new ShapeStyle(this);
        style.setFill(topLeft, topRight, bottomRight, bottomLeft);
        return style;
    }

    /**
     * Adds an outline, which is inside of the area of the shape. The fill ends where the outline starts, so it doesn't shine through translucent outlines.
     *
     * @param thickness 0 removes the outline. The shape consists only of the outline if it's thicker than half of the shape.
     */
    @NotNull
    public ShapeStyle withOutline(float thickness, int color) {
        ShapeStyle style = new ShapeStyle(this);
        style.setOutline(thickness, color);
        return style;
    }

    /**
     * Adds a glow around the shape. Same as a shadow without an offset.
     */
    @NotNull
    public ShapeStyle withGlow(int color, float blur) {
        return this.withShadow(color, blur, 0.0F, 0.0F, 0.0F);
    }

    /**
     * Adds a soft shadow below the shape.
     */
    @NotNull
    public ShapeStyle withShadow(int color, float blur, float offsetX, float offsetY) {
        return this.withShadow(color, blur, offsetX, offsetY, 0.0F);
    }

    /**
     * Adds a soft shadow below the shape. It works like the {@code box-shadow} of CSS: it is outside of the area of the shape and only visible around it, not through translucent parts. Shapes that
     * only consist of an outline have the shadow of the outline, also on its inner side. The transparency of textures doesn't matter for the shadow.
     *
     * @param color fully transparent colors remove the shadow
     * @param blur how soft the shadow is, which is about how far it reaches beyond the edges of the shape. 0 gives it hard edges.
     * @param spread makes the shadow bigger than the shape on every side, or smaller if it's negative
     */
    @NotNull
    public ShapeStyle withShadow(int color, float blur, float offsetX, float offsetY, float spread) {
        ShapeStyle style = new ShapeStyle(this);
        style.shadowColor = color;
        style.shadowBlur = (blur > 0.0F) ? blur : 0.0F;
        style.shadowOffsetX = offsetX;
        style.shadowOffsetY = offsetY;
        style.shadowSpread = spread;
        return style;
    }

    /**
     * Shows the whole texture inside of the shape, stretched to its size, with the fill as tint. Styles without a fill get a white one.
     */
    @NotNull
    public ShapeStyle withTexture(@NotNull Identifier texture) {
        return this.withTexture(texture, 0.0F, 0.0F, 1.0F, 1.0F);
    }

    /**
     * Same as {@link #withTexture(Identifier)}, but only shows a part of the texture. The coordinates go from 0 to 1. Swap the minimum and the maximum to mirror it.
     */
    @NotNull
    public ShapeStyle withTexture(@NotNull Identifier texture, float minU, float minV, float maxU, float maxV) {
        ShapeStyle style = new ShapeStyle(this);
        style.texture = Objects.requireNonNull(texture);
        style.minU = minU;
        style.minV = minV;
        style.maxU = maxU;
        style.maxV = maxV;
        if (!style.hasFill()) style.setFill(WHITE, WHITE, WHITE, WHITE);
        return style;
    }

    /**
     * Fades everything the style contains.
     *
     * @param opacity from 0 to 1
     */
    @NotNull
    public ShapeStyle withOpacity(float opacity) {
        ShapeStyle style = new ShapeStyle(this);
        style.opacity = (opacity > 0.0F) ? Math.min(opacity, 1.0F) : 0.0F;
        return style;
    }

    boolean hasFill() {
        return isVisible(this.fillTopLeft) || isVisible(this.fillTopRight) || isVisible(this.fillBottomRight) || isVisible(this.fillBottomLeft);
    }

    boolean hasOutline() {
        return (this.outlineThickness > 0.0F) && isVisible(this.outlineColor);
    }

    boolean hasShadow() {
        return isVisible(this.shadowColor);
    }

    /**
     * False if the shape would change nothing on the screen.
     */
    boolean isVisible() {
        if ((this.opacity <= 0.0F) || ((this.ellipseExponent > 0.0F) && !(this.arcHalfLength > 0.0F))) return false;
        return this.hasFill() || this.hasOutline() || this.hasShadow();
    }

    private void setFill(int topLeft, int topRight, int bottomRight, int bottomLeft) {
        this.fillTopLeft = topLeft;
        this.fillTopRight = topRight;
        this.fillBottomRight = bottomRight;
        this.fillBottomLeft = bottomLeft;
    }

    private void setOutline(float thickness, int color) {
        this.outlineThickness = (thickness > 0.0F) ? thickness : 0.0F;
        this.outlineColor = color;
    }

    private static boolean isVisible(int color) {
        return (color >>> 24) != 0;
    }

}
