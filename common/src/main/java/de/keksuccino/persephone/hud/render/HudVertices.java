package de.keksuccino.persephone.hud.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinBufferBuilder;
import de.keksuccino.persephone.rendering.GuiRenderAction;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Changes the vertices of parts that look different, while vanilla builds the mesh of the GUI. Only gets used by the render thread.
 */
@ApiStatus.Internal
public final class HudVertices {

    private static final TransformingVertexConsumer TRANSFORMING_CONSUMER = new TransformingVertexConsumer();

    /** The one of the layer that vanilla goes through right now. NULL for almost everything. */
    @Nullable
    private static PartTransform transform;

    private HudVertices() {
    }

    /**
     * Gets called when vanilla starts with a layer.
     */
    public static void setLayer(@NotNull HudStratum layer) {
        transform = layer.getTransform_Persephone();
    }

    public static void clearLayer() {
        transform = null;
    }

    /**
     * Returns the scissor that something in the current layer really needs.
     */
    @Nullable
    public static ScreenRectangle transformScissor(@Nullable ScreenRectangle scissor) {
        return (transform != null) ? transform.transformScissor(scissor) : scissor;
    }

    /**
     * Returns what an action in the current layer really has to do, or NULL if nothing of it is visible.
     */
    @Nullable
    public static GuiRenderAction transformAction(@NotNull GuiRenderAction action) {
        return (transform != null) ? transform.transformAction(action) : action;
    }

    /**
     * Returns the consumer that an element has to add its vertices to. Call {@link #finish} afterwards.
     *
     * @param consumer either the buffer, or something of another mod that is in front of it
     */
    @NotNull
    public static VertexConsumer start(@NotNull VertexConsumer consumer) {
        return ((transform == null) || (consumer instanceof BufferBuilder)) ? consumer : TRANSFORMING_CONSUMER.with(consumer, transform);
    }

    /**
     * Changes the vertices of an element if the current layer needs that.
     *
     * @param draw the draw that the element belongs to
     * @param consumer the same one as for {@link #start}
     * @param firstVertex how many vertices the buffer had before the element
     */
    public static void finish(@NotNull GuiElementRenderState element, @NotNull Object draw, @NotNull VertexConsumer consumer, @NotNull BufferBuilder buffer, int firstVertex) {
        boolean hasVertices = ((AccessorMixinBufferBuilder)buffer).get_vertices_Persephone() > firstVertex;
        if ((transform != null) && hasVertices) VertexPatcher.patch(buffer, firstVertex, transform, FadeMode.of(element.pipeline().pipeline()), consumer instanceof BufferBuilder);
        GpuMeshes.onElement(element, draw, transform, hasVertices);
    }

    /**
     * True if an element can't be in the same draw as the one before it, see {@link GpuMeshes}.
     */
    public static boolean needsOwnDraw(@NotNull GuiElementRenderState element) {
        return GpuMeshes.needsOwnDraw(element, transform);
    }

}
