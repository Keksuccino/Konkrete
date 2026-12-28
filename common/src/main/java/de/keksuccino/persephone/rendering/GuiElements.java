package de.keksuccino.persephone.rendering;

import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinGuiGraphicsExtractor;
import de.keksuccino.persephone.platform.Services;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2fc;

/**
 * For code that adds its own {@link GuiElementRenderState}s to the GUI.
 *
 * <pre>{@code
 * Matrix3x2f pose = new Matrix3x2f(graphics.pose());
 * ScreenRectangle scissor = GuiElements.getScissor(graphics);
 * GuiElements.add(graphics, new MyRenderState(pose, x, y, width, height, scissor, GuiElements.getBounds(pose, x, y, x + width, y + height, scissor)));
 * }</pre>
 */
public final class GuiElements {

    private GuiElements() {
    }

    /**
     * Draws the element on top of everything it overlaps with. Elements without bounds don't get drawn.
     */
    public static void add(@NotNull GuiGraphicsExtractor graphics, @NotNull GuiElementRenderState element) {
        ((AccessorMixinGuiGraphicsExtractor)graphics).get_guiRenderState_Persephone().addGuiElement(element);
    }

    /**
     * The scissor that is active right now, or NULL if everything on the screen is visible.
     * Always pass on the returned object itself, because it knows more about scissors in rotated poses than its coordinates tell.
     */
    @Nullable
    public static ScreenRectangle getScissor(@NotNull GuiGraphicsExtractor graphics) {
        return Services.PLATFORM.getActiveScissor(graphics);
    }

    /**
     * Returns the part of the screen that a rectangle covers, rounded up to whole GUI units. Minecraft uses it to find out which elements overlap, so it must never be too small.
     *
     * @return NULL if the rectangle isn't visible
     */
    @Nullable
    public static ScreenRectangle getBounds(@NotNull Matrix3x2fc pose, float minX, float minY, float maxX, float maxY, @Nullable ScreenRectangle scissor) {
        float x0 = pose.m00() * minX;
        float x1 = pose.m00() * maxX;
        float x2 = pose.m10() * minY;
        float x3 = pose.m10() * maxY;
        float y0 = pose.m01() * minX;
        float y1 = pose.m01() * maxX;
        float y2 = pose.m11() * minY;
        float y3 = pose.m11() * maxY;
        int left = Mth.floor(pose.m20() + Math.min(x0, x1) + Math.min(x2, x3));
        int right = Mth.ceil(pose.m20() + Math.max(x0, x1) + Math.max(x2, x3));
        int top = Mth.floor(pose.m21() + Math.min(y0, y1) + Math.min(y2, y3));
        int bottom = Mth.ceil(pose.m21() + Math.max(y0, y1) + Math.max(y2, y3));
        if (scissor != null) {
            left = Math.max(left, scissor.left());
            right = Math.min(right, scissor.right());
            top = Math.max(top, scissor.top());
            bottom = Math.min(bottom, scissor.bottom());
        }
        return ((left < right) && (top < bottom)) ? new ScreenRectangle(left, top, right - left, bottom - top) : null;
    }

}
