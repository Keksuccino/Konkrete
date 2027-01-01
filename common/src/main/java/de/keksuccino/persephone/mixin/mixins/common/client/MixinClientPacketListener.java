package de.keksuccino.persephone.mixin.mixins.common.client;

import com.mojang.authlib.GameProfile;
import de.keksuccino.persephone.event.client.ChatMessageTracker;
import de.keksuccino.persephone.event.client.ItemActions;
import de.keksuccino.persephone.event.client.OtherPlayerTracker;
import de.keksuccino.persephone.event.client.PlayerPackets;
import de.keksuccino.persephone.player.PlayerDeaths;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundSetExperiencePacket;
import net.minecraft.network.protocol.game.ClientboundTakeItemEntityPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.Map;
import java.util.UUID;

@Mixin(ClientPacketListener.class)
public class MixinClientPacketListener {

    @Shadow @Final private GameProfile localGameProfile;
    @Shadow @Final private Map<UUID, PlayerInfo> playerInfoMap;

    // In here, because every connection has its own list of players
    @Unique private final OtherPlayerTracker otherPlayers_Persephone = new OtherPlayerTracker(ClientExecutor.TICK_END);

    // TAIL, so the death screen is already open, and deaths in worlds without a death screen count too
    @Inject(method = "handlePlayerCombatKill", at = @At("TAIL"))
    private void after_handlePlayerCombatKill_Persephone(ClientboundPlayerCombatKillPacket packet, CallbackInfo info) {
        LocalPlayer player = Minecraft.getInstance().player;
        if ((player == null) || (player.getId() != packet.playerId())) return;
        PlayerPackets.onKilled(player);
        // A listener could have left the world
        if (Minecraft.getInstance().player == player) PlayerDeaths.onDied(player, packet.message());
    }

    // All at TAIL, so the player already has the new values, and listeners can leave the world. In the network thread, the methods never get there.

    @Inject(method = "handleDamageEvent", at = @At("TAIL"))
    private void after_handleDamageEvent_Persephone(ClientboundDamageEventPacket packet, CallbackInfo info) {
        PlayerPackets.onDamage(packet.entityId());
    }

    @Inject(method = "handleSetExperience", at = @At("TAIL"))
    private void after_handleSetExperience_Persephone(ClientboundSetExperiencePacket packet, CallbackInfo info) {
        PlayerPackets.onExperience();
    }

    @Inject(method = "handleUpdateMobEffect", at = @At("TAIL"))
    private void after_handleUpdateMobEffect_Persephone(ClientboundUpdateMobEffectPacket packet, CallbackInfo info) {
        PlayerPackets.onEffect(packet.getEntityId());
    }

    @Inject(method = "handleRemoveMobEffect", at = @At("TAIL"))
    private void after_handleRemoveMobEffect_Persephone(ClientboundRemoveMobEffectPacket packet, CallbackInfo info) {
        PlayerPackets.onEffect(packet.entityId());
    }

    @Inject(method = "handleEntityEvent", at = @At("TAIL"))
    private void after_handleEntityEvent_Persephone(ClientboundEntityEventPacket packet, CallbackInfo info) {
        PlayerPackets.onEntityEvent(packet);
    }

    // TAIL, so this only gets messages that really got sent, with all changes that mods made to them
    @Inject(method = "sendChat", at = @At("TAIL"))
    private void after_sendChat_Persephone(String message, CallbackInfo info) {
        ChatMessageTracker.onSent(message);
    }

    // Right after the method switched to the main thread, because the entity loses its items after that
    @Inject(method = "handleTakeItemEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V", shift = At.Shift.AFTER))
    private void after_ensureRunningOnSameThread_in_handleTakeItemEntity_Persephone(ClientboundTakeItemEntityPacket packet, CallbackInfo info) {
        ItemActions.onPickedUp(packet);
    }

    // TAIL, so the list of the game is already up to date. In the network thread, the method never gets there.
    @Inject(method = "handlePlayerInfoUpdate", at = @At("TAIL"))
    private void after_handlePlayerInfoUpdate_Persephone(ClientboundPlayerInfoUpdatePacket packet, CallbackInfo info) {
        this.otherPlayers_Persephone.onUpdated(packet, this.playerInfoMap, this.localGameProfile.id());
    }

    @Inject(method = "handlePlayerInfoRemove", at = @At("TAIL"))
    private void after_handlePlayerInfoRemove_Persephone(ClientboundPlayerInfoRemovePacket packet, CallbackInfo info) {
        this.otherPlayers_Persephone.onRemoved(packet);
    }

    // When the loading screen is done
    @Inject(method = "notifyPlayerLoaded", at = @At("HEAD"))
    private void before_notifyPlayerLoaded_Persephone(CallbackInfo info) {
        this.otherPlayers_Persephone.onWorldVisible();
    }

    // Not only when the connection closes, but also when the server sends the player to another one behind the same address
    @Inject(method = "clearLevel", at = @At("HEAD"))
    private void before_clearLevel_Persephone(CallbackInfo info) {
        this.otherPlayers_Persephone.close();
    }

}
