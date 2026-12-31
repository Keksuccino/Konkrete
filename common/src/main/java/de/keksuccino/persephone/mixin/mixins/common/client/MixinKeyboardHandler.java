package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import de.keksuccino.persephone.input.CharacterInputEvent;
import de.keksuccino.persephone.input.InputDispatcher;
import de.keksuccino.persephone.input.KeyInputEvent;
import de.keksuccino.persephone.rendering.overlay.OverlayHooks;
import net.minecraft.client.KeyboardHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.PreeditEvent;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Passes the input to {@link InputDispatcher}. See {@link MixinMouseHandler} for why the event is a shared local variable and why the priority has to stay below the one of Fabric API.
 */
@Mixin(value = KeyboardHandler.class, priority = 900)
public class MixinKeyboardHandler {

    // Comes after vanilla's check for the right window. Consumed keys still have to count as input there, otherwise the game would lower its frame rate while the user types.
    @Inject(method = "keyPress", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/FramerateLimitTracker;onInputReceived()V", shift = At.Shift.AFTER), cancellable = true)
    private void after_onInputReceived_in_keyPress_Persephone(long windowHandle, int action, KeyEvent event, CallbackInfo info, @Share("input") LocalRef<KeyInputEvent> input) {
        KeyInputEvent inputEvent = InputDispatcher.startKey(action, event);
        input.set(inputEvent);
        if (InputDispatcher.isConsumed(inputEvent)) info.cancel();
    }

    @WrapOperation(method = "keyPress", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;keyPressed(Lnet/minecraft/client/input/KeyEvent;)Z"))
    private boolean wrap_keyPressed_in_keyPress_Persephone(Screen screen, KeyEvent event, Operation<Boolean> original, @Share("input") LocalRef<KeyInputEvent> input) {
        return InputDispatcher.trackScreen(input.get(), original.call(screen, event));
    }

    @WrapOperation(method = "keyPress", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;keyReleased(Lnet/minecraft/client/input/KeyEvent;)Z"))
    private boolean wrap_keyReleased_in_keyPress_Persephone(Screen screen, KeyEvent event, Operation<Boolean> original, @Share("input") LocalRef<KeyInputEvent> input) {
        return InputDispatcher.trackScreen(input.get(), original.call(screen, event));
    }

    @Inject(method = "keyPress", at = @At("RETURN"))
    private void after_keyPress_Persephone(long windowHandle, int action, KeyEvent event, CallbackInfo info, @Share("input") LocalRef<KeyInputEvent> input) {
        InputDispatcher.finish(input.get());
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void before_charTyped_Persephone(long windowHandle, CharacterEvent event, CallbackInfo info, @Share("input") LocalRef<CharacterInputEvent> input) {
        CharacterInputEvent inputEvent = InputDispatcher.startCharacter(windowHandle, event);
        input.set(inputEvent);
        if (InputDispatcher.isConsumed(inputEvent)) info.cancel();
    }

    @WrapOperation(method = "charTyped", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;charTyped(Lnet/minecraft/client/input/CharacterEvent;)Z"))
    private boolean wrap_charTyped_in_charTyped_Persephone(Screen screen, CharacterEvent event, Operation<Boolean> original, @Share("input") LocalRef<CharacterInputEvent> input) {
        return InputDispatcher.trackScreen(input.get(), original.call(screen, event));
    }

    @Inject(method = "charTyped", at = @At("RETURN"))
    private void after_charTyped_Persephone(long windowHandle, CharacterEvent event, CallbackInfo info, @Share("input") LocalRef<CharacterInputEvent> input) {
        InputDispatcher.finish(input.get());
    }

    /** @reason Shows unfinished text of input method editors in the active text field of an overlay instead of the one of the screen (see ScreenOverlays). */
    @WrapWithCondition(method = "textEditing", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyboardHandler;submitPreeditEvent(Lnet/minecraft/client/gui/components/events/GuiEventListener;Lnet/minecraft/client/input/PreeditEvent;)V"))
    private boolean wrap_submitPreeditEvent_in_textEditing_Persephone(GuiEventListener screen, @Nullable PreeditEvent event) {
        return !OverlayHooks.updatePreedit(event);
    }

}
