package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import de.keksuccino.persephone.hud.HudHooks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
public class MixinHud {

    /** @reason Everything after this is above the screen, so parts of the HUD must not get moved there, see {@link HudHooks}. */
    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void after_extractRenderState_Persephone(GuiGraphicsExtractor graphics, CallbackInfo info) {
        HudHooks.afterHud(graphics);
    }

    /** @reason Every effect is a part of its own, but they all get drawn by the same code. */
    @ModifyExpressionValue(method = "extractEffects", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/effect/MobEffectInstance;getEffect()Lnet/minecraft/core/Holder;"))
    private Holder<MobEffect> modify_getEffect_in_extractEffects_Persephone(Holder<MobEffect> effect) {
        HudHooks.onEffect(effect);
        return effect;
    }

}
