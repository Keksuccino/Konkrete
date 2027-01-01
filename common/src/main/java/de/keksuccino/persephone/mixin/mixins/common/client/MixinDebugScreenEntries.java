package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.hud.HudDebugView;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntry;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DebugScreenEntries.class)
public class MixinDebugScreenEntries {

    @Inject(method = "bootstrap", at = @At("TAIL"))
    private static void after_bootstrap_Persephone(WritableRegistry<DebugScreenEntry> registry, CallbackInfo info) {
        Registry.register(registry, HudDebugView.KEY, new HudDebugView());
    }

}
