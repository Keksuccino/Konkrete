package de.keksuccino.persephone.level;

import de.keksuccino.persephone.event.client.EntityEvents;
import de.keksuccino.persephone.level.entity.EntityDeathsPacket;
import de.keksuccino.persephone.level.entity.EntitySpawnsPacket;
import de.keksuccino.persephone.level.raid.ActiveRaid;
import de.keksuccino.persephone.level.raid.RaidPacket;
import de.keksuccino.persephone.networking.PersephonePackets;
import de.keksuccino.persephone.networking.RequestType;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * The packets for everything in a level that only the server knows.
 */
@ApiStatus.Internal
public final class LevelPackets {

    private static final RequestType<StructureIdsRequest, StructureIdsAnswer> STRUCTURE_IDS = PersephonePackets.CHANNEL.request("structure_ids", StructureIdsRequest.class, StructureIdsAnswer.class).maxPerSecond(5).register((request, player) -> new StructureIdsAnswer(StructureUtils.getAllStructures(player.level().registryAccess()).stream().map(key -> key.identifier().toString()).toList()));

    private LevelPackets() {
    }

    /**
     * Has to get called while the game loads.
     */
    public static void register() {
        // The client sends at most one per tick
        PersephonePackets.CHANNEL.serverbound("level_topics", LevelTopicsPacket.class).maxPerSecond(40).register((packet, player) -> LevelTopicServer.setTopics(player, removeUnknown(packet.topics())));
        PersephonePackets.CHANNEL.clientbound("player_structures", PlayerStructuresPacket.class).register((packet, connection) -> {
            if (packet.precision() != null) PlayerStructures.of(packet.precision()).update(toIdentifiers(packet.structures()));
        });
        PersephonePackets.CHANNEL.clientbound("raid", RaidPacket.class).register((packet, connection) -> ActiveRaid.update(packet));
        PersephonePackets.CHANNEL.clientbound("raids_known", RaidsKnownPacket.class).register((packet, connection) -> ActiveRaid.markAsKnown());
        PersephonePackets.CHANNEL.clientbound("entity_spawns", EntitySpawnsPacket.class).register((packet, connection) -> EntityEvents.onSpawnsReceived(packet));
        PersephonePackets.CHANNEL.clientbound("entity_deaths", EntityDeathsPacket.class).register((packet, connection) -> EntityEvents.onDeathsReceived(packet));
    }

    @NotNull
    static CompletableFuture<List<Identifier>> fetchStructureIds() {
        return STRUCTURE_IDS.send(new StructureIdsRequest()).thenApply(answer -> toIdentifiers(answer.ids()));
    }

    @NotNull
    private static Set<LevelTopic> removeUnknown(@Nullable Set<LevelTopic> topics) {
        return (topics != null) ? topics.stream().filter(Objects::nonNull).collect(Collectors.toSet()) : Set.of();
    }

    @NotNull
    private static List<Identifier> toIdentifiers(@Nullable List<String> ids) {
        return (ids != null) ? ids.stream().filter(Objects::nonNull).map(Identifier::tryParse).filter(Objects::nonNull).toList() : List.of();
    }

    private record StructureIdsRequest() {
    }

    private record StructureIdsAnswer(@Nullable List<String> ids) {
    }

}
