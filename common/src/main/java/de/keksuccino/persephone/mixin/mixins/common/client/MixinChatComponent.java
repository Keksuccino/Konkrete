package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.event.client.ChatMessageTracker;
import de.keksuccino.persephone.hud.HudHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatComponent.class)
public class MixinChatComponent {

    /** @reason The chat can be at another place, see {@link HudHooks}. This runs when the player clicks it, and decides which message is there. */
    @Inject(method = "captureClickableText", at = @At("HEAD"))
    private void before_captureClickableText_Persephone(ActiveTextCollector texts, int screenHeight, int ticks, ChatComponent.DisplayMode displayMode, CallbackInfo info) {
        // Mods can have more than one chat, and that's not the one of Minecraft then
        if ((Object)this == Minecraft.getInstance().gui.hud.getChat()) HudHooks.beforeChatClick(texts);
    }

    // Not "addMessage", because that one also gets messages that the chat options hide. Messages that are already in the chat don't get here again, for example if the size of the chat changes.
    @Inject(method = "addMessageToQueue", at = @At("TAIL"))
    private void after_addMessageToQueue_Persephone(GuiMessage message, CallbackInfo info) {
        Minecraft minecraft = Minecraft.getInstance();
        if ((Object)this != minecraft.gui.hud.getChat()) return;
        ClientPacketListener connection = minecraft.getConnection();
        ChatMessageTracker.onShown(message.content(), message.source(), (connection != null) ? connection.registryAccess() : null);
    }

}
