package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ResourceLoadStateTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ResourceLoadStateTracker.class)
public class MixinResourceLoadStateTracker {

    @Inject(method = "startReload", at = @At("HEAD"))
    private void before_startReload_Persephone(CallbackInfo info) {
        if (this.isTrackerOfMinecraft_Persephone()) ClientHooks.RELOAD_START.run();
    }

    @Inject(method = "finishReload", at = @At("RETURN"))
    private void after_finishReload_Persephone(CallbackInfo info) {
        if (this.isTrackerOfMinecraft_Persephone()) ClientHooks.RELOAD_FINISH.run();
    }

    // Mods can create trackers for their own reloads
    @Unique
    private boolean isTrackerOfMinecraft_Persephone() {
        return ((AccessorMixinMinecraft)Minecraft.getInstance()).get_reloadStateTracker_Persephone() == (Object)this;
    }

}
