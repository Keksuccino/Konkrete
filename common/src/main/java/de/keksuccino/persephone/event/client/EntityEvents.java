package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.level.LevelTopic;
import de.keksuccino.persephone.level.LevelTopicClient;
import de.keksuccino.persephone.level.entity.EntityDeathsPacket;
import de.keksuccino.persephone.level.entity.EntitySpawnsPacket;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.text.ComponentConverter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Events about entities, like mobs, vehicles and dropped items. {@link PlayerEvents} has the ones about other players.
 */
public final class EntityEvents {

    private static final Parameter ENTITY_NAME = SharedVariables.builder("entity_name", ParameterType.TEXT).example("Horse").build();
    private static final Parameter OPTIONAL_DISTANCE_TO_PLAYER = Parameter.builder("distance_to_player", ParameterType.DECIMAL).example("4.5").optional().build();
    // Has to be above the events that use it
    private static final SharedSource VEHICLES = new SharedSource(EntityEvents::startVehicleTracker);

    /**
     * A new entity appeared anywhere on the server, also far away from the player and in other dimensions. That's not only mobs, but also dropped items, arrows, experience orbs and so on.
     *
     * <p>Only works in singleplayer and on servers that have Persephone. Entities that only got loaded, that came from another dimension, or that are part of a newly generated area don't count, and players never do. If more than 1000
     * entities spawn in a single tick, the event only happens for the first 1000.</p>
     *
     * <p>The server has to send all of them for as long as there are listeners, so remove them when nobody needs them anymore.</p>
     */
    public static final EventType<EntityInfo> SPAWNED = ClientEvents.<EntityInfo>builder("entity_spawned", Category.WORLD, Availability.WORLD)
            .variable(SharedVariables.ENTITY_KEY, entity -> SharedVariables.writeKey(entity.type()))
            .variable(SharedVariables.ENTITY_UUID, entity -> entity.uuid().toString())
            .variable(SharedVariables.ENTITY_POS_X, entity -> ParameterSyntax.write(entity.position().x()))
            .variable(SharedVariables.ENTITY_POS_Y, entity -> ParameterSyntax.write(entity.position().y()))
            .variable(SharedVariables.ENTITY_POS_Z, entity -> ParameterSyntax.write(entity.position().z()))
            .variable(OPTIONAL_DISTANCE_TO_PLAYER, EntityEvents::writeDistance)
            .variable(SharedVariables.DIMENSION_KEY, entity -> entity.dimension().identifier().toString())
            .variable("is_same_dimension_as_player", ParameterType.BOOLEAN, entity -> Boolean.toString(entity.isInDimensionOfPlayer()))
            .source(fromServer(LevelTopic.ENTITY_SPAWNS))
            .build();

    /**
     * A living entity died anywhere on the server, also far away from the player and in other dimensions. Happens right at the death, so the entity still lies there for a second.
     *
     * <p>Only works in singleplayer and on servers that have Persephone. Players don't count, see {@link PlayerEvents} for them. Everything that only disappears or breaks doesn't count either, like despawning mobs, armor stands, and creepers that
     * explode. If more than 1000 entities die in a single tick, the event only happens for the first 1000.</p>
     *
     * <p>The server has to send all of them for as long as there are listeners, so remove them when nobody needs them anymore.</p>
     */
    public static final EventType<EntityDeath> DIED = ClientEvents.<EntityDeath>builder("entity_died", Category.WORLD, Availability.WORLD)
            .variable(SharedVariables.ENTITY_KEY, death -> SharedVariables.writeKey(death.entity().type()))
            .variable(SharedVariables.ENTITY_UUID, death -> death.entity().uuid().toString())
            .variable(SharedVariables.DEATH_POS_X, death -> ParameterSyntax.write(death.entity().position().x()))
            .variable(SharedVariables.DEATH_POS_Y, death -> ParameterSyntax.write(death.entity().position().y()))
            .variable(SharedVariables.DEATH_POS_Z, death -> ParameterSyntax.write(death.entity().position().z()))
            .variable(OPTIONAL_DISTANCE_TO_PLAYER, death -> writeDistance(death.entity()))
            .variable(SharedVariables.DIMENSION_KEY, death -> death.entity().dimension().identifier().toString())
            .variable("is_same_dimension_as_player", ParameterType.BOOLEAN, death -> Boolean.toString(death.entity().isInDimensionOfPlayer()))
            .variable(Parameter.builder("damage_type", ParameterType.TEXT).example("minecraft:arrow").optional().build(), death -> (death.damageType() != null) ? death.damageType().identifier().toString() : "")
            .variable(Parameter.builder("entity_killed_by_name", ParameterType.TEXT).example("Steve").optional().build(), death -> (death.killer() != null) ? death.killer().name() : "")
            .variable(Parameter.builder("entity_killed_by_key", ParameterType.TEXT).example("minecraft:player").optional().build(), death -> (death.killer() != null) ? SharedVariables.writeKey(death.killer().type()) : "")
            .variable(Parameter.builder("entity_killed_by_uuid", ParameterType.TEXT).example("069a79f4-44e9-4726-a5be-fca90e38aaf5").optional().build(), death -> (death.killer() != null) ? death.killer().uuid().toString() : "")
            .source(fromServer(LevelTopic.ENTITY_DEATHS))
            .build();

    /**
     * The player used an entity, normally with a right-click, and that did something, like trading with a villager, milking a cow or getting into a boat. Attacks don't count. While the player holds the button, this can happen again and again.
     *
     * <p>This doesn't wait for the server, so a server that protects an area can still undo what the player did.</p>
     */
    public static final EventType<NearbyEntity> INTERACTED = nearbyEntityBuilder("entity_interacted").build();

    /**
     * The player started to ride an entity, like a horse or a boat. Sitting down on a cushion counts too. Also happens after joining a world in which the player already rides something, but not if the vehicle only comes along into another
     * dimension.
     */
    public static final EventType<NearbyEntity> MOUNTED = nearbyEntityBuilder("entity_mounted").source(VEHICLES.forEvent()).build();

    /**
     * The player doesn't ride an entity anymore, no matter if they got off, or if the entity died or broke. Doesn't happen when leaving the world. If the player switches right to another entity, this comes before {@link #MOUNTED}.
     */
    public static final EventType<NearbyEntity> DISMOUNTED = nearbyEntityBuilder("entity_dismounted").source(VEHICLES.forEvent()).legacyIdentifiers("entity_unmounted").build();

    private EntityEvents() {
    }

    static void registerAll() {
        ClientEvents.register(SPAWNED, DIED, INTERACTED, MOUNTED, DISMOUNTED);
    }

    // ---------------------------------------- Variables ----------------------------------------

    @NotNull
    private static EventType.Builder<NearbyEntity> nearbyEntityBuilder(@NotNull String id) {
        return ClientEvents.<NearbyEntity>builder(id, Category.WORLD, Availability.WORLD)
                .variable(SharedVariables.ENTITY_KEY, entity -> SharedVariables.writeKey(entity.type()))
                .variable(ENTITY_NAME, NearbyEntity::name)
                .variable(SharedVariables.ENTITY_UUID, entity -> entity.uuid().toString())
                .variable(SharedVariables.ENTITY_POS_X, entity -> ParameterSyntax.write(entity.position().x()))
                .variable(SharedVariables.ENTITY_POS_Y, entity -> ParameterSyntax.write(entity.position().y()))
                .variable(SharedVariables.ENTITY_POS_Z, entity -> ParameterSyntax.write(entity.position().z()));
    }

    @NotNull
    private static String writeDistance(@NotNull EntityInfo entity) {
        return (entity.distanceToPlayer() != null) ? ParameterSyntax.write(entity.distanceToPlayer().doubleValue()) : "";
    }

    // ---------------------------------------- Firing ----------------------------------------

    /**
     * Lets the server send what the event needs, for as long as it has listeners.
     */
    @NotNull
    private static <T> EventType.Source<T> fromServer(@NotNull LevelTopic topic) {
        return event -> {
            LevelTopicClient.INSTANCE.addUser(topic, new LevelTopicClient.User() {

                @Override
                public boolean hasListeners() {
                    return event.hasListeners();
                }

                @Override
                public void clear() {
                }

            });
            LevelTopicClient.INSTANCE.use(topic);
            // The client checks on its own if there still are listeners
            return () -> {};
        };
    }

    /**
     * Gets called when the server sent something, never call this yourself.
     */
    @ApiStatus.Internal
    public static void onSpawnsReceived(@NotNull EntitySpawnsPacket packet) {
        fireAll(SPAWNED, reader -> reader.readSpawns(packet));
    }

    /**
     * Gets called when the server sent something, never call this yourself.
     */
    @ApiStatus.Internal
    public static void onDeathsReceived(@NotNull EntityDeathsPacket packet) {
        fireAll(DIED, reader -> reader.readDeaths(packet));
    }

    private static <T> void fireAll(@NotNull EventType<T> event, @NotNull Function<EntityPacketReader, List<T>> entities) {
        LocalPlayer player = Minecraft.getInstance().player;
        if ((player == null) || !event.hasListeners()) return;
        Object session = LevelTopicClient.getSession();
        for (T entity : entities.apply(new EntityPacketReader(player.level().dimension(), player.position()))) {
            // A listener can leave the world, which also makes the rest of the packet pointless
            if (LevelTopicClient.getSession() != session) return;
            event.fire(entity);
        }
    }

    /**
     * Gets called by the game, never call this yourself.
     */
    @ApiStatus.Internal
    public static void onInteracted(@NotNull Entity entity) {
        if (INTERACTED.hasListeners()) EndOfTick.fire(INTERACTED, NearbyEntity.of(entity));
    }

    @NotNull
    private static Runnable startVehicleTracker() {
        VehicleTracker tracker = new VehicleTracker(vehicle -> {
            // A listener of DISMOUNTED could have left the world right before this
            if (LevelTopicClient.getSession() != null) MOUNTED.fireLazily(() -> NearbyEntity.of(vehicle));
        }, vehicle -> DISMOUNTED.fireLazily(() -> NearbyEntity.of(vehicle)));
        return ClientHooks.TICK_END.register(() -> {
            Minecraft minecraft = Minecraft.getInstance();
            LocalPlayer player = minecraft.player;
            if (player == null) {
                tracker.onNoWorld();
            } else if (player.connection.hasClientLoaded() && !minecraft.isPaused()) {
                tracker.onTick(player.connection, player.level(), player.getVehicle());
            }
        })::remove;
    }

    // ---------------------------------------- Data ----------------------------------------

    /**
     * An entity that can be anywhere on the server, with the values from the moment when something happened to it. The client doesn't have to know the entity itself.
     *
     * @param position Where its feet were. Has up to three decimals.
     * @param distanceToPlayer In blocks, from the feet of the player. NULL if the player is in another dimension.
     */
    public record EntityInfo(@NotNull EntityType<?> type, @NotNull UUID uuid, @NotNull ResourceKey<Level> dimension, @NotNull Vec3 position, @Nullable Double distanceToPlayer) {

        public boolean isInDimensionOfPlayer() {
            return this.distanceToPlayer != null;
        }

    }

    /**
     * @param damageType What caused the death. NULL for special damage of mods and data packs that has no ID.
     * @param killer NULL if nobody had to do with it.
     */
    public record EntityDeath(@NotNull EntityInfo entity, @Nullable ResourceKey<DamageType> damageType, @Nullable Killer killer) {
    }

    /**
     * Who killed an entity. If someone shot it, that's the shooter and not the arrow. Can also be a thing like a falling anvil, or the last one who attacked the entity before it died because of something else.
     *
     * @param name Without formatting. Can have any text in it, because players can name mobs.
     */
    public record Killer(@NotNull EntityType<?> type, @NotNull UUID uuid, @NotNull String name) {
    }

    /**
     * An entity that the player did something with.
     *
     * @param entity The entity itself, which can change or disappear at any time. Everything else has the values from the moment when it happened.
     * @param name Without formatting. Can have any text in it, because players can name mobs.
     * @param position Where its feet were.
     */
    public record NearbyEntity(@NotNull Entity entity, @NotNull UUID uuid, @NotNull String name, @NotNull Vec3 position) {

        @NotNull
        static NearbyEntity of(@NotNull Entity entity) {
            return new NearbyEntity(entity, entity.getUUID(), ComponentConverter.toPlainText(entity.getDisplayName()), entity.position());
        }

        @NotNull
        public EntityType<?> type() {
            return this.entity.getType();
        }

    }

}
