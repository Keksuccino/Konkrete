package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import de.keksuccino.persephone.hud.HudDebugView;
import net.minecraft.client.gui.components.DebugScreenOverlay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(DebugScreenOverlay.class)
public class MixinDebugScreenOverlay {

    /** @reason Many mods hide their HUD while the debug screen is there, and the view for HUD parts has to show exactly these. It doesn't need the debug screen, because it has no text in there. */
    @ModifyReturnValue(method = "showDebugScreen", at = @At("RETURN"))
    private boolean wrap_return_in_showDebugScreen_Persephone(boolean original) {
        return original && !HudDebugView.isOnlyDebugOption();
    }

}
