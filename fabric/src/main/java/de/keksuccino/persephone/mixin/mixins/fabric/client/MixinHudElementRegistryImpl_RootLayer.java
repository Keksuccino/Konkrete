package de.keksuccino.persephone.mixin.mixins.fabric.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import de.keksuccino.persephone.hud.HudHooks;
import de.keksuccino.persephone.hud.trace.HudTrace;
import de.keksuccino.persephone.hud.trace.TraceNode;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.impl.client.rendering.hud.HudElementRegistryImpl;
import net.fabricmc.fabric.impl.client.rendering.hud.HudLayer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * This class isn't a part of the public API of Fabric, so it could be different in another version. That's why the hook is optional. Without it, parts of mods get found by their code instead of their layer.
 */
@Mixin(HudElementRegistryImpl.RootLayer.class)
public class MixinHudElementRegistryImpl_RootLayer {

    /** @reason The layers have IDs, which is the best way to recognize the parts of mods, see {@link HudHooks}. */
    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE", target = "Lnet/fabricmc/fabric/api/client/rendering/v1/hud/HudElement;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"), require = 0, expect = 0)
    private void wrap_element_in_extractRenderState_Persephone(HudElement element, GuiGraphicsExtractor graphics, Operation<Void> original, @Local HudLayer layer) {
        TraceNode before = HudHooks.enterLayer(layer.id());
        try {
            original.call(element, graphics);
        } finally {
            HudTrace.exit(before);
        }
    }

}
