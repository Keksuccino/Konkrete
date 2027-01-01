package de.keksuccino.persephone.level;

import de.keksuccino.persephone.level.entity.ServerEntityObserver;
import de.keksuccino.persephone.networking.PersephonePackets;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Knows which {@link LevelTopic}s the players need, and tells them about the structures they are in. Only gets used in the main thread of the server.
 */
@ApiStatus.Internal
public final class LevelTopicServer {

    /** The connection stays the same when the player respawns or changes the dimension, and is a new one after every join. Weak, so the players of a stopped server don't stay in memory.
     * That only works as long as nothing in {@link PlayerTopics} leads back to the player, the level or the server. */
    private static final Map<ServerGamePacketListenerImpl, PlayerTopics> PLAYERS = new WeakHashMap<>();
    /** What at least one player needs. Topics that nobody needs anymore only disappear with the next tick. */
    private static final Set<LevelTopic> NEEDED = EnumSet.noneOf(LevelTopic.class);

    private LevelTopicServer() {
    }

    static void setTopics(@NotNull ServerPlayer player, @NotNull Set<LevelTopic> topics) {
        if (topics.isEmpty()) {
            PLAYERS.remove(player.connection);
        } else {
            PLAYERS.computeIfAbsent(player.connection, connection -> new PlayerTopics()).set(topics);
            NEEDED.addAll(topics);
        }
    }

    /**
     * Tells if any player could need the topic, so nobody has to do work for it otherwise. Fast enough for things that happen all the time.
     */
    public static boolean isNeeded(@NotNull LevelTopic topic) {
        return NEEDED.contains(topic);
    }

    /**
     * @return The players that need the topic right now.
     */
    @NotNull
    public static List<ServerPlayer> getPlayers(@NotNull LevelTopic topic) {
        List<ServerPlayer> players = new ArrayList<>();
        PLAYERS.forEach((connection, topics) -> {
            if (topics.current.contains(topic) && !connection.player.hasDisconnected()) players.add(connection.player);
        });
        return players;
    }

    /**
     * @return An object that stays the same as long as the player needs raids without a break, or NULL if the player doesn't need them.
     */
    @Nullable
    public static Object getRaidSubscription(@NotNull ServerPlayer player) {
        // Players have no connection yet while they join
        PlayerTopics topics = (player.connection != null) ? PLAYERS.get(player.connection) : null;
        return (topics != null) ? topics.raids : null;
    }

    /**
     * Gets called by the game after every tick of the server.
     */
    public static void tick() {
        NEEDED.clear();
        PLAYERS.forEach((connection, topics) -> {
            if (connection.player.hasDisconnected()) return;
            NEEDED.addAll(topics.current);
            topics.tickStructures(connection.player);
            topics.tickRaids(connection.player);
        });
        ServerEntityObserver.sendAll();
    }

    private static final class PlayerTopics {

        /** Every raid tells the player about itself in its own tick, and the player can subscribe in the middle of a tick. So after this many ticks, all of them did it. */
        private static final int TICKS_UNTIL_RAIDS_KNOWN = 2;

        private Set<LevelTopic> current = Set.of();
        @Nullable
        private Object raids;
        private int raidTicks = 0;
        private boolean raidsKnown = false;
        private final Map<StructurePrecision, StructureTracker> structures = new EnumMap<>(StructurePrecision.class);

        private void set(@NotNull Set<LevelTopic> topics) {
            this.current = topics;
            if (!topics.contains(LevelTopic.RAIDS)) {
                this.raids = null;
            } else if (this.raids == null) {
                this.raids = new Object();
                this.raidTicks = 0;
                this.raidsKnown = false;
            }
            for (StructurePrecision precision : StructurePrecision.values()) {
                if (topics.contains(LevelTopic.of(precision))) {
                    this.structures.computeIfAbsent(precision, StructureTracker::new);
                } else {
                    this.structures.remove(precision);
                }
            }
        }

        private void tickRaids(@NotNull ServerPlayer player) {
            if ((this.raids == null) || this.raidsKnown || (++this.raidTicks < TICKS_UNTIL_RAIDS_KNOWN)) return;
            this.raidsKnown = PersephonePackets.CHANNEL.sendToPlayer(player, new RaidsKnownPacket()).isSent();
        }

        private void tickStructures(@NotNull ServerPlayer player) {
            for (StructureTracker tracker : this.structures.values()) {
                tracker.tick(player);
            }
        }

    }

    private static final class StructureTracker {

        /** New structures can appear without the player moving, for example with {@code /place}. */
        private static final int MAX_TICKS_BETWEEN_SEARCHES = 20;

        private final StructurePrecision precision;
        private final StructurePresence<ResourceKey<Structure>> presence;
        private List<ResourceKey<Structure>> found = List.of();
        // Not the level itself, see PLAYERS
        @Nullable
        private ResourceKey<Level> searchedDimension;
        @Nullable
        private BlockPos searchedPos;
        private int ticksSinceSearch = 0;
        private boolean sent = false;

        private StructureTracker(@NotNull StructurePrecision precision) {
            this.precision = precision;
            this.presence = new StructurePresence<>((precision == StructurePrecision.CHUNK) ? 40 : 20);
        }

        private void tick(@NotNull ServerPlayer player) {
            ServerLevel level = player.level();
            BlockPos pos = player.blockPosition();
            if ((++this.ticksSinceSearch >= MAX_TICKS_BETWEEN_SEARCHES) || (level.dimension() != this.searchedDimension) || !pos.equals(this.searchedPos)) {
                this.ticksSinceSearch = 0;
                this.searchedDimension = level.dimension();
                this.searchedPos = pos;
                this.found = StructureUtils.getStructuresAt(level, pos, this.precision);
            }
            boolean changed = this.presence.update(this.found);
            // The client also has to know that the player is in no structure at first
            if (!changed && this.sent) return;
            List<String> ids = this.presence.getPresent().stream().map(key -> key.identifier().toString()).toList();
            this.sent = PersephonePackets.CHANNEL.sendToPlayer(player, new PlayerStructuresPacket(this.precision, ids)).isSent();
        }

    }

}
