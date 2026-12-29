package de.keksuccino.persephone.rendering;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;

/**
 * Changes where widgets and screens think the mouse is. They read its position from {@link GuiGraphicsExtractor#mouseX()} and {@link GuiGraphicsExtractor#mouseY()}, which don't know anything about the pose,
 * so widgets in a moved or scaled pose normally light up at the wrong place.
 *
 * <pre>{@code
 * graphics.pose().pushMatrix();
 * graphics.pose().translate(x, y);
 * graphics.pose().scale(0.5F, 0.5F);
 * GuiMouse.extractInPose(graphics, this.widget);
 * graphics.pose().popMatrix();
 * }</pre>
 *
 * <p>{@code extractInPose} is nearly always the right choice. {@code extractWithMouse} is only for code that calculates the position on its own. All calls can be nested. While
 * {@link GuiGraphicsExtractor#extractWithoutMouse(Runnable)} is active, the position always stays {@code -1}.</p>
 *
 * <p>This only changes what gets drawn. Clicks still have their position on the screen, so they need the opposite of the pose. For the example, that's {@code (mouseX - x) / 0.5} and
 * {@code (mouseY - y) / 0.5}. If the pose got rotated with {@link de.keksuccino.persephone.rendering.transform.PoseUtils}, use a
 * {@link de.keksuccino.persephone.rendering.transform.RotatedHitbox}.</p>
 */
public final class GuiMouse {

    private GuiMouse() {
    }

    /**
     * Runs the action with the mouse mapped into the current pose, so everything in it reacts to the mouse exactly where it shows up on the screen. This also applies to tooltips and
     * {@link GuiGraphicsExtractor#containsPointInScissor(int, int)}.
     *
     * <p>Move, scale and rotate the pose before this call. If the action changes the pose again, the mouse doesn't follow, so everything in the new pose needs another call inside of this one.</p>
     */
    public static void extractInPose(@NotNull GuiGraphicsExtractor graphics, @NotNull Runnable extraction) {
        extractInPose(graphics, ignored -> extraction.run());
    }

    /**
     * Draws a widget or screen with the mouse mapped into the current pose, so it reacts to the mouse exactly where it shows up on the screen. Move, scale and rotate the pose before this call, see
     * {@link #extractInPose(GuiGraphicsExtractor, Runnable)}.
     */
    public static void extractInPose(@NotNull GuiGraphicsExtractor graphics, @NotNull Renderable renderable) {
        GuiMouseOverride outer = ((GuiMouseOverrideHolder)graphics).getMouseOverride_Persephone();
        extract(graphics, renderable, outer, GuiMouseOverride.ofPose(graphics.mouseX(), graphics.mouseY(), new Matrix3x2f(graphics.pose()), outer));
    }

    /**
     * Runs the action with the mouse at the given position, for code that calculates the position on its own, like a window that shows a whole screen in it. If the mouse only has to follow the pose,
     * use {@link #extractInPose(GuiGraphicsExtractor, Runnable)}.
     *
     * <p><b>In a moved or scaled pose, this call has to be inside of {@code extractInPose}.</b> Without it, the position counts as one of the screen, so tooltips show up in the wrong place, and
     * widgets in a scissor may not react to the mouse at all:</p>
     *
     * <pre>{@code
     * GuiMouse.extractInPose(graphics, () -> GuiMouse.extractWithMouse(graphics, localMouseX, localMouseY, this.screen));
     * }</pre>
     *
     * @param mouseX in the coordinates of the pose of the surrounding {@code extractInPose}, or of the screen if there is none
     * @param mouseY in the same coordinates as {@code mouseX}
     */
    public static void extractWithMouse(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, @NotNull Runnable extraction) {
        extractWithMouse(graphics, mouseX, mouseY, ignored -> extraction.run());
    }

    /**
     * Draws a widget or screen with the mouse at the given position. In a moved or scaled pose, this call has to be inside of {@link #extractInPose(GuiGraphicsExtractor, Runnable)}, or tooltips and
     * scissors use the wrong place. See {@link #extractWithMouse(GuiGraphicsExtractor, int, int, Runnable)} for an example.
     *
     * @param mouseX in the coordinates of the pose of the surrounding {@code extractInPose}, or of the screen if there is none
     * @param mouseY in the same coordinates as {@code mouseX}
     */
    public static void extractWithMouse(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, @NotNull Renderable renderable) {
        GuiMouseOverride outer = ((GuiMouseOverrideHolder)graphics).getMouseOverride_Persephone();
        extract(graphics, renderable, outer, GuiMouseOverride.ofPosition(mouseX, mouseY, outer));
    }

    private static void extract(@NotNull GuiGraphicsExtractor graphics, @NotNull Renderable renderable, @Nullable GuiMouseOverride outer, @NotNull GuiMouseOverride override) {
        GuiMouseOverrideHolder holder = (GuiMouseOverrideHolder)graphics;
        holder.setMouseOverride_Persephone(override);
        try {
            renderable.extractRenderState(graphics);
        } finally {
            holder.setMouseOverride_Persephone(outer);
        }
    }

}
