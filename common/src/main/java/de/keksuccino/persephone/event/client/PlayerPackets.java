package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.level.LevelHook;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinLocalPlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.world.entity.EntityEvent;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.lang.ref.WeakReference;

/**
 * Tells the events about the player what the server sent. All hooks run in the main thread, after the game handled the packet, so the player already has the new values.
 *
 * <p>After joining, respawning and changing the dimension, the game creates a new {@link LocalPlayer} that only has default values until the server sends the real ones. {@link #knowsHealth} and {@link #knowsExperience} tell if that
 * already happened.</p>
 */
@ApiStatus.Internal
public final class PlayerPackets {

    /** Something hit the player, {@link LocalPlayer#getLastDamageSource()} tells what it was. The health only arrives after that. */
    static final LevelHook<LocalPlayer> HIT = new LevelHook<>("player hit", () -> {});
    /** The player died. Always runs before {@link de.keksuccino.persephone.player.PlayerDeaths#DIED}. */
    static final LevelHook<LocalPlayer> KILLED = new LevelHook<>("player killed", () -> {});
    /** The server added, changed or removed a status effect. */
    static final LevelHook<LocalPlayer> EFFECTS_UPDATED = new LevelHook<>("effects updated", () -> {});

    /** Weak, because players keep their whole world in memory. */
    private static WeakReference<LocalPlayer> playerWithExperience = new WeakReference<>(null);

    private PlayerPackets() {
    }

    /**
     * The server always sends the effects before the health, so this also tells if the effects are complete.
     */
    static boolean knowsHealth(@NotNull LocalPlayer player) {
        return ((AccessorMixinLocalPlayer) player).get_flashOnSetHealth_Persephone();
    }

    static boolean knowsExperience(@NotNull LocalPlayer player) {
        return playerWithExperience.refersTo(player);
    }

    // ---------------------------------------- Called by the Game ----------------------------------------

    public static void onDamage(int entityId) {
        runForPlayer(HIT, entityId);
    }

    public static void onKilled(@NotNull LocalPlayer player) {
        KILLED.run(player);
    }

    public static void onEffect(int entityId) {
        runForPlayer(EFFECTS_UPDATED, entityId);
    }

    public static void onExperience() {
        LocalPlayer player = Minecraft.getInstance().player;
        if ((player != null) && !knowsExperience(player)) playerWithExperience = new WeakReference<>(player);
    }

    public static void onEntityEvent(@NotNull ClientboundEntityEventPacket packet) {
        if ((packet.getEventId() != EntityEvent.DEATH) || !PlayerEvents.OTHER_PLAYER_DIED.hasListeners()) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        if ((packet.getEntity(minecraft.level) instanceof Player player) && (player != minecraft.player)) EndOfTick.fire(PlayerEvents.OTHER_PLAYER_DIED, PlayerEvents.OtherDeath.of(player));
    }

    /**
     * The server also sends these things about other entities, like the vehicle of the player.
     */
    private static void runForPlayer(@NotNull LevelHook<LocalPlayer> hook, int entityId) {
        if (!hook.hasListeners()) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if ((player != null) && (player.getId() == entityId)) hook.run(player);
    }

}
