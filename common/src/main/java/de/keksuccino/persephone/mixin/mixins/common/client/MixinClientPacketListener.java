package de.keksuccino.persephone.mixin.mixins.common.client;

import de.keksuccino.persephone.player.PlayerDeaths;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class MixinClientPacketListener {

    // TAIL, so the death screen is already open, and deaths in worlds without a death screen count too
    @Inject(method = "handlePlayerCombatKill", at = @At("TAIL"))
    private void after_handlePlayerCombatKill_Persephone(ClientboundPlayerCombatKillPacket packet, CallbackInfo info) {
        LocalPlayer player = Minecraft.getInstance().player;
        if ((player != null) && (player.getId() == packet.playerId())) PlayerDeaths.onDied(player, packet.message());
    }

}
