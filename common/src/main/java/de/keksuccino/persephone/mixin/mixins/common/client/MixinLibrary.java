package de.keksuccino.persephone.mixin.mixins.common.client;

import com.mojang.blaze3d.audio.DeviceList;
import com.mojang.blaze3d.audio.Library;
import de.keksuccino.persephone.media.video.player.OpenAlContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Library.class)
public class MixinLibrary {

    @Shadow private long currentDevice;
    @Shadow private boolean supportsDisconnections;

    // Not reached if there is no working audio device, because the method throws an exception then
    @Inject(method = "init", at = @At("RETURN"))
    private void after_init_Persephone(String preferredDevice, DeviceList currentDevices, boolean useHrtf, CallbackInfo info) {
        OpenAlContext.afterCreate(this.currentDevice, this.supportsDisconnections);
    }

    /** @reason The audio of videos has to get freed before its OpenAL context gets destroyed. That also happens without a reload, when the game closes or crashes. */
    @Inject(method = "cleanup", at = @At("HEAD"))
    private void before_cleanup_Persephone(CallbackInfo info) {
        OpenAlContext.beforeDestroy();
    }

}
