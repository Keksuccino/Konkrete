package de.keksuccino.persephone.level.entity;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tells a client which entities died in one tick of the server.
 *
 * @param deaths The ones of every dimension, by the ID of the dimension.
 */
@ApiStatus.Internal
public record EntityDeathsPacket(@Nullable Map<String, List<Death>> deaths) {

    /**
     * @param damageType NULL if it's not in the registry.
     * @param killer NULL if nobody killed the entity.
     */
    public record Death(@Nullable String type, @Nullable UUID uuid, double x, double y, double z, @Nullable String damageType, @Nullable Killer killer) {

        @NotNull
        static Death of(@NotNull LivingEntity entity, @NotNull DamageSource source) {
            String damageType = source.typeHolder().unwrapKey().map(ResourceKey::identifier).map(Object::toString).orElse(null);
            Entity killer = findKiller(entity, source);
            return new Death(EntityType.getKey(entity.getType()).toString(), entity.getUUID(), EntityBatch.round(entity.getX()), EntityBatch.round(entity.getY()), EntityBatch.round(entity.getZ()), damageType, (killer != null) ? Killer.of(killer) : null);
        }

        /**
         * The one who caused the damage, like the shooter of an arrow. Without one, it's the thing that did it, like a falling anvil, and then the last one who attacked the entity, for example if it ran into lava after that.
         */
        @Nullable
        private static Entity findKiller(@NotNull LivingEntity entity, @NotNull DamageSource source) {
            if (source.getEntity() != null) return source.getEntity();
            return (source.getDirectEntity() != null) ? source.getDirectEntity() : entity.getKillCredit();
        }

    }

    /**
     * @param name NULL if it's only the name of the type, which the client knows in its own language.
     */
    public record Killer(@Nullable String type, @Nullable UUID uuid, @Nullable String name) {

        /** Names of entities have no limit, and translations in them can make them a lot longer than they look. */
        private static final int MAX_NAME_LENGTH = 256;

        @NotNull
        static Killer of(@NotNull Entity killer) {
            String name = killer.getDisplayName().getString(MAX_NAME_LENGTH);
            boolean typeName = name.equals(killer.getType().getDescription().getString(MAX_NAME_LENGTH));
            return new Killer(EntityType.getKey(killer.getType()).toString(), killer.getUUID(), typeName ? null : replaceBrokenCharacters(name));
        }

        /**
         * Names can have broken halves of emojis in them, also because of the limit. A single one would stop the whole packet, because UTF-8 can't have them. Java writes a question mark for them.
         */
        @NotNull
        static String replaceBrokenCharacters(@NotNull String text) {
            return new String(text.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        }

    }

}
