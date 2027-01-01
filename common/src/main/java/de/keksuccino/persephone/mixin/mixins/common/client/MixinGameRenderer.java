package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.PipelineBuilder;
import com.mojang.blaze3d.pipeline.PipelineCache;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.persephone.hud.HudHooks;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.rendering.FallbackShaderSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.GlobalSettingsUniform;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class MixinGameRenderer {

    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private GlobalSettingsUniform globalSettingsUniform;

    /**
     * @reason Vanilla sets the Globals uniform when it renders the first frame, but the texture atlases already need it when they get filled. If the resources are loaded before the first frame,
     * which happens if the mods need long to initialize, the game crashes with a missing uniform or removes all resource packs. The first frame replaces these values.
     */
    @Inject(method = "<init>", at = @At("TAIL"))
    private void after_init_Persephone(CallbackInfo info) {
        if (RenderSystem.getGlobalSettingsUniform() != null) return;
        Window window = this.minecraft.getWindow();
        Options options = this.minecraft.options;
        this.globalSettingsUniform.update(window.getWidth(), window.getHeight(), options.glintStrength().get(), 0L, 0.0F, options.getMenuBackgroundBlurriness(), Vec3.ZERO, false);
    }

    /** @reason Lets pipelines of mods work before the resources are loaded, see {@link FallbackShaderSource}. */
    @WrapOperation(method = "preloadUiShader", at = @At(value = "NEW", target = "(Lcom/mojang/blaze3d/pipeline/PipelineBuilder;Lcom/mojang/blaze3d/pipeline/ShaderSource;)Lcom/mojang/blaze3d/pipeline/PipelineCache;"))
    private static PipelineCache wrap_new_PipelineCache_in_preloadUiShader_Persephone(PipelineBuilder pipelineBuilder, ShaderSource shaderSource, Operation<PipelineCache> original) {
        return original.call(pipelineBuilder, FallbackShaderSource.forClient(shaderSource));
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void before_render_Persephone(CallbackInfo info) {
        ClientHooks.RENDER_START.run();
    }

    // Not inside of the GUI, because mods can wrap its whole method, and what they draw there belongs to them

    /** @reason Starts a new frame for all parts of the HUD, see {@link HudHooks}. */
    @Inject(method = "extract", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;extractRenderState(Lnet/minecraft/client/DeltaTracker;ZZ)V"))
    private void before_gui_in_extract_Persephone(CallbackInfo info) {
        HudHooks.beforeGui();
    }

    /** @reason Some mods still add things to the GUI until right before this, see {@link HudHooks}. */
    @Inject(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V", shift = At.Shift.AFTER))
    private void after_gui_in_render_Persephone(CallbackInfo info) {
        HudHooks.afterGui();
    }

}
