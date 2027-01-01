package de.keksuccino.persephone.level.entity;

import de.keksuccino.persephone.level.LevelTopic;
import de.keksuccino.persephone.level.LevelTopicServer;
import de.keksuccino.persephone.networking.PersephonePackets;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Collects the entities that spawn and die anywhere on the server, and tells the players whose game asked for it at the end of every tick. Only gets used in the main thread of the server.
 *
 * <p>Never throws exceptions, because one while an entity spawns or dies would crash the server.</p>
 */
@ApiStatus.Internal
public final class ServerEntityObserver {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final EntityBatch<EntitySpawnsPacket.Spawn> SPAWNS = new EntityBatch<>();
    private static final EntityBatch<EntityDeathsPacket.Death> DEATHS = new EntityBatch<>();

    private static boolean errorLogged = false;

    private ServerEntityObserver() {
    }

    /**
     * Gets called by the game for every new entity, but not for existing ones that only got loaded or came from another dimension.
     */
    public static void onSpawned(@NotNull ServerLevel level, @NotNull Entity entity) {
        if (LevelTopicServer.isNeeded(LevelTopic.ENTITY_SPAWNS)) add(SPAWNS, level, () -> EntitySpawnsPacket.Spawn.of(entity));
    }

    /**
     * Gets called by the game for every entity that dies, except for players.
     */
    public static void onDied(@NotNull ServerLevel level, @NotNull LivingEntity entity, @NotNull DamageSource source) {
        if (LevelTopicServer.isNeeded(LevelTopic.ENTITY_DEATHS)) add(DEATHS, level, () -> EntityDeathsPacket.Death.of(entity, source));
    }

    private static <T> void add(@NotNull EntityBatch<T> batch, @NotNull ServerLevel level, @NotNull Supplier<T> entry) {
        if (batch.isFull()) return;
        try {
            batch.add(level.dimension(), entry.get());
        } catch (Exception ex) {
            if (!errorLogged) LOGGER.error("[PERSEPHONE] Failed to read an entity that spawned or died! More errors like this don't get logged.", ex);
            errorLogged = true;
        }
    }

    /**
     * Has to get called at the end of every tick of the server, also if nobody needs the entities anymore.
     */
    public static void sendAll() {
        send(LevelTopic.ENTITY_SPAWNS, SPAWNS, EntitySpawnsPacket::new);
        send(LevelTopic.ENTITY_DEATHS, DEATHS, EntityDeathsPacket::new);
    }

    private static <T> void send(@NotNull LevelTopic topic, @NotNull EntityBatch<T> batch, @NotNull Function<Map<String, List<T>>, Object> packet) {
        if (batch.isEmpty()) return;
        Map<String, List<T>> entries = batch.takeAll();
        List<ServerPlayer> players = LevelTopicServer.getPlayers(topic);
        if (!players.isEmpty()) PersephonePackets.CHANNEL.sendToPlayers(players, packet.apply(entries));
    }

}
