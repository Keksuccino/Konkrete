package de.keksuccino.persephone.mixin.mixins.neoforge.client;

import de.keksuccino.persephone.rendering.overlay.OverlayHooks;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public class MixinGui {

    // The screen layers of NeoForge change the open screen without setScreen. HEAD, so the new screen can give the focus to its own widgets after this.
    @Inject(method = {"pushScreenLayer", "popScreenLayerInternal"}, at = @At("HEAD"), remap = false)
    private void before_screenLayerChange_Persephone(CallbackInfo info) {
        OverlayHooks.onScreenChange();
    }

}
