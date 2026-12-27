package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.input.MouseInput;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public class MixinMinecraft {

    @Inject(method = "resizeGui", at = @At("HEAD"))
    private void headResizeDisplay_Persephone(CallbackInfo info) {
        MouseInput.resetScreenMouseButtons();
    }

    @Inject(method = "runTick", at = @At("HEAD"))
    private void before_runTick_Persephone(CallbackInfo info) {
        ClientExecutor.INSTANCE.runTasks();
    }

}
