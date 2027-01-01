package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.keksuccino.persephone.hud.HudHooks;
import de.keksuccino.persephone.hud.render.HudStrata;
import de.keksuccino.persephone.hud.render.HudStratum;
import de.keksuccino.persephone.hud.render.HudVertices;
import de.keksuccino.persephone.rendering.blur.VanillaMenuBlur;
import net.minecraft.client.renderer.state.gui.BlitRenderState;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.state.gui.GuiItemRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.GuiTextRenderState;
import net.minecraft.client.renderer.state.gui.ScreenArea;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;
import java.util.function.Consumer;

// The low priority lets the hooks at the start of the methods run before the ones of other mods. Some of these keep what gets added and add it again later, so afterwards, nobody would know where it came from.
@Mixin(value = GuiRenderState.class, priority = 100)
public abstract class MixinGuiRenderState implements HudStrata {

    @Shadow @Final private List<?> strata;
    @Shadow private int firstStratumAfterBlur;

    @Shadow
    public abstract void nextStratum();

    /** @reason Lets screens get rendered without their blur, because the game crashes if two screens want one in the same frame, see {@link VanillaMenuBlur}. */
    @Inject(method = "blurBeforeThisStratum", at = @At("HEAD"), cancellable = true)
    private void cancel_blurBeforeThisStratum_Persephone(CallbackInfo info) {
        if (VanillaMenuBlur.isBlocked()) info.cancel();
    }

    // ---------------------------------------- HUD Parts ----------------------------------------

    /** @reason Finds out which part of the HUD this belongs to, and hides it if the part is hidden, see {@link HudHooks}. */
    @Inject(method = "addItem", at = @At("HEAD"), cancellable = true)
    private void before_addItem_Persephone(GuiItemRenderState state, CallbackInfo info) {
        this.onDraw_Persephone(state, false, info);
    }

    /** @reason Same as for items. */
    @Inject(method = "addText", at = @At("HEAD"), cancellable = true)
    private void before_addText_Persephone(GuiTextRenderState state, CallbackInfo info) {
        this.onDraw_Persephone(state, false, info);
    }

    /** @reason Same as for items. */
    @Inject(method = "addPicturesInPictureState", at = @At("HEAD"), cancellable = true)
    private void before_addPicturesInPictureState_Persephone(PictureInPictureRenderState state, CallbackInfo info) {
        this.onDraw_Persephone(state, false, info);
    }

    /** @reason Same as for items. */
    @Inject(method = "addGuiElement", at = @At("HEAD"), cancellable = true)
    private void before_addGuiElement_Persephone(GuiElementRenderState state, CallbackInfo info) {
        this.onDraw_Persephone(state, false, info);
    }

    /** @reason Same as for items. Vanilla only uses this while it renders, but mods can call it too. */
    @Inject(method = "addBlitToCurrentLayer", at = @At("HEAD"), cancellable = true)
    private void before_addBlitToCurrentLayer_Persephone(BlitRenderState state, CallbackInfo info) {
        this.onDraw_Persephone(state, true, info);
    }

    /** @reason Same as for items. Vanilla only uses this while it renders, but mods can call it too. */
    @Inject(method = "addGlyphToCurrentLayer", at = @At("HEAD"), cancellable = true)
    private void before_addGlyphToCurrentLayer_Persephone(GuiElementRenderState state, CallbackInfo info) {
        this.onDraw_Persephone(state, true, info);
    }

    /** @reason Tells {@link HudVertices} which layer the things are in that vanilla goes through. */
    @WrapOperation(method = "traverse(Ljava/util/function/Consumer;Lnet/minecraft/client/renderer/state/gui/GuiRenderState$TraverseRange;)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/state/gui/GuiRenderState;traverse(Lnet/minecraft/client/renderer/state/gui/GuiRenderState$Node;Ljava/util/function/Consumer;)V"))
    private void wrap_traverse_Persephone(GuiRenderState instance, @Coerce Object stratum, Consumer<?> consumer, Operation<Void> original) {
        HudVertices.setLayer((HudStratum)stratum);
        original.call(instance, stratum, consumer);
        HudVertices.clearLayer();
    }

    @Unique
    private void onDraw_Persephone(ScreenArea content, boolean alwaysVisible, CallbackInfo info) {
        if (!HudHooks.onDraw(this, content, alwaysVisible)) info.cancel();
    }

    @Unique
    @Override
    @NotNull
    @SuppressWarnings("unchecked")
    public List<HudStratum> getStrata_Persephone() {
        return (List<HudStratum>)this.strata;
    }

    @Unique
    @Override
    public void nextStratum_Persephone() {
        this.nextStratum();
    }

    @Unique
    @Override
    public int getFirstStratumAfterBlur_Persephone() {
        return this.firstStratumAfterBlur;
    }

    @Unique
    @Override
    public void setFirstStratumAfterBlur_Persephone(int index) {
        this.firstStratumAfterBlur = index;
    }

}
