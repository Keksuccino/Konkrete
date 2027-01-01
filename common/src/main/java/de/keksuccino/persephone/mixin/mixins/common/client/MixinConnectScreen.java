package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.event.client.SessionEvents;
import de.keksuccino.persephone.level.LastLevel;
import de.keksuccino.persephone.level.LastLevelTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.TransferState;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ConnectScreen.class)
public class MixinConnectScreen {

    // Not HEAD, because the method does nothing if the game already connects to a server
    @Inject(method = "startConnecting", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/ConnectScreen;connect(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/multiplayer/resolver/ServerAddress;Lnet/minecraft/client/multiplayer/ServerData;Lnet/minecraft/client/multiplayer/TransferState;)V"))
    private static void before_connect_in_startConnecting_Persephone(Screen parent, Minecraft minecraft, ServerAddress address, ServerData data, boolean isQuickPlay, TransferState transferState, CallbackInfo info) {
        // Realms only get here if they send the player to another server
        if (!data.isRealm()) LastLevelTracker.onJoining(LastLevel.server(data, address));
    }

    // At the end, so the old server is already gone, and so listeners can do everything. Not TAIL, because of the same reason as above.
    @Inject(method = "startConnecting", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/ConnectScreen;connect(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/multiplayer/resolver/ServerAddress;Lnet/minecraft/client/multiplayer/ServerData;Lnet/minecraft/client/multiplayer/TransferState;)V", shift = At.Shift.AFTER))
    private static void after_connect_in_startConnecting_Persephone(Screen parent, Minecraft minecraft, ServerAddress address, ServerData data, boolean isQuickPlay, TransferState transferState, CallbackInfo info) {
        SessionEvents.onJoiningServer(data, address, transferState != null);
    }

}
