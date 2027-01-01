package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.hud.HudHooks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.world.BossEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BossHealthOverlay.class)
public class MixinBossHealthOverlay {

    /** @reason Every boss bar is a part of its own, but they all get drawn by the same code. */
    @Inject(method = "extractBar(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IILnet/minecraft/world/BossEvent;)V", at = @At("HEAD"))
    private void before_extractBar_Persephone(GuiGraphicsExtractor graphics, int x, int y, BossEvent event, CallbackInfo info) {
        HudHooks.onBossBar();
    }

}
