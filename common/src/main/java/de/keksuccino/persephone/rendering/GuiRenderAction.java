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
 * <ul>
 *     <li>An action only runs in the frame it got added in, so add it again in every frame.</li>
 *     <li>Minecraft draws the whole GUI after all screens and widgets told it what they want to draw. So the action has to remember everything it needs, like a copy of the pose and the scissor.</li>
 *     <li>It must not draw outside of its {@link #bounds()}. Minecraft only keeps the order of elements that overlap with them. All other elements can get drawn before or after the
 *     action, no matter when they got added.</li>
 *     <li>If the action also reads pixels next to its bounds, like a blur does, call {@link net.minecraft.client.gui.GuiGraphicsExtractor#nextStratum()} right before and right after adding it. Then
 *     everything that got added before it is really below it, and everything after it is above.</li>
 *     <li>Every action splits the render pass of the GUI, which costs some performance, so one action that does more is better than many small ones.</li>
 * </ul>
 */
public interface GuiRenderAction extends GuiElementRenderState {

    /**
     * Does the work on the GPU. Runs once, in the render thread, while no render pass is open. It has to close its own render passes, and if it changes a global state of
     * {@link com.mojang.blaze3d.systems.RenderSystem}, like the projection matrix, it has to restore it. Exceptions crash the game.
     *
     * <p>Render passes and their scissors use pixels that start at the bottom left, while {@link #bounds()} and the scissors of the GUI use GUI units that start at the top left. So they have to get
     * converted with {@link de.keksuccino.persephone.window.GuiScale#get()}:</p>
     *
     * <pre>{@code
     * RenderTarget target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
     * double scale = GuiScale.get();
     * int left = Math.max(0, (int)(bounds.left() * scale));
     * int right = Math.min(target.width, (int)(bounds.right() * scale));
     * int bottom = Math.max(0, target.height - (int)(bounds.bottom() * scale));
     * int top = Math.min(target.height, target.height - (int)(bounds.top() * scale));
     * }</pre>
     *
     * <p>The limits are important, because scissors that are empty or reach outside of the target throw an exception.</p>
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
