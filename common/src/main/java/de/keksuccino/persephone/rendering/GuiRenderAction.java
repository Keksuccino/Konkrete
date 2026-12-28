package de.keksuccino.persephone.rendering;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Own GPU work that runs in the middle of the GUI, after everything below it got drawn and before everything above it, for example to blur what is already on the screen.
 *
 * <pre>{@code
 * record InvertColors(ScreenRectangle bounds) implements GuiRenderAction {
 *     public void execute() {
 *         // Create a render pass for the main render target and draw
 *     }
 * }
 *
 * ScreenRectangle bounds = GuiElements.getBounds(graphics.pose(), x, y, x + width, y + height, GuiElements.getScissor(graphics));
 * if (bounds != null) GuiElements.add(graphics, new InvertColors(bounds));
 * }</pre>
 *
 * <p>Minecraft draws the whole GUI after all screens and widgets told it what they want to draw, so the action has to remember everything it needs, like the pose and the scissor.
 * It must not draw outside of its {@link #bounds()}, because Minecraft uses them to decide what is above and what is below it.</p>
 *
 * <p>Every action splits the render pass of the GUI, which costs some performance, so one action that does more is better than many small ones.</p>
 */
public interface GuiRenderAction extends GuiElementRenderState {

    /**
     * Runs once, in the render thread, while no render pass is open. It has to close its own render passes, and if it changes a global state of
     * {@link com.mojang.blaze3d.systems.RenderSystem}, like the projection matrix, it has to restore it.
     */
    void execute();

    /** Actions have no vertices, so this never gets called. */
    @Override
    default void buildVertices(@NotNull VertexConsumer vertexConsumer) {
    }

    /** Only used to sort elements that don't overlap. */
    @Override
    @NotNull
    default GuiPipeline pipeline() {
        return GuiPipeline.DEFAULT;
    }

    /** Only used to sort elements that don't overlap. */
    @Override
    @NotNull
    default TextureSetup textureSetup() {
        return TextureSetup.noTexture();
    }

    /** Only used to sort elements that don't overlap. The action has to apply a scissor itself. */
    @Override
    @Nullable
    default ScreenRectangle scissorArea() {
        return null;
    }

}
