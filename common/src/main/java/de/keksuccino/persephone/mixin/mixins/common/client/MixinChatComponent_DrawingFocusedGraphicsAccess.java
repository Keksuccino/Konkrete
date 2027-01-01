package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import de.keksuccino.persephone.hud.HudHooks;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.client.gui.components.ChatComponent$DrawingFocusedGraphicsAccess")
public class MixinChatComponent_DrawingFocusedGraphicsAccess {

    /** @reason The open chat can be at another place, see {@link HudHooks}. This position is only for the colored lines next to the messages, and not for the place of their tooltips. */
    @WrapOperation(method = "updateLocalMousePos", at = @At(value = "INVOKE", target = "Lorg/joml/Matrix3x2f;transformPosition(FFLorg/joml/Vector2f;)Lorg/joml/Vector2f;"))
    private Vector2f wrap_transformPosition_in_updateLocalMousePos_Persephone(Matrix3x2f instance, float mouseX, float mouseY, Vector2f destination, Operation<Vector2f> original) {
        Vector2f mouse = new Vector2f(mouseX, mouseY);
        HudHooks.beforeHoverCheck(mouse);
        return original.call(instance, mouse.x, mouse.y, destination);
    }

}
