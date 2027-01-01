package de.keksuccino.persephone.event.client;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.util.StringUtil;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;

/**
 * Finds out when other players join and leave, from the changes of the player list that the server sends. Every connection has its own one. It always knows who is there, also without listeners, so
 * everything is right for the ones that get added later. Only works in the main thread.
 *
 * <p>Servers also change the list for other reasons, so these things don't count:</p>
 * <ul>
 *     <li>Everything before the player sees the world, because that's when the server tells who already is there.</li>
 *     <li>Entries that were never visible in the list. NPCs need one for their skin, for example.</li>
 *     <li>Hiding and showing an entry without removing it.</li>
 *     <li>Entries that come back right after they got removed. That's how servers change the name or skin of a player.</li>
 *     <li>Entries that can't be a player, see {@link #canBePlayer}.</li>
 * </ul>
 */
@ApiStatus.Internal
public final class OtherPlayerTracker {

    /** Both packets of a changed player come from the same tick of the server, but they can arrive a bit apart. Much shorter than it takes to really join again. */
    private static final int TICKS_TO_COME_BACK = 5;
    /** The one that NPC plugins use, so others can tell them apart. Accounts have version 4, and players without an account have version 3. */
    private static final int NPC_UUID_VERSION = 2;

    private final Executor nextTick;
    private final Map<UUID, GameProfile> players = new HashMap<>();
    /** Players that the server removed, but that can still come back. The values are only there to tell two removals of the same player apart. */
    private final Map<UUID, Object> removals = new HashMap<>();
    private boolean worldVisible = false;
    private boolean closed = false;

    /**
     * @param nextTick Runs every task in the next tick, in the main thread.
     */
    public OtherPlayerTracker(@NotNull Executor nextTick) {
        this.nextTick = nextTick;
    }

    /**
     * Has to get called every time the loading screen is done, also after respawning and changing the dimension. Only the first time matters.
     */
    public void onWorldVisible() {
        this.worldVisible = true;
    }

    /**
     * Has to get called after the game changed its own list.
     *
     * @param list The complete list of the game.
     */
    public void onUpdated(@NotNull ClientboundPlayerInfoUpdatePacket packet, @NotNull Map<UUID, PlayerInfo> list, @NotNull UUID ownId) {
        boolean adds = packet.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER);
        // Most packets only change the ping
        if (!adds && !packet.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED)) return;
        for (ClientboundPlayerInfoUpdatePacket.Entry entry : packet.entries()) {
            UUID id = entry.profileId();
            PlayerInfo info = list.get(id);
            if (info == null) continue;
            if (adds) this.removals.remove(id);
            GameProfile player = info.getProfile();
            if ((this.players.replace(id, player) != null) || !entry.listed() || id.equals(ownId) || !canBePlayer(player)) continue;
            this.players.put(id, player);
            if (this.worldVisible) this.fireJoined(player);
        }
    }

    /**
     * Listeners can leave the world. The packet can be one of many in a bundle, and the game still needs the world for the other ones, so the listeners have to wait.
     */
    private void fireJoined(@NotNull GameProfile player) {
        this.nextTick.execute(() -> {
            if (!this.closed) SessionEvents.OTHER_PLAYER_JOINED.fire(player);
        });
    }

    public void onRemoved(@NotNull ClientboundPlayerInfoRemovePacket packet) {
        for (UUID id : packet.profileIds()) {
            if (!this.worldVisible) {
                this.players.remove(id);
            } else if (this.players.containsKey(id) && !this.removals.containsKey(id)) {
                Object removal = new Object();
                this.removals.put(id, removal);
                this.waitForReturn(id, removal, TICKS_TO_COME_BACK);
            }
        }
    }

    private void waitForReturn(@NotNull UUID id, @NotNull Object removal, int remainingTicks) {
        this.nextTick.execute(() -> {
            if (this.removals.get(id) != removal) return;
            if (remainingTicks > 1) {
                this.waitForReturn(id, removal, remainingTicks - 1);
                return;
            }
            this.removals.remove(id);
            SessionEvents.OTHER_PLAYER_LEFT.fire(this.players.remove(id));
        });
    }

    /**
     * Has to get called when the player leaves. Nothing happens anymore after that.
     */
    public void close() {
        this.closed = true;
        this.players.clear();
        this.removals.clear();
    }

    /**
     * Servers only let players in whose name passes the same check, while plugins that fill the list with text often use other names.
     */
    private static boolean canBePlayer(@NotNull GameProfile profile) {
        return !profile.name().isEmpty() && StringUtil.isValidPlayerName(profile.name()) && (profile.id().version() != NPC_UUID_VERSION);
    }

}
