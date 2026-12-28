package de.keksuccino.persephone.mixin.mixins.common.client;

import com.mojang.blaze3d.platform.SDLEventHandler;
import de.keksuccino.persephone.input.FileDrag;
import de.keksuccino.persephone.input.MouseInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SDLEventHandler.class)
public class MixinSDLEventHandler {

    // SDL starts every drag with this event, before any file gets dropped
    @Inject(method = "handleDropBeginEvent", at = @At("HEAD"))
    private void before_handleDropBeginEvent_Persephone(CallbackInfo info) {
        FileDrag.start();
    }

    // SDL ends every drag with this event, also if the files left the window without getting dropped
    @Inject(method = "handleDropCompleteEvent", at = @At("HEAD"))
    private void before_handleDropCompleteEvent_Persephone(CallbackInfo info) {
        FileDrag.stop();
    }

    // The thrown away events can include the release of a mouse button
    @Inject(method = "flushInputEvents", at = @At("RETURN"))
    private void after_flushInputEvents_Persephone(CallbackInfo info) {
        MouseInput.removeReleasedButtons();
    }

}
