package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.level.entity.EntityDeathsPacket;
import de.keksuccino.persephone.level.entity.EntitySpawnsPacket;
import de.keksuccino.persephone.text.ComponentConverter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * Turns what the server sent about entities into the data of {@link EntityEvents}. Skips entities that make no sense, for example because the client doesn't know their type.
 *
 * @param playerDimension Where the player is right now.
 */
record EntityPacketReader(@NotNull ResourceKey<Level> playerDimension, @NotNull Vec3 playerPosition) {

    @NotNull
    List<EntityEvents.EntityInfo> readSpawns(@NotNull EntitySpawnsPacket packet) {
        return readAll(packet.spawns(), (dimension, spawn) -> this.readEntity(dimension, spawn.type(), spawn.uuid(), spawn.x(), spawn.y(), spawn.z()));
    }

    @NotNull
    List<EntityEvents.EntityDeath> readDeaths(@NotNull EntityDeathsPacket packet) {
        return readAll(packet.deaths(), (dimension, death) -> {
            EntityEvents.EntityInfo entity = this.readEntity(dimension, death.type(), death.uuid(), death.x(), death.y(), death.z());
            if (entity == null) return null;
            Identifier damageType = parseId(death.damageType());
            return new EntityEvents.EntityDeath(entity, (damageType != null) ? ResourceKey.create(Registries.DAMAGE_TYPE, damageType) : null, readKiller(death.killer()));
        });
    }

    @NotNull
    private static <E, T> List<T> readAll(@Nullable Map<String, List<E>> dimensions, @NotNull BiFunction<ResourceKey<Level>, E, T> reader) {
        List<T> result = new ArrayList<>();
        if (dimensions == null) return result;
        dimensions.forEach((id, entries) -> {
            Identifier dimension = parseId(id);
            if ((dimension == null) || (entries == null)) return;
            ResourceKey<Level> dimensionKey = ResourceKey.create(Registries.DIMENSION, dimension);
            for (E entry : entries) {
                T value = (entry != null) ? reader.apply(dimensionKey, entry) : null;
                if (value != null) result.add(value);
            }
        });
        return result;
    }

    @Nullable
    private EntityEvents.EntityInfo readEntity(@NotNull ResourceKey<Level> dimension, @Nullable String typeId, @Nullable UUID uuid, double x, double y, double z) {
        EntityType<?> type = findType(typeId);
        Vec3 position = new Vec3(x, y, z);
        double distance = this.playerPosition.distanceTo(position);
        // Without a real distance, the position isn't real either
        if ((type == null) || (uuid == null) || !Double.isFinite(distance)) return null;
        return new EntityEvents.EntityInfo(type, uuid, dimension, position, (dimension == this.playerDimension) ? distance : null);
    }

    @Nullable
    private static EntityEvents.Killer readKiller(@Nullable EntityDeathsPacket.Killer killer) {
        EntityType<?> type = (killer != null) ? findType(killer.type()) : null;
        if ((type == null) || (killer.uuid() == null)) return null;
        // The server only sends names that are more than the name of the type, because the client has that one in its own language
        Component name = (killer.name() != null) ? Component.literal(killer.name()) : type.getDescription();
        return new EntityEvents.Killer(type, killer.uuid(), ComponentConverter.toPlainText(name));
    }

    @Nullable
    private static EntityType<?> findType(@Nullable String id) {
        Identifier typeId = parseId(id);
        // Not getValue, because that one has a default type for unknown IDs
        return (typeId != null) ? BuiltInRegistries.ENTITY_TYPE.getOptional(typeId).orElse(null) : null;
    }

    @Nullable
    private static Identifier parseId(@Nullable String id) {
        return (id != null) ? Identifier.tryParse(id) : null;
    }

}
