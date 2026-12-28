package de.keksuccino.persephone.mixin.mixins.common.client;

import com.mojang.blaze3d.platform.cursor.CursorType;
import de.keksuccino.persephone.window.OffscreenTestClient;
import de.keksuccino.persephone.window.cursor.StandardCursor;
import de.keksuccino.persephone.window.cursor.StandardCursorHolder;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(CursorType.class)
public class MixinCursorType implements StandardCursorHolder {

    @Unique @Nullable private StandardCursor standardCursor_Persephone;

    // Hooks into the factory of vanilla instead of SDL, because NeoForge doesn't let mixins change library classes
    @Inject(method = "createStandardCursor", at = @At("RETURN"))
    private static void after_createStandardCursor_Persephone(int shape, String name, CursorType fallback, CallbackInfoReturnable<CursorType> info) {
        CursorType cursor = info.getReturnValue();
        // The fallback comes back if the system doesn't have this cursor, and it already is another one
        if (cursor != fallback) ((StandardCursorHolder)cursor).setStandardCursor_Persephone(StandardCursor.ofShape(shape));
    }

    /** @reason Off-screen test clients must never change the real mouse cursor of the user (see OffscreenTestClient). */
    @Inject(method = "select", at = @At("HEAD"), cancellable = true)
    private void cancel_select_Persephone(CallbackInfo info) {
        if (OffscreenTestClient.isEnabled()) info.cancel();
    }

    @Unique
    @Override
    @Nullable
    public StandardCursor getStandardCursor_Persephone() {
        return this.standardCursor_Persephone;
    }

    @Unique
    @Override
    public void setStandardCursor_Persephone(@Nullable StandardCursor cursor) {
        this.standardCursor_Persephone = cursor;
    }

}
