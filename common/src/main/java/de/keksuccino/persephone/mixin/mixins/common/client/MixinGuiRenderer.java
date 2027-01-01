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
import com.mojang.renderpearl.api.commands.RenderPass;
import de.keksuccino.persephone.hud.HudHooks;
import de.keksuccino.persephone.hud.render.GpuMeshes;
import de.keksuccino.persephone.hud.render.HudVertices;
import de.keksuccino.persephone.rendering.GuiMeshBuilder;
import de.keksuccino.persephone.rendering.GuiRenderAction;
import de.keksuccino.persephone.rendering.GuiRenderActionQueue;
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
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;
import java.util.function.Supplier;

// The low priority makes the hook for the vertices run inside of the ones of other mods, so they see where the parts of the HUD really are. Gnetum needs that, because it only keeps the areas with content.
@Mixin(value = GuiRenderer.class, priority = 500)
public class MixinGuiRenderer {

    @Shadow @Final private List<?> draws;
    @Shadow @Final private StagedVertexBuffer vertexBuffer;
    @Shadow @Nullable private StagedVertexBuffer.Draw previousDraw;
    @Shadow @Final private GuiRenderState renderState;

    @Unique private final GuiRenderActionQueue actions_Persephone = new GuiRenderActionQueue();
    // 0 if this renderer uses the whole scale of vanilla
    @Unique private double customGuiScale_Persephone;

    @Inject(method = "render", at = @At("HEAD"))
    private void before_render_Persephone(CallbackInfo info) {
        // Other mods can have their own GUI renderers with their own sizes, for example to draw into a texture, so the scale of the window only applies to the main one
        boolean main = this.isMainRenderer_Persephone();
        this.customGuiScale_Persephone = (GuiScale.isCustom() && main) ? GuiScale.get() : 0.0D;
        if (main) HudHooks.beforeRender(this.renderState);
        GpuMeshes.startFrame();
    }

    @Inject(method = "render", at = @At("TAIL"))
    private void after_render_Persephone(CallbackInfo info) {
        this.actions_Persephone.clear();
        if (this.isMainRenderer_Persephone()) HudHooks.afterRender();
    }

    // ---------------------------------------- Render Actions ----------------------------------------

    /** @reason Makes vanilla start a new draw for every action, which it does if there is no previous one. It stays empty, see {@link GuiRenderActionQueue}. The same for things that {@link GpuMeshes} has to change. */
    @ModifyExpressionValue(method = "addElementToMesh", at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/render/GuiRenderer;previousDraw:Lnet/minecraft/client/renderer/StagedVertexBuffer$Draw;", opcode = Opcodes.GETFIELD, ordinal = 0))
    @Nullable
    private StagedVertexBuffer.Draw modify_previousDraw_in_addElementToMesh_Persephone(@Nullable StagedVertexBuffer.Draw previousDraw, @Local(argsOnly = true) GuiElementRenderState element) {
        return ((element instanceof GuiRenderAction) || HudVertices.needsOwnDraw(element)) ? null : previousDraw;
    }

    /** @reason Moves the scissors of changed parts of the HUD together with the part, see {@link HudVertices}. */
    @ModifyExpressionValue(method = "addElementToMesh", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/GuiElementRenderState;scissorArea()Lnet/minecraft/client/gui/navigation/ScreenRectangle;"))
    @Nullable
    private ScreenRectangle modify_scissorArea_in_addElementToMesh_Persephone(@Nullable ScreenRectangle scissor) {
        return HudVertices.transformScissor(scissor);
    }

    /** @reason Remembers where actions have to run, changes the vertices of changed parts of the HUD, and cuts the vertices of elements in a rotated scissor to the shape of the scissor, see {@link ScissorShapes}. */
    @WrapOperation(method = "addElementToMesh", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/GuiElementRenderState;buildVertices(Lcom/mojang/blaze3d/vertex/VertexConsumer;)V"))
    private void wrap_buildVertices_in_addElementToMesh_Persephone(GuiElementRenderState element, VertexConsumer consumer, Operation<Void> original) {
        if (element instanceof GuiRenderAction action) {
            GuiRenderAction finalAction = HudVertices.transformAction(action);
            if (finalAction != null) this.actions_Persephone.add(finalAction, this.draws.size() - 1);
            // The next element must not add its vertices to the draw of the action
            this.previousDraw = null;
            return;
        }
        // Not the consumer, because it can be one of another mod that passes everything on to the real one
        if (!(this.vertexBuffer.getVertexBuilder(this.previousDraw) instanceof BufferBuilder buffer)) {
            original.call(element, consumer);
            return;
        }
        int firstVertex = ((AccessorMixinBufferBuilder)buffer).get_vertices_Persephone();
        GuiMeshBuilder.setCurrent(buffer);
        original.call(element, HudVertices.start(consumer));
        GuiMeshBuilder.setCurrent(null);
        HudVertices.finish(element, this.draws.getLast(), consumer, buffer, firstVertex);
        ScissorShape shape = ScissorShapes.getShape(HudVertices.transformScissor(element.scissorArea()));
        if (shape != null) ScissorShapes.clipAddedVertices(buffer, firstVertex, shape);
    }

    /** @reason Runs actions between the draws, which needs a new render pass for the draws after each action. Without actions, vanilla's own method runs once with everything. */
    @WrapMethod(method = "executeDrawRange")
    private void wrap_executeDrawRange_Persephone(Supplier<String> label, RenderTarget mainRenderTarget, GpuBufferSlice dynamicTransforms, int startIndex, int endIndex, Operation<Void> original) {
        GpuMeshes.upload();
        this.actions_Persephone.execute(startIndex, endIndex, (start, end) -> original.call(label, mainRenderTarget, dynamicTransforms, start, end));
    }

    /** @reason Moves parts of the HUD that have no vertices, see {@link GpuMeshes}. */
    @WrapOperation(method = "executeDrawRange", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;executeDraw(Lnet/minecraft/client/gui/render/GuiRenderer$Draw;Lcom/mojang/renderpearl/api/commands/RenderPass;)V"))
    private void wrap_executeDraw_in_executeDrawRange_Persephone(GuiRenderer instance, @Coerce Object draw, RenderPass pass, Operation<Void> original, @Local(argsOnly = true) GpuBufferSlice dynamicTransforms) {
        GpuBufferSlice changedTransforms = GpuMeshes.startDraw(draw);
        if (changedTransforms != null) pass.setUniform("DynamicTransforms", changedTransforms);
        original.call(instance, draw, pass);
        if (changedTransforms == null) return;
        pass.setUniform("DynamicTransforms", dynamicTransforms);
        GpuMeshes.finishDraw();
    }

    /** @reason Same as for the draws. */
    @ModifyVariable(method = "tryEnableScissor", at = @At("HEAD"), argsOnly = true)
    private ScreenRectangle modify_rectangle_in_tryEnableScissor_Persephone(ScreenRectangle rectangle) {
        return GpuMeshes.transformScissor(rectangle);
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
