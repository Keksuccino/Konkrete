package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.platform.cursor.CursorType;
import de.keksuccino.persephone.input.FileDrag;
import de.keksuccino.persephone.input.InputDispatcher;
import de.keksuccino.persephone.window.OffscreenTestClient;
import de.keksuccino.persephone.window.PreciseGuiScaleHolder;
import de.keksuccino.persephone.window.cursor.MouseCursors;
import org.lwjgl.sdl.SDLEvents;
import org.lwjgl.sdl.SDL_Event;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Window.class)
public class MixinWindow implements PreciseGuiScaleHolder {

    @Shadow private CursorType currentCursor;

    @Unique private double preciseGuiScale_Persephone;

    // Vanilla calculated a new scale, so the precise one doesn't fit anymore
    @Inject(method = "setGuiScale", at = @At("HEAD"))
    private void before_setGuiScale_Persephone(int guiScale, CallbackInfo info) {
        this.preciseGuiScale_Persephone = 0.0D;
    }

    @Inject(method = "onFocus", at = @At("HEAD"))
    private void before_onFocus_Persephone(boolean focused, CallbackInfo info) {
        if (!focused) InputDispatcher.loseFocus();
    }

    // Vanilla passes all events it doesn't use to the window, which also ignores this one
    @Inject(method = "handleEvent", at = @At("HEAD"))
    private void before_handleEvent_Persephone(SDL_Event event, CallbackInfo info) {
        if (event.type() == SDLEvents.SDL_EVENT_DROP_POSITION) FileDrag.move(event.drop().x(), event.drop().y());
    }

    /** @reason Shows the cursor that a mod selected instead of the one of vanilla, also if the player turned off cursor changes (see MouseCursors). */
    @ModifyExpressionValue(method = "selectCursor", at = @At(value = "FIELD", target = "Lcom/mojang/blaze3d/platform/Window;allowCursorChanges:Z", opcode = Opcodes.GETFIELD))
    private boolean modify_allowCursorChanges_in_selectCursor_Persephone(boolean allowed, @Local(argsOnly = true) LocalRef<CursorType> cursor) {
        CursorType selected = MouseCursors.takeSelected(this.currentCursor);
        if (selected == null) return allowed;
        cursor.set(selected);
        return true;
    }

    // Dev-only off-screen test client mode (see OffscreenTestClient and TESTING_GUIDELINES.md)

    /**
     * @reason Keeps the game window hidden in the off-screen test client mode.
     * Minecraft creates the window hidden and shows it here once the game is set up. The rest of the method still runs,
     * because it syncs the window state and reads the framebuffer size, which also work for hidden windows.
     */
    @WrapOperation(method = "show", at = @At(value = "INVOKE", target = "Lorg/lwjgl/sdl/SDLVideo;SDL_ShowWindow(J)Z", remap = false))
    private boolean wrap_SDL_ShowWindow_Persephone(long window, Operation<Boolean> original) {
        if (OffscreenTestClient.isEnabled()) return true;
        return original.call(window);
    }

    /** @reason Keeps off-screen test clients windowed, because SDL shows fullscreen windows. */
    // Targets every constructor that reads the fullscreen option
    @ModifyExpressionValue(method = "<init>*", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/DisplayData;isFullscreen()Z"))
    private boolean modify_isFullscreen_Persephone(boolean fullscreen) {
        return fullscreen && !OffscreenTestClient.isEnabled();
    }

    /** @reason Keeps off-screen test clients windowed, because SDL shows fullscreen windows. */
    @Inject(method = "setFullscreen", at = @At("HEAD"), cancellable = true)
    private void cancel_setFullscreen_Persephone(boolean fullscreen, CallbackInfo info) {
        if (fullscreen && OffscreenTestClient.isEnabled()) info.cancel();
    }

    @Unique
    @Override
    public double getPreciseGuiScale_Persephone() {
        return this.preciseGuiScale_Persephone;
    }

    @Unique
    @Override
    public void setPreciseGuiScale_Persephone(double scale) {
        this.preciseGuiScale_Persephone = scale;
    }

}
