package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.level.LevelTopicClient;
import de.keksuccino.persephone.lifecycle.ClientHook;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.player.LookTargetTracker;
import de.keksuccino.persephone.player.VisibleEntities;
import de.keksuccino.persephone.player.VisibleEntityTracker;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;

/**
 * Events about what the player looks at and sees.
 *
 * <p>Looking at something means that the crosshair points at it, up to {@value #MAX_LOOK_DISTANCE} blocks away. That's only one thing at a time, so the block behind an entity doesn't count. Seeing something means that it's anywhere on the
 * screen.</p>
 *
 * <p>What the player looked at or saw before always comes first, and then the new things. Joining a world starts with nothing, so the first things there count as new, but leaving it is no reason for an event. While a world or a dimension
 * loads, all of these events wait until the loading screen is gone.</p>
 */
public final class SightEvents {

    /** Farther than players can reach, so things that are only close count too. */
    private static final double MAX_LOOK_DISTANCE = 20.0D;
    /** The game itself already hides most entities at a much smaller distance. */
    private static final double MAX_SIGHT_DISTANCE = 200.0D;

    // Have to be above the events that use them
    private static final SharedSource LOOKING = new SharedSource(() -> startInMainThread(SightEvents::startLooking));
    private static final SharedSource SEEING = new SharedSource(() -> startInMainThread(SightEvents::startSeeing));

    /** The crosshair started to point at a block, or the block that it points at became another one. Blocks that only change their state, like doors that open, stay the same block. */
    public static final EventType<LookTargetTracker.LookedBlock> STARTED_LOOKING_AT_BLOCK = lookedBlockBuilder("started_looking_at_block").legacyIdentifiers("start_looking_at_block", "looking_at_block").build();

    /**
     * The crosshair doesn't point at a block anymore, no matter if it points at something else now, or only into the sky. Also happens if the block breaks, if an entity gets in front of it, and if the player gets too far away. The data is
     * from the last moment they looked at it.
     */
    public static final EventType<LookTargetTracker.LookedBlock> STOPPED_LOOKING_AT_BLOCK = lookedBlockBuilder("stopped_looking_at_block").legacyIdentifiers("stop_looking_at_block").build();

    /** The crosshair started to point at an entity. Only for the ones that the crosshair can hit in the game, so not for things like items on the ground. */
    public static final EventType<LookTargetTracker.LookedEntity> STARTED_LOOKING_AT_ENTITY = lookedEntityBuilder("started_looking_at_entity").legacyIdentifiers("start_looking_at_entity", "looking_at_entity").build();

    /** The crosshair doesn't point at an entity anymore, also because it died or because something got in front of it. The data is from the last moment the player looked at it. */
    public static final EventType<LookTargetTracker.LookedEntity> STOPPED_LOOKING_AT_ENTITY = lookedEntityBuilder("stopped_looking_at_entity").legacyIdentifiers("stop_looking_at_entity").build();

    /**
     * An entity came into sight, up to {@value #MAX_SIGHT_DISTANCE} blocks away. {@link VisibleEntities} explains what counts as visible. Happens for every entity on its own, so it can happen a lot of times at once, for example when the
     * player turns around.
     */
    public static final EventType<VisibleEntityTracker.SeenEntity> ENTITY_ENTERED_SIGHT = seenEntityBuilder("entity_entered_sight").legacyIdentifiers("entity_starts_being_in_sight", "entity_in_sight").build();

    /** An entity got out of sight, for example because the player turned around, because it went behind a wall, or because it died. The data is from the last moment the player saw it. */
    public static final EventType<VisibleEntityTracker.SeenEntity> ENTITY_LEFT_SIGHT = seenEntityBuilder("entity_left_sight").legacyIdentifiers("entity_stops_being_in_sight").build();

    private SightEvents() {
    }

    static void registerAll() {
        ClientEvents.register(STARTED_LOOKING_AT_BLOCK, STOPPED_LOOKING_AT_BLOCK, STARTED_LOOKING_AT_ENTITY, STOPPED_LOOKING_AT_ENTITY, ENTITY_ENTERED_SIGHT, ENTITY_LEFT_SIGHT);
    }

    // ---------------------------------------- Builders ----------------------------------------

    @NotNull
    private static EventType.Builder<LookTargetTracker.LookedBlock> lookedBlockBuilder(@NotNull String id) {
        return BlockEvents.blockBuilder(id, LookTargetTracker.LookedBlock::state, LookTargetTracker.LookedBlock::pos)
                .variable(SharedVariables.DISTANCE_TO_PLAYER, block -> ParameterSyntax.write(block.distance()))
                .source(LOOKING.forEvent());
    }

    @NotNull
    private static EventType.Builder<LookTargetTracker.LookedEntity> lookedEntityBuilder(@NotNull String id) {
        return entityBuilder(id, LOOKING, LookTargetTracker.LookedEntity::entity, LookTargetTracker.LookedEntity::position, LookTargetTracker.LookedEntity::distance);
    }

    @NotNull
    private static EventType.Builder<VisibleEntityTracker.SeenEntity> seenEntityBuilder(@NotNull String id) {
        return entityBuilder(id, SEEING, VisibleEntityTracker.SeenEntity::entity, VisibleEntityTracker.SeenEntity::position, VisibleEntityTracker.SeenEntity::distance);
    }

    /**
     * The type and the UUID of an entity never change, so these can come from the entity itself. Everything else has to be a part of the data.
     */
    @NotNull
    private static <T> EventType.Builder<T> entityBuilder(@NotNull String id, @NotNull SharedSource source, @NotNull Function<T, Entity> entity, @NotNull Function<T, Vec3> position, @NotNull ToDoubleFunction<T> distance) {
        return ClientEvents.<T>builder(id, Category.WORLD, Availability.WORLD)
                .variable(SharedVariables.ENTITY_KEY, data -> SharedVariables.writeKey(entity.apply(data).getType()))
                .variable(SharedVariables.ENTITY_UUID, data -> entity.apply(data).getStringUUID())
                .variable(SharedVariables.ENTITY_POS_X, data -> ParameterSyntax.write(position.apply(data).x()))
                .variable(SharedVariables.ENTITY_POS_Y, data -> ParameterSyntax.write(position.apply(data).y()))
                .variable(SharedVariables.ENTITY_POS_Z, data -> ParameterSyntax.write(position.apply(data).z()))
                .variable(SharedVariables.DISTANCE_TO_PLAYER, data -> ParameterSyntax.write(distance.applyAsDouble(data)))
                .source(source.forEvent());
    }

    // ---------------------------------------- Sources ----------------------------------------

    /**
     * Connects sources, which can start and stop in every thread, with trackers, which only work in the main thread.
     *
     * @param starter Starts a tracker and returns what stops it again. Both run after the current or the next tick.
     * @return Stops the tracker.
     */
    @NotNull
    static Runnable startInMainThread(@NotNull Supplier<Runnable> starter) {
        AtomicBoolean stopped = new AtomicBoolean();
        AtomicReference<Runnable> stop = new AtomicReference<>();
        ClientExecutor.TICK_END.execute(() -> {
            if (!stopped.get()) stop.set(starter.get());
        });
        return () -> {
            stopped.set(true);
            // The executor keeps the order, so this always runs after the start. There is nothing to stop if the tracker never started, or failed to.
            ClientExecutor.TICK_END.execute(() -> {
                Runnable currentStop = stop.get();
                if (currentStop != null) currentStop.run();
            });
        };
    }

    @NotNull
    private static Runnable startLooking() {
        LookWatcher watcher = new LookWatcher(LevelTopicClient::getSession);
        // Doesn't need the listener, because the watcher has its own rules for what counts as change
        LookTargetTracker tracker = LookTargetTracker.start(MAX_LOOK_DISTANCE, new LookTargetTracker.Listener() {});
        Runnable update = () -> {
            LocalPlayer player = Minecraft.getInstance().player;
            watcher.update((player != null) && player.connection.hasClientLoaded(), tracker.getBlock(), tracker.getEntity());
        };
        update.run();
        // Runs after the tick of the tracker, because hooks keep the order
        ClientHook.Listener tickListener = ClientHooks.TICK_END.register(update);
        return () -> {
            tickListener.remove();
            tracker.stop();
        };
    }

    @NotNull
    private static Runnable startSeeing() {
        return VisibleEntityTracker.start(MAX_SIGHT_DISTANCE, new SightWatcher(LevelTopicClient::getSession))::stop;
    }

    /**
     * Finds out when the player starts and stops looking at something.
     */
    static final class LookWatcher {

        private final Supplier<Object> currentSession;
        private boolean started = false;
        @Nullable
        private Object session;
        @Nullable
        private LookTargetTracker.LookedBlock block;
        @Nullable
        private LookTargetTracker.LookedEntity entity;

        /**
         * @param currentSession See {@link LevelTopicClient#getSession()}.
         */
        LookWatcher(@NotNull Supplier<Object> currentSession) {
            this.currentSession = currentSession;
        }

        /**
         * Has to get called after every tick, also while the player is in no world. The first targets don't count as change.
         *
         * @param loaded If the world finished loading. Nothing changes until then, because the player only sees the loading screen.
         */
        void update(boolean loaded, @Nullable LookTargetTracker.LookedBlock currentBlock, @Nullable LookTargetTracker.LookedEntity hitEntity) {
            Object currentSession = this.currentSession.get();
            if (currentSession != this.session) {
                this.session = currentSession;
                this.block = null;
                this.entity = null;
            }
            if ((currentSession != null) && !loaded) return;
            LookTargetTracker.LookedEntity currentEntity = getWholeEntity(hitEntity);
            LookTargetTracker.LookedBlock previousBlock = this.block;
            LookTargetTracker.LookedEntity previousEntity = this.entity;
            this.block = currentBlock;
            this.entity = currentEntity;
            boolean first = !this.started;
            this.started = true;
            if (first) return;
            boolean blockChanged = !isSameBlock(previousBlock, currentBlock);
            boolean entityChanged = !isSameEntity(previousEntity, currentEntity);
            if (blockChanged && (previousBlock != null)) STOPPED_LOOKING_AT_BLOCK.fire(previousBlock);
            if (entityChanged && (previousEntity != null)) STOPPED_LOOKING_AT_ENTITY.fire(previousEntity);
            // The listeners can do everything, also leave the world
            if (this.currentSession.get() != currentSession) return;
            if (blockChanged && (currentBlock != null)) STARTED_LOOKING_AT_BLOCK.fire(currentBlock);
            if (entityChanged && (currentEntity != null)) STARTED_LOOKING_AT_ENTITY.fire(currentEntity);
        }

        private static boolean isSameBlock(@Nullable LookTargetTracker.LookedBlock first, @Nullable LookTargetTracker.LookedBlock second) {
            if ((first == null) || (second == null)) return first == second;
            return first.pos().equals(second.pos()) && first.state().is(second.state().getBlock()) && (first.dimension() == second.dimension());
        }

        private static boolean isSameEntity(@Nullable LookTargetTracker.LookedEntity first, @Nullable LookTargetTracker.LookedEntity second) {
            if ((first == null) || (second == null)) return first == second;
            return first.entity().getUUID().equals(second.entity().getUUID());
        }

        /**
         * The crosshair always hits one of the parts of an ender dragon, and these have their own UUIDs that nobody else knows.
         */
        @Nullable
        private static LookTargetTracker.LookedEntity getWholeEntity(@Nullable LookTargetTracker.LookedEntity target) {
            if ((target == null) || !(target.entity() instanceof EnderDragonPart part)) return target;
            return new LookTargetTracker.LookedEntity(part.parentMob, part.parentMob.position(), target.distance());
        }

    }

    /**
     * Tells when entities come into sight and get out of it. For the tracker, leaving the world is a reason to get out of sight, but not for the events.
     */
    static final class SightWatcher implements VisibleEntityTracker.Listener {

        private final Supplier<Object> currentSession;
        /** The one that the entities were seen in. */
        @Nullable
        private Object session;

        /**
         * @param currentSession See {@link LevelTopicClient#getSession()}.
         */
        SightWatcher(@NotNull Supplier<Object> currentSession) {
            this.currentSession = currentSession;
            this.session = currentSession.get();
        }

        @Override
        public void onEntityEntered(@NotNull VisibleEntityTracker.SeenEntity entity) {
            this.session = this.currentSession.get();
            // A listener of another entity could have left the world
            if (this.session != null) ENTITY_ENTERED_SIGHT.fire(entity);
        }

        @Override
        public void onEntityLeft(@NotNull VisibleEntityTracker.SeenEntity entity) {
            Object currentSession = this.currentSession.get();
            if ((currentSession != null) && (currentSession == this.session)) ENTITY_LEFT_SIGHT.fire(entity);
        }

    }

}
