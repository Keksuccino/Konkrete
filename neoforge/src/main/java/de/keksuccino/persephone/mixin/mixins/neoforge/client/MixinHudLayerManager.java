package de.keksuccino.persephone.mixin.mixins.neoforge.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import de.keksuccino.persephone.hud.HudHooks;
import de.keksuccino.persephone.hud.trace.HudTrace;
import de.keksuccino.persephone.hud.trace.TraceNode;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.neoforged.neoforge.client.gui.HudLayer;
import net.neoforged.neoforge.client.gui.HudLayerManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * This class isn't a part of the public API of NeoForge, so it could be different in another version. That's why the hook is optional. Without it, parts of mods get found by their code instead of their layer.
 */
@Mixin(HudLayerManager.class)
public class MixinHudLayerManager {

    /** @reason The layers have IDs, which is the best way to recognize the parts of mods, see {@link HudHooks}. */
    @WrapOperation(method = "renderInner", at = @At(value = "INVOKE", target = "Lnet/neoforged/neoforge/client/gui/HudLayer;render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"), require = 0, expect = 0)
    private void wrap_layer_in_renderInner_Persephone(HudLayer instance, GuiGraphicsExtractor graphics, Operation<Void> original, @Local HudLayerManager.NamedLayer layer) {
        TraceNode before = HudHooks.enterLayer(layer.name());
        try {
            original.call(instance, graphics);
        } finally {
            HudTrace.exit(before);
        }
    }

}
