package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.rendering.blur.VanillaMenuBlur;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GuiRenderState.class)
public class MixinGuiRenderState {

    /** @reason Lets screens get rendered without their blur, because the game crashes if two screens want one in the same frame, see {@link VanillaMenuBlur}. */
    @Inject(method = "blurBeforeThisStratum", at = @At("HEAD"), cancellable = true)
    private void cancel_blurBeforeThisStratum_Persephone(CallbackInfo info) {
        if (VanillaMenuBlur.isBlocked()) info.cancel();
    }

}
