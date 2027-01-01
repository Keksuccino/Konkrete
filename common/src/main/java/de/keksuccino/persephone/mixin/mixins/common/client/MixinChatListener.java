package de.keksuccino.persephone.mixin.mixins.common.client;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.authlib.GameProfile;
import de.keksuccino.persephone.event.client.ChatMessageTracker;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import java.util.function.BooleanSupplier;

@Mixin(ChatListener.class)
public class MixinChatListener {

    // The handlers show the message, either right away or later because of the chat delay. Hooking into them directly would need the names of lambdas, which can change with every version.

    @ModifyArg(method = "handlePlayerChatMessage", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/chat/ChatListener;handleMessage(Lnet/minecraft/network/chat/MessageSignature;Ljava/util/function/BooleanSupplier;)V"), index = 1)
    private BooleanSupplier modify_handler_in_handlePlayerChatMessage_Persephone(BooleanSupplier handler, @Local(argsOnly = true) PlayerChatMessage message, @Local(argsOnly = true) GameProfile sender, @Local(argsOnly = true) ChatType.Bound type) {
        return ChatMessageTracker.trackPlayerMessage(handler, message, sender, type);
    }

    @ModifyArg(method = "handleDisguisedChatMessage", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/chat/ChatListener;handleMessage(Lnet/minecraft/network/chat/MessageSignature;Ljava/util/function/BooleanSupplier;)V"), index = 1)
    private BooleanSupplier modify_handler_in_handleDisguisedChatMessage_Persephone(BooleanSupplier handler, @Local(argsOnly = true) Component message, @Local(argsOnly = true) ChatType.Bound type) {
        return ChatMessageTracker.trackUnsignedMessage(handler, message, type);
    }

}
