package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import de.keksuccino.persephone.input.FileDropInputEvent;
import de.keksuccino.persephone.input.InputDispatcher;
import de.keksuccino.persephone.input.MouseButtonInputEvent;
import de.keksuccino.persephone.input.MouseDragInputEvent;
import de.keksuccino.persephone.input.MouseInput;
import de.keksuccino.persephone.input.MouseMoveInputEvent;
import de.keksuccino.persephone.input.MouseScrollInputEvent;
import de.keksuccino.persephone.window.OffscreenTestClient;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import org.jetbrains.annotations.Nullable;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Passes the input to {@link InputDispatcher}, which explains the steps. The event has to stay in a shared local variable and never in a field, because a listener or a screen can
 * send new input to the same method while it still handles the current one.
 *
 * <p>The priority is below the one of Fabric API. This way, the wrapped screen calls are inside of the ones of Fabric API, so an input that a Fabric event cancels never counts as one that reached the screen.</p>
 */
@Mixin(value = MouseHandler.class, priority = 900)
public class MixinMouseHandler {

    @Shadow private double accumulatedDX;
    @Shadow private double accumulatedDY;
    @Shadow @Nullable private MouseButtonInfo activeButton;

    // Buttons

    // Comes before everything that can cancel the input, like NeoForge's own event, so the state is always right
    @Inject(method = "onButton", at = @At("HEAD"))
    private void before_onButton_Persephone(long windowHandle, MouseButtonInfo button, int action, CallbackInfo info) {
        if (InputDispatcher.isGameWindow(windowHandle)) MouseInput.trackButton(button.button(), action);
    }

    // Must not come earlier. Vanilla remembers the pressed button right before this, and without that, there would be no drag events for a press that got consumed.
    @Inject(method = "onButton", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;overlay()Lnet/minecraft/client/gui/screens/Overlay;", ordinal = 0), cancellable = true)
    private void before_overlay_in_onButton_Persephone(long windowHandle, MouseButtonInfo button, int action, CallbackInfo info, @Share("input") LocalRef<MouseButtonInputEvent> input) {
        MouseButtonInputEvent event = InputDispatcher.startMouseButton(action, button);
        input.set(event);
        if (InputDispatcher.isConsumed(event)) info.cancel();
    }

    @WrapOperation(method = "onButton", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z"))
    private boolean wrap_mouseClicked_in_onButton_Persephone(Screen screen, MouseButtonEvent event, boolean doubleClick, Operation<Boolean> original, @Share("input") LocalRef<MouseButtonInputEvent> input) {
        return InputDispatcher.trackScreen(input.get(), original.call(screen, event, doubleClick));
    }

    @WrapOperation(method = "onButton", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;mouseReleased(Lnet/minecraft/client/input/MouseButtonEvent;)Z"))
    private boolean wrap_mouseReleased_in_onButton_Persephone(Screen screen, MouseButtonEvent event, Operation<Boolean> original, @Share("input") LocalRef<MouseButtonInputEvent> input) {
        return InputDispatcher.trackScreen(input.get(), original.call(screen, event));
    }

    @Inject(method = "onButton", at = @At("RETURN"))
    private void after_onButton_Persephone(long windowHandle, MouseButtonInfo button, int action, CallbackInfo info, @Share("input") LocalRef<MouseButtonInputEvent> input) {
        InputDispatcher.finish(input.get());
    }

    // Scrolling

    // The captured local variables are scaledXOffset and scaledYOffset, which come after both parameters and scrollSensitivity
    @Inject(method = "onScroll", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;overlay()Lnet/minecraft/client/gui/screens/Overlay;", ordinal = 0), cancellable = true)
    private void before_overlay_in_onScroll_Persephone(long windowHandle, double offsetX, double offsetY, CallbackInfo info, @Local(ordinal = 3) double scaledOffsetX, @Local(ordinal = 4) double scaledOffsetY, @Share("input") LocalRef<MouseScrollInputEvent> input) {
        MouseScrollInputEvent event = InputDispatcher.startMouseScroll(scaledOffsetX, scaledOffsetY);
        input.set(event);
        if (InputDispatcher.isConsumed(event)) info.cancel();
    }

    @WrapOperation(method = "onScroll", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;mouseScrolled(DDDD)Z"))
    private boolean wrap_mouseScrolled_in_onScroll_Persephone(Screen screen, double mouseX, double mouseY, double deltaX, double deltaY, Operation<Boolean> original, @Share("input") LocalRef<MouseScrollInputEvent> input) {
        return InputDispatcher.trackScreen(input.get(), original.call(screen, mouseX, mouseY, deltaX, deltaY));
    }

    @Inject(method = "onScroll", at = @At("RETURN"))
    private void after_onScroll_Persephone(long windowHandle, double offsetX, double offsetY, CallbackInfo info, @Share("input") LocalRef<MouseScrollInputEvent> input) {
        InputDispatcher.finish(input.get());
    }

    // Movement

    // Vanilla only gets here if the mouse moved and the window has the focus
    @Inject(method = "handleAccumulatedMovement", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/FramerateLimitTracker;onInputReceived()V", shift = At.Shift.AFTER), cancellable = true)
    private void after_onInputReceived_in_handleAccumulatedMovement_Persephone(CallbackInfo info, @Share("move") LocalRef<MouseMoveInputEvent> move) {
        MouseMoveInputEvent event = InputDispatcher.startMouseMove(this.accumulatedDX, this.accumulatedDY);
        move.set(event);
        if (!InputDispatcher.isConsumed(event)) return;
        // Vanilla does this at the end of the method. Without it, the consumed movement would come back in the next frame.
        this.accumulatedDX = 0.0D;
        this.accumulatedDY = 0.0D;
        info.cancel();
    }

    @WrapOperation(method = "handleAccumulatedMovement", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;mouseMoved(DD)V"))
    private void wrap_mouseMoved_in_handleAccumulatedMovement_Persephone(Screen screen, double mouseX, double mouseY, Operation<Void> original, @Share("move") LocalRef<MouseMoveInputEvent> move) {
        original.call(screen, mouseX, mouseY);
        InputDispatcher.trackScreen(move.get(), false);
    }

    /**
     * @reason Lets listeners consume a drag. Vanilla reads this field once per frame while a button is held, to only send a drag to the screen if the value is above 0.
     * Hooking in here instead of at the call of the screen also skips NeoForge's event for the drag, so a consumed one doesn't reach anybody on both loaders.
     */
    @ModifyExpressionValue(method = "handleAccumulatedMovement", at = @At(value = "FIELD", target = "Lnet/minecraft/client/MouseHandler;mousePressedTime:D", opcode = Opcodes.GETFIELD))
    private double modify_mousePressedTime_in_handleAccumulatedMovement_Persephone(double mousePressedTime, @Share("drag") LocalRef<MouseDragInputEvent> drag) {
        // The button can be gone already if the screen or a listener changed it while handling the movement
        if ((mousePressedTime <= 0.0D) || (this.activeButton == null)) return mousePressedTime;
        MouseDragInputEvent event = InputDispatcher.startMouseDrag(this.activeButton, this.accumulatedDX, this.accumulatedDY);
        drag.set(event);
        return InputDispatcher.isConsumed(event) ? 0.0D : mousePressedTime;
    }

    @WrapOperation(method = "handleAccumulatedMovement", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;mouseDragged(Lnet/minecraft/client/input/MouseButtonEvent;DD)Z"))
    private boolean wrap_mouseDragged_in_handleAccumulatedMovement_Persephone(Screen screen, MouseButtonEvent event, double deltaX, double deltaY, Operation<Boolean> original, @Share("drag") LocalRef<MouseDragInputEvent> drag) {
        return InputDispatcher.trackScreen(drag.get(), original.call(screen, event, deltaX, deltaY));
    }

    @Inject(method = "handleAccumulatedMovement", at = @At("RETURN"))
    private void after_handleAccumulatedMovement_Persephone(CallbackInfo info, @Share("move") LocalRef<MouseMoveInputEvent> move, @Share("drag") LocalRef<MouseDragInputEvent> drag) {
        InputDispatcher.finish(move.get());
        InputDispatcher.finish(drag.get());
    }

    // Dropped files

    // Vanilla fills this list after creating it. Capturing the local variable later doesn't work, because MixinExtras can't find it at the first call of screen().
    @ModifyExpressionValue(method = "onDrop", at = @At(value = "NEW", target = "(I)Ljava/util/ArrayList;"))
    private ArrayList<Path> remember_files_in_onDrop_Persephone(ArrayList<Path> files, @Share("files") LocalRef<List<Path>> sharedFiles) {
        sharedFiles.set(files);
        return files;
    }

    /** @reason Lets listeners consume dropped files. Vanilla skips the screen if there is none, but still shows its message about files it couldn't read. */
    @WrapOperation(method = "onDrop", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;screen()Lnet/minecraft/client/gui/screens/Screen;", ordinal = 0))
    private Screen wrap_screen_in_onDrop_Persephone(Gui gui, Operation<Screen> original, @Share("files") LocalRef<List<Path>> sharedFiles, @Share("input") LocalRef<FileDropInputEvent> input) {
        FileDropInputEvent event = InputDispatcher.startFileDrop(sharedFiles.get());
        input.set(event);
        return InputDispatcher.isConsumed(event) ? null : original.call(gui);
    }

    @WrapOperation(method = "onDrop", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;onFilesDrop(Ljava/util/List;)V"))
    private void wrap_onFilesDrop_in_onDrop_Persephone(Screen screen, List<Path> files, Operation<Void> original, @Share("input") LocalRef<FileDropInputEvent> input) {
        original.call(screen, files);
        InputDispatcher.trackScreen(input.get(), false);
    }

    @Inject(method = "onDrop", at = @At("RETURN"))
    private void after_onDrop_Persephone(List<String> rawPaths, CallbackInfo info, @Share("input") LocalRef<FileDropInputEvent> input) {
        InputDispatcher.finish(input.get());
    }

    // Dev-only off-screen test client mode (see OffscreenTestClient and TESTING_GUIDELINES.md)

    /**
     * @reason Off-screen test clients never touch the real mouse cursor, so simulated keyboard input must not hide it.
     * Vanilla remembers on its own if the cursor is hidden, so switching between keyboard and mouse input still works as usual.
     */
    @WrapOperation(method = "onInputTypeChanged", at = {@At(value = "INVOKE", target = "Lorg/lwjgl/sdl/SDLMouse;SDL_HideCursor()Z", remap = false), @At(value = "INVOKE", target = "Lorg/lwjgl/sdl/SDLMouse;SDL_ShowCursor()Z", remap = false)})
    private boolean wrap_hideOrShowCursor_in_onInputTypeChanged_Persephone(Operation<Boolean> original) {
        if (OffscreenTestClient.isEnabled()) return true;
        return original.call();
    }

}
