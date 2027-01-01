package de.keksuccino.persephone.player;

import de.keksuccino.persephone.lifecycle.ClientHook;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Checks after every tick which entities the player sees, and tells when one of them comes into sight or gets out of it. Only works in the main thread of the client. {@link VisibleEntities} explains what counts as visible.
 *
 * <pre>{@code
 * VisibleEntityTracker tracker = VisibleEntityTracker.start(50.0D, new VisibleEntityTracker.Listener() {
 *
 *     public void onEntityEntered(VisibleEntityTracker.SeenEntity entity) {
 *         if (entity.entity() instanceof Creeper) playWarningSound();
 *     }
 *
 * });
 * // Later, when it's not needed anymore
 * tracker.stop();
 * }</pre>
 *
 * <p>Entities that the player already sees when the tracker starts don't count as change. Every tracker does all the work on its own, so share one if several things need the same distance.</p>
 */
public final class VisibleEntityTracker {

    private final Supplier<Sight> sight;
    private final Listener listener;
    private final ClientHook.Listener tickListener;
    /** The same entity gets a new object when the server sends it again, but keeps its UUID. */
    private final Map<UUID, Sighting> sightings = new HashMap<>();
    private int tick = 0;
    private boolean started = false;
    private boolean stopped = false;

    /**
     * @param sight Gets called after every tick. Returns NULL if nobody can tell right now what the player sees, which changes nothing.
     */
    VisibleEntityTracker(@NotNull Supplier<Sight> sight, @NotNull Listener listener) {
        this.sight = sight;
        this.listener = Objects.requireNonNull(listener);
        this.tick();
        this.tickListener = ClientHooks.TICK_END.register(this::tick);
    }

    /**
     * Starts to check after every tick what the player sees. Only call this in the main thread of the client. The listener doesn't get told about entities that the player already sees, but {@link #getEntities()} already has them.
     *
     * @param maxDistance In blocks, starting at the camera.
     * @param listener Runs in the main thread. If the player leaves the world, all entities get out of sight. While a world or a dimension loads, the tracker waits until the loading screen is gone.
     * @return Keep this and call {@link #stop()} when nobody needs the tracker anymore. It runs until then, also after leaving the world.
     */
    @NotNull
    public static VisibleEntityTracker start(double maxDistance, @NotNull Listener listener) {
        return new VisibleEntityTracker(() -> getCurrentSight(maxDistance), listener);
    }

    @Nullable
    private static Sight getCurrentSight(double maxDistance) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if ((minecraft.level == null) || (player == null)) return Sight.NOTHING;
        // Nothing moves while the game is paused, and the loading screen hides the world until it's there
        if (minecraft.isPaused() || !player.connection.hasClientLoaded()) return null;
        CameraView view = CameraView.getCurrent(maxDistance);
        return (view != null) ? new Sight(VisibleEntities.find(view, minecraft.level.entitiesForRendering()), view.getEyes()) : null;
    }

    /**
     * Stops the tracker for good. The listener doesn't get told about anything anymore, also not that the entities get out of sight.
     */
    public void stop() {
        this.stopped = true;
        this.tickListener.remove();
        this.sightings.clear();
    }

    /**
     * @return A new list with everything that the player saw after the last tick, in no special order.
     */
    @NotNull
    public List<SeenEntity> getEntities() {
        List<SeenEntity> entities = new ArrayList<>(this.sightings.size());
        for (Sighting sighting : this.sightings.values()) entities.add(sighting.toSeenEntity());
        return entities;
    }

    private void tick() {
        Sight current = this.sight.get();
        if (current == null) return;
        this.tick++;
        List<SeenEntity> entered = new ArrayList<>();
        for (Entity entity : current.entities()) {
            Sighting sighting = this.sightings.get(entity.getUUID());
            boolean isNew = sighting == null;
            if (isNew) {
                sighting = new Sighting();
                this.sightings.put(entity.getUUID(), sighting);
            }
            sighting.update(entity, current.eyes(), this.tick);
            if (isNew) entered.add(sighting.toSeenEntity());
        }
        List<SeenEntity> left = this.removeOldSightings();
        boolean first = !this.started;
        this.started = true;
        if (first) return;
        // The listener can stop the tracker at any time
        for (SeenEntity entity : left) {
            if (!this.stopped) this.listener.onEntityLeft(entity);
        }
        for (SeenEntity entity : entered) {
            if (!this.stopped) this.listener.onEntityEntered(entity);
        }
    }

    @NotNull
    private List<SeenEntity> removeOldSightings() {
        List<SeenEntity> left = new ArrayList<>();
        Iterator<Sighting> iterator = this.sightings.values().iterator();
        while (iterator.hasNext()) {
            Sighting sighting = iterator.next();
            if (sighting.tick == this.tick) continue;
            iterator.remove();
            left.add(sighting.toSeenEntity());
        }
        return left;
    }

    /**
     * If entities come into sight and get out of it in the same tick, the ones that got out of it come first.
     */
    public interface Listener {

        default void onEntityEntered(@NotNull SeenEntity entity) {
        }

        /**
         * Also gets called if the entity dies, despawns, or gets too far away.
         *
         * @param entity From the last time that the player saw it.
         */
        default void onEntityLeft(@NotNull SeenEntity entity) {
        }

    }

    /**
     * An entity at the moment when the player saw it.
     *
     * @param entity Can be dead or removed, and its own position changes all the time.
     * @param position Where the entity was at that moment, which is the position of its feet.
     * @param distance From the eyes of the player to the position, in blocks.
     */
    public record SeenEntity(@NotNull Entity entity, @NotNull Vec3 position, double distance) {
    }

    /**
     * What the player sees after a tick.
     */
    record Sight(@NotNull List<Entity> entities, @NotNull Vec3 eyes) {

        private static final Sight NOTHING = new Sight(List.of(), Vec3.ZERO);

    }

    /**
     * The last time the player saw an entity. Gets updated after every tick, so it only calculates things when someone needs them.
     */
    private static final class Sighting {

        private Entity entity;
        private Vec3 position;
        private Vec3 eyes;
        private int tick;

        private void update(@NotNull Entity entity, @NotNull Vec3 eyes, int tick) {
            this.entity = entity;
            this.position = entity.position();
            this.eyes = eyes;
            this.tick = tick;
        }

        @NotNull
        private SeenEntity toSeenEntity() {
            return new SeenEntity(this.entity, this.position, this.eyes.distanceTo(this.position));
        }

    }

}
