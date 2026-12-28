package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import de.keksuccino.persephone.rendering.GuiRenderAction;
import de.keksuccino.persephone.rendering.GuiRenderActionQueue;
import de.keksuccino.persephone.rendering.compat.FancyMenuRenderHooks;
import de.keksuccino.persephone.rendering.scissor.ScissorShape;
import de.keksuccino.persephone.rendering.scissor.ScissorShapes;
import de.keksuccino.persephone.window.GuiScale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.StagedVertexBuffer;
import net.minecraft.client.renderer.state.WindowRenderState;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;
import java.util.function.Supplier;

@Mixin(GuiRenderer.class)
public class MixinGuiRenderer {

    @Shadow @Final private List<?> draws;
    @Shadow @Nullable private StagedVertexBuffer.Draw previousDraw;

    @Unique private final GuiRenderActionQueue actions_Persephone = new GuiRenderActionQueue();
    // 0 if this renderer uses the whole scale of vanilla
    @Unique private double customGuiScale_Persephone;

    @Inject(method = "render", at = @At("HEAD"))
    private void before_render_Persephone(CallbackInfo info) {
        // Other mods can have their own GUI renderers with their own sizes, for example to draw into a texture, so the scale of the window only applies to the main one
        this.customGuiScale_Persephone = (GuiScale.isCustom() && this.isMainRenderer_Persephone()) ? GuiScale.get() : 0.0D;
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void after_render_Persephone(CallbackInfo info) {
        this.actions_Persephone.clear();
    }

    // ---------------------------------------- Render Actions ----------------------------------------

    /** @reason Makes vanilla start a new draw for every action, which it does if there is no previous one. It stays empty, see {@link GuiRenderActionQueue}. */
    @ModifyExpressionValue(method = "addElementToMesh", at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/render/GuiRenderer;previousDraw:Lnet/minecraft/client/renderer/StagedVertexBuffer$Draw;", opcode = Opcodes.GETFIELD, ordinal = 0))
    @Nullable
    private StagedVertexBuffer.Draw modify_previousDraw_in_addElementToMesh_Persephone(@Nullable StagedVertexBuffer.Draw previousDraw, @Local(argsOnly = true) GuiElementRenderState element) {
        return (element instanceof GuiRenderAction) ? null : previousDraw;
    }

    /** @reason Remembers where actions have to run, and cuts the vertices of elements in a rotated scissor to the shape of the scissor, see {@link ScissorShapes}. */
    @WrapOperation(method = "addElementToMesh", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/GuiElementRenderState;buildVertices(Lcom/mojang/blaze3d/vertex/VertexConsumer;)V"))
    private void wrap_buildVertices_in_addElementToMesh_Persephone(GuiElementRenderState element, VertexConsumer consumer, Operation<Void> original) {
        if (element instanceof GuiRenderAction action) {
            this.actions_Persephone.add(action, this.draws.size() - 1);
            // The next element must not add its vertices to the draw of the action
            this.previousDraw = null;
            return;
        }
        ScissorShape shape = ScissorShapes.getShape(element.scissorArea());
        if ((shape != null) && (consumer instanceof BufferBuilder builder)) {
            int firstVertex = ((AccessorMixinBufferBuilder)builder).get_vertices_Persephone();
            original.call(element, consumer);
            ScissorShapes.clipAddedVertices(builder, firstVertex, shape);
        } else {
            original.call(element, consumer);
        }
    }

    /** @reason Runs actions between the draws, which needs a new render pass for the draws after each action. Without actions, vanilla's own method runs once with everything. */
    @WrapMethod(method = "executeDrawRange")
    private void wrap_executeDrawRange_Persephone(Supplier<String> label, RenderTarget mainRenderTarget, GpuBufferSlice dynamicTransforms, int startIndex, int endIndex, Operation<Void> original) {
        this.actions_Persephone.execute(startIndex, endIndex, FancyMenuRenderHooks.NEED_EMPTY_DRAW_RANGES, (start, end) -> original.call(label, mainRenderTarget, dynamicTransforms, start, end));
    }

    // ---------------------------------------- Custom GUI Scale ----------------------------------------

    /** @reason Vanilla only knows whole scales, see {@link GuiScale}. */
    @ModifyArg(method = "draw", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Projection;setupOrtho(FFFFZ)V"), index = 2)
    private float modify_projectionWidth_in_draw_Persephone(float width) {
        return (this.customGuiScale_Persephone > 0.0D) ? (float)(getWindowState_Persephone().width / this.customGuiScale_Persephone) : width;
    }

    /** @reason Vanilla only knows whole scales, see {@link GuiScale}. */
    @ModifyArg(method = "draw", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/Projection;setupOrtho(FFFFZ)V"), index = 3)
    private float modify_projectionHeight_in_draw_Persephone(float height) {
        return (this.customGuiScale_Persephone > 0.0D) ? (float)(getWindowState_Persephone().height / this.customGuiScale_Persephone) : height;
    }

    // The edges have to be whole pixels, because vanilla calculates the size from them. With fractions, scissors next to each other would have a gap or overlap.

    // Vanilla only cuts scissors at the right and the bottom edge of the window. Text in rotated poses can have scissors that start outside of the other two edges, which would crash the game.

    /** @reason Vanilla only knows whole scales, see {@link GuiScale}, and doesn't cut scissors at the left edge of the window. */
    @ModifyVariable(method = "tryEnableScissor", at = @At("STORE"), ordinal = 0)
    private double modify_left_in_tryEnableScissor_Persephone(double left, @Local(argsOnly = true) ScreenRectangle rectangle) {
        return Math.max(0.0D, (this.customGuiScale_Persephone > 0.0D) ? Math.floor(rectangle.left() * this.customGuiScale_Persephone) : left);
    }

    /** @reason Vanilla only knows whole scales, see {@link GuiScale}, and doesn't cut scissors at the top edge of the window. */
    @ModifyVariable(method = "tryEnableScissor", at = @At("STORE"), ordinal = 1)
    private double modify_top_in_tryEnableScissor_Persephone(double top, @Local(argsOnly = true) ScreenRectangle rectangle) {
        return Math.max(0.0D, (this.customGuiScale_Persephone > 0.0D) ? Math.floor(rectangle.top() * this.customGuiScale_Persephone) : top);
    }

    /** @reason Vanilla only knows whole scales, see {@link GuiScale}. */
    @ModifyVariable(method = "tryEnableScissor", at = @At("STORE"), ordinal = 2)
    private double modify_right_in_tryEnableScissor_Persephone(double right, @Local(argsOnly = true) ScreenRectangle rectangle) {
        return (this.customGuiScale_Persephone > 0.0D) ? Math.min(Math.floor(rectangle.right() * this.customGuiScale_Persephone), getWindowState_Persephone().width) : right;
    }

    /** @reason Vanilla only knows whole scales, see {@link GuiScale}. */
    @ModifyVariable(method = "tryEnableScissor", at = @At("STORE"), ordinal = 3)
    private double modify_bottom_in_tryEnableScissor_Persephone(double bottom, @Local(argsOnly = true) ScreenRectangle rectangle) {
        return (this.customGuiScale_Persephone > 0.0D) ? Math.min(Math.floor(rectangle.bottom() * this.customGuiScale_Persephone), getWindowState_Persephone().height) : bottom;
    }

    @Unique
    private boolean isMainRenderer_Persephone() {
        // The game renderer is still NULL while it creates its own GUI renderer
        GameRenderer gameRenderer = Minecraft.getInstance().gameRenderer;
        return (gameRenderer != null) && (((AccessorMixinGameRenderer)gameRenderer).get_guiRenderer_Persephone() == (Object)this);
    }

    @Unique
    private static WindowRenderState getWindowState_Persephone() {
        return Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState;
    }

}
