package de.keksuccino.persephone.mixin.mixins.neoforge.client;

import de.keksuccino.persephone.networking.PacketNetwork;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class MixinClientPacketListener {

    // NeoForge has no event for a server that sends the client back to the configuration phase. Runs after the client left the world, so everything that reacts to that can still use the connection.
    @Inject(method = "handleConfigurationStart", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Minecraft;clearClientLevel(Lnet/minecraft/client/gui/screens/Screen;)V", shift = At.Shift.AFTER))
    private void after_clearClientLevel_in_handleConfigurationStart_Persephone(ClientboundStartConfigurationPacket packet, CallbackInfo info) {
        PacketNetwork.INSTANCE.onServerLeft(this);
    }

}
