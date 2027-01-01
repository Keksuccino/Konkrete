package de.keksuccino.persephone.mixin.mixins.common.client;

import com.mojang.realmsclient.dto.RealmsServer;
import de.keksuccino.persephone.event.client.SessionEvents;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.realms.RealmsConnect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(RealmsConnect.class)
public class MixinRealmsConnect {

    // Realms don't use the ConnectScreen. This runs in a thread of Realms, and TICK_START makes sure that joining always comes before the player joined, which also gets noticed at the start of a tick.
    @Inject(method = "connect", at = @At("TAIL"))
    private void after_connect_Persephone(RealmsServer server, ServerAddress address, CallbackInfo info) {
        // The same data that the game creates for the connection
        ServerData data = server.toServerData(address.getHost());
        ClientExecutor.TICK_START.execute(() -> SessionEvents.onJoiningServer(data, address, false));
    }

}
