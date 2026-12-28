package de.keksuccino.persephone.rendering.glsl;

import de.keksuccino.persephone.rendering.GuiElements;
import de.keksuccino.persephone.rendering.transform.GuiArea;
import de.keksuccino.persephone.rendering.transform.GuiTransform;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;

/**
 * The area a shader gets rendered into, in pixels of the render target. The positions start at the bottom left, except for {@link #top()}.
 *
 * @param guiX The left edge in GUI units.
 * @param guiBottom The bottom edge in GUI units, counted from the top.
 * @param top The pixels between the top of the screen and the area.
 * @param visibleX The part of the area that is on the screen and that no scissor cuts away.
 */
record GlslArea(double guiX, double guiBottom, double guiScale, int x, int y, int top, int width, int height, int visibleX, int visibleY, int visibleWidth, int visibleHeight, int screenWidth, int screenHeight) {

    private static final Matrix3x2fc UNCHANGED_POSE = new Matrix3x2f();

    /**
     * Shaders can't get rotated, so in rotated poses, the area only has the right center and size.
     *
     * @return NULL if nothing of the area is visible.
     */
    @Nullable
    static GlslArea create(@NotNull Matrix3x2fc pose, float x, float y, float width, float height, @Nullable ScreenRectangle scissor, double guiScale, int screenWidth, int screenHeight) {
        double guiX;
        double guiY;
        double guiWidth;
        double guiHeight;
        if ((pose.m01() == 0.0F) && (pose.m10() == 0.0F)) {
            guiX = pose.m20() + ((double)pose.m00() * ((pose.m00() < 0.0F) ? (x + width) : x));
            guiY = pose.m21() + ((double)pose.m11() * ((pose.m11() < 0.0F) ? (y + height) : y));
            guiWidth = (double)Math.abs(pose.m00()) * width;
            guiHeight = (double)Math.abs(pose.m11()) * height;
        } else {
            GuiArea area = GuiTransform.of(pose).transformArea(x, y, width, height);
            guiX = area.x();
            guiY = area.y();
            guiWidth = area.width();
            guiHeight = area.height();
        }

        int areaX = Mth.floor(guiX * guiScale);
        int areaTop = Mth.floor(guiY * guiScale);
        int areaWidth = Math.max(1, Mth.floor(guiWidth * guiScale));
        int areaHeight = Math.max(1, Mth.floor(guiHeight * guiScale));
        int areaY = screenHeight - areaTop - areaHeight;
        int left = Math.max(0, areaX);
        int bottom = Math.max(0, areaY);
        int right = Math.min(screenWidth, areaX + areaWidth);
        int top = Math.min(screenHeight, areaY + areaHeight);
        if (scissor != null) {
            // The same pixels that the GUI gets cut at
            left = Math.max(left, Mth.floor(scissor.left() * guiScale));
            bottom = Math.max(bottom, screenHeight - Mth.floor(scissor.bottom() * guiScale));
            right = Math.min(right, Mth.floor(scissor.right() * guiScale));
            top = Math.min(top, screenHeight - Mth.floor(scissor.top() * guiScale));
        }
        if ((right <= left) || (top <= bottom)) return null;
        return new GlslArea(guiX, guiY + guiHeight, guiScale, areaX, areaY, areaTop, areaWidth, areaHeight, left, bottom, right - left, top - bottom, screenWidth, screenHeight);
    }

    /**
     * Returns the part of the screen that a shader with this area covers, see {@link GuiElements#getBounds}. The bounds of a normal element would be wrong in rotated poses, because shaders don't rotate.
     *
     * @return NULL if nothing of the area is visible.
     */
    @Nullable
    static ScreenRectangle getBounds(@NotNull Matrix3x2fc pose, float x, float y, float width, float height, @Nullable ScreenRectangle scissor) {
        if ((pose.m01() == 0.0F) && (pose.m10() == 0.0F)) return GuiElements.getBounds(pose, x, y, x + width, y + height, scissor);
        GuiArea area = GuiTransform.of(pose).transformArea(x, y, width, height);
        return GuiElements.getBounds(UNCHANGED_POSE, area.x(), area.y(), area.x() + area.width(), area.y() + area.height(), scissor);
    }

    /**
     * Converts a position in GUI units into pixels from the left edge of the area.
     */
    double toLocalX(double guiX) {
        return (guiX - this.guiX) * this.guiScale;
    }

    /**
     * Converts a position in GUI units into pixels from the bottom edge of the area.
     */
    double toLocalY(double guiY) {
        return (this.guiBottom - guiY) * this.guiScale;
    }

}
