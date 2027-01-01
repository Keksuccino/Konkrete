package de.keksuccino.persephone.level.entity;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tells a client which entities spawned in one tick of the server.
 *
 * @param spawns The ones of every dimension, by the ID of the dimension.
 */
@ApiStatus.Internal
public record EntitySpawnsPacket(@Nullable Map<String, List<Spawn>> spawns) {

    public record Spawn(@Nullable String type, @Nullable UUID uuid, double x, double y, double z) {

        @NotNull
        static Spawn of(@NotNull Entity entity) {
            return new Spawn(EntityType.getKey(entity.getType()).toString(), entity.getUUID(), EntityBatch.round(entity.getX()), EntityBatch.round(entity.getY()), EntityBatch.round(entity.getZ()));
        }

    }

}
