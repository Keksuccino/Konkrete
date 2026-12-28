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
 * <p>All calls can be nested. While {@link GuiGraphicsExtractor#extractWithoutMouse(Runnable)} is active, the position always stays {@code -1}.
 * This only changes what gets drawn. Clicks have to get converted on their own, for example with a {@link de.keksuccino.persephone.rendering.transform.RotatedHitbox}.</p>
 */
public final class GuiMouse {

    private GuiMouse() {
    }

    /**
     * Maps the mouse into the current pose, so everything in the action reacts to the mouse exactly where it shows up on the screen. This also applies to {@link GuiGraphicsExtractor#containsPointInScissor(int, int)}.
     */
    public static void extractInPose(@NotNull GuiGraphicsExtractor graphics, @NotNull Runnable extraction) {
        extractInPose(graphics, ignored -> extraction.run());
    }

    /**
     * Same as {@link #extractInPose(GuiGraphicsExtractor, Runnable)}, but for a single widget or screen.
     */
    public static void extractInPose(@NotNull GuiGraphicsExtractor graphics, @NotNull Renderable renderable) {
        GuiMouseOverride outer = ((GuiMouseOverrideHolder)graphics).getMouseOverride_Persephone();
        extract(graphics, renderable, outer, GuiMouseOverride.ofPose(graphics.mouseX(), graphics.mouseY(), new Matrix3x2f(graphics.pose()), outer));
    }

    /**
     * Everything in the action sees the mouse at the given position.
     */
    public static void extractWithMouse(@NotNull GuiGraphicsExtractor graphics, int mouseX, int mouseY, @NotNull Runnable extraction) {
        extractWithMouse(graphics, mouseX, mouseY, ignored -> extraction.run());
    }

    /**
     * Same as {@link #extractWithMouse(GuiGraphicsExtractor, int, int, Runnable)}, but for a single widget or screen.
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
