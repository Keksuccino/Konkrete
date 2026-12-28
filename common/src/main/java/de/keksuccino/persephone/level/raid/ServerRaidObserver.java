package de.keksuccino.persephone.level.raid;

import de.keksuccino.persephone.level.LevelTopicServer;
import de.keksuccino.persephone.networking.PersephonePackets;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Connects a raid of the game with its {@link RaidAudienceTracker} and sends the events to the players. Every raid has exactly one observer, which gets called by {@code MixinRaid}.
 *
 * <p>Never throws exceptions, because one in the tick of a raid would crash the server.</p>
 */
@ApiStatus.Internal
public final class ServerRaidObserver {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final AtomicInteger LAST_RAID_ID = new AtomicInteger();
    /** Always the same order, so the list doesn't get mixed up every time a raider joins or dies. */
    private static final Comparator<Raider> RAIDER_ORDER = Comparator.comparingInt(Raider::getWave).thenComparingInt(Entity::getId);

    private final int raidId = LAST_RAID_ID.incrementAndGet();
    private final RaidAudienceTracker<ServerPlayer> tracker = new RaidAudienceTracker<>();
    @Nullable
    private Set<Raider> lastRaiders;
    private List<RaidSnapshot.Raider> lastRaiderEntries = List.of();
    private boolean errorLogged = false;

    /**
     * Only for raids that just started, not for the ones from a save.
     */
    public void markAsNew() {
        this.tracker.markAsNew();
    }

    public void onAudienceUpdated(@NotNull ServerBossEvent raidBar) {
        this.runSafely(() -> this.tracker.onAudienceUpdated(getAudience(raidBar)));
    }

    public void onTick(@NotNull Raid raid, @NotNull ServerBossEvent raidBar, int totalWaves) {
        this.runSafely(() -> this.tracker.onTick(getAudience(raidBar), LevelTopicServer::getRaidSubscription, raid.isOver(), raid.isVictory(), () -> this.createSnapshot(raid, totalWaves), this::send));
    }

    public void onStopped() {
        this.runSafely(() -> this.tracker.onStopped(this::send));
        this.lastRaiders = null;
        this.lastRaiderEntries = List.of();
    }

    @NotNull
    private static Collection<ServerPlayer> getAudience(@NotNull ServerBossEvent raidBar) {
        // While the center of the raid isn't loaded, the game hides the bar, but keeps its players
        return raidBar.isVisible() ? raidBar.getPlayers() : Set.of();
    }

    @NotNull
    private RaidSnapshot createSnapshot(@NotNull Raid raid, int totalWaves) {
        Set<Raider> raiders = raid.getAllRaiders();
        if (!raiders.equals(this.lastRaiders)) {
            this.lastRaiders = raiders;
            this.lastRaiderEntries = raiders.stream().sorted(RAIDER_ORDER).map(raider -> new RaidSnapshot.Raider(EntityType.getKey(raider.getType()), raider.getUUID())).toList();
        }
        return new RaidSnapshot(totalWaves, raid.getGroupsSpawned(), this.lastRaiderEntries);
    }

    private void send(@NotNull ServerPlayer player, @NotNull RaidEvent.Type type, @Nullable RaidSnapshot snapshot, boolean victory) {
        PersephonePackets.CHANNEL.sendToPlayer(player, RaidPacket.of(new RaidEvent(type, this.raidId, snapshot, victory)));
    }

    private void runSafely(@NotNull Runnable action) {
        try {
            action.run();
        } catch (Exception ex) {
            if (!this.errorLogged) LOGGER.error("[PERSEPHONE] Failed to tell players about a raid! More errors of this raid don't get logged.", ex);
            this.errorLogged = true;
        }
    }

}
