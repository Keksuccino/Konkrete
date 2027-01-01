package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.sugar.Local;
import de.keksuccino.persephone.event.client.ScreenEvents;
import de.keksuccino.persephone.rendering.overlay.OverlayHooks;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Gui.class)
public class MixinGui {

    // Both loaders draw the screen with a different call, so the hooks before and after it use the vanilla code around it. This also keeps the overlays above everything that mods add to the screen with the events of the loaders.

    @Inject(method = "extractRenderState", at = @At(value = "INVOKE_STRING", target = "Lnet/minecraft/util/profiling/ProfilerFiller;push(Ljava/lang/String;)V", args = "ldc=screen", shift = At.Shift.AFTER))
    private void before_screen_in_extractRenderState_Persephone(DeltaTracker deltaTracker, boolean shouldRenderLevel, boolean resourcesLoaded, CallbackInfo info, @Local GuiGraphicsExtractor graphics) {
        OverlayHooks.beforeScreen(graphics);
    }

    // Vanilla only reads this field right after it drew the screen
    @Inject(method = "extractRenderState", at = @At(value = "FIELD", target = "Lnet/minecraft/SharedConstants;DEBUG_CURSOR_POS:Z", opcode = Opcodes.GETSTATIC))
    private void after_screen_in_extractRenderState_Persephone(DeltaTracker deltaTracker, boolean shouldRenderLevel, boolean resourcesLoaded, CallbackInfo info, @Local GuiGraphicsExtractor graphics) {
        OverlayHooks.afterScreen(graphics);
    }

    // Not HEAD, because NeoForge mods can still cancel the new screen there. Not later, because the new screen gives the focus to its own widgets when it gets initialized.
    @Inject(method = "setScreen", at = @At(value = "FIELD", target = "Lnet/minecraft/client/gui/Gui;screen:Lnet/minecraft/client/gui/screens/Screen;", opcode = Opcodes.PUTFIELD))
    private void before_screen_in_setScreen_Persephone(Screen screen, CallbackInfo info) {
        OverlayHooks.onScreenChange();
    }

    // At the very end, because listeners can open another screen, and vanilla doesn't touch the new one anymore at this point. RETURN instead of TAIL, because on NeoForge, the method also ends early if a mod cancels the new screen.
    @Inject(method = "setScreen", at = @At("RETURN"))
    private void after_setScreen_Persephone(Screen screen, CallbackInfo info) {
        ScreenEvents.onScreenChange((Gui)(Object)this);
    }

}
