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
 * Adds your own {@link GuiElementRenderState}s to the GUI, for things that the ready classes can't draw. {@link GuiFills} draws rectangles, {@link GuiTextures} draws textures,
 * {@link de.keksuccino.persephone.rendering.shape.GuiShapes} draws everything with smooth edges, and {@link GuiRenderAction} is for own render passes.
 *
 * <pre>{@code
 * Matrix3x2f pose = new Matrix3x2f(graphics.pose());
 * ScreenRectangle scissor = GuiElements.getScissor(graphics);
 * GuiElements.add(graphics, new MyRenderState(pose, x, y, width, height, scissor, GuiElements.getBounds(pose, x, y, x + width, y + height, scissor)));
 * }</pre>
 *
 * <p>Minecraft only collects the elements, and draws them after all screens and the HUD are done. So an element <b>needs its own copy of the pose</b>, like in the example, and nothing in it is
 * allowed to change after it got added. With {@code graphics.pose()} itself, it would show up wherever the pose is at the end of the frame.</p>
 *
 * <p>{@link GuiShaderColor} doesn't tint own elements. Use {@link GuiShaderColor#apply(int)} for their colors if they should get tinted like textures.</p>
 */
public final class GuiElements {

    private GuiElements() {
    }

    /**
     * Adds an element to the current frame. It gets drawn on top of everything that got added before and that its bounds overlap with. Elements without bounds don't get drawn.
     */
    public static void add(@NotNull GuiGraphicsExtractor graphics, @NotNull GuiElementRenderState element) {
        ((AccessorMixinGuiGraphicsExtractor)graphics).get_guiRenderState_Persephone().addGuiElement(element);
    }

    /**
     * The scissor that is active right now, or NULL if there is none and the whole screen is visible. An own element has to return it in {@link GuiElementRenderState#scissorArea()}.
     *
     * <p><b>Always return exactly this object there</b>, never a new {@link ScreenRectangle} with the same coordinates. In a rotated pose, the rectangle is bigger than the real scissor, and the exact
     * shape is attached to the object. Without that shape, the element also shows up outside of the scissor. To make the scissor smaller, return the
     * result of {@link de.keksuccino.persephone.rendering.scissor.ScissorShapes#intersect(ScreenRectangle, ScreenRectangle)}, which keeps the shape.</p>
     */
    @Nullable
    public static ScreenRectangle getScissor(@NotNull GuiGraphicsExtractor graphics) {
        return Services.PLATFORM.getActiveScissor(graphics);
    }

    /**
     * Returns the part of the screen that a rectangle covers, rounded up to whole GUI units, for {@link GuiElementRenderState#bounds()}. Minecraft uses the bounds to find out which elements overlap.
     * If they are too small, things get drawn in the wrong order.
     *
     * @param minX the edges of the rectangle, in the coordinates of the pose
     * @param scissor the result of {@link #getScissor(GuiGraphicsExtractor)}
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
