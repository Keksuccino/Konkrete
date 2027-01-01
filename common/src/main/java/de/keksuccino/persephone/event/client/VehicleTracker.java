package de.keksuccino.persephone.event.client;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.function.Consumer;

/**
 * Finds out when the player starts and stops riding something, by comparing the vehicle after every tick. What the player already rides when the tracker starts doesn't count.
 *
 * <p>Not a {@link ChangeDetector}, because a vehicle that comes along into another dimension is a new object there, and it arrives later than the player.</p>
 */
final class VehicleTracker {

    /** How long a vehicle can take to follow the player into another dimension. The server only sends it some moments after the client loaded the new one. */
    static final int MAX_TICKS_TO_FOLLOW = 40;

    private final Consumer<Entity> mounted;
    private final Consumer<Entity> dismounted;
    private boolean started = false;
    @Nullable
    private Object session;
    @Nullable
    private Entity vehicle;
    private int ticksWithoutVehicle = 0;

    VehicleTracker(@NotNull Consumer<Entity> mounted, @NotNull Consumer<Entity> dismounted) {
        this.mounted = mounted;
        this.dismounted = dismounted;
    }

    /**
     * Has to get called while the player is in no world.
     */
    void onNoWorld() {
        this.started = true;
        this.session = null;
        this.vehicle = null;
    }

    /**
     * Has to get called after every tick in which the world is loaded and not paused. While it still loads, nobody knows yet if the player rides something.
     *
     * @param currentSession A different object after every join.
     * @param level Where the player is.
     */
    void onTick(@NotNull Object currentSession, @NotNull Level level, @Nullable Entity currentVehicle) {
        boolean first = !this.started;
        this.started = true;
        if (currentSession != this.session) {
            this.session = currentSession;
            this.vehicle = null;
        }
        Entity previousVehicle = this.vehicle;
        if (currentVehicle == null) {
            if ((previousVehicle == null) || this.canStillFollow(previousVehicle, level)) return;
            this.vehicle = null;
            this.dismounted.accept(previousVehicle);
            return;
        }
        this.ticksWithoutVehicle = 0;
        this.vehicle = currentVehicle;
        // It keeps its UUID in other dimensions
        if (first || ((previousVehicle != null) && previousVehicle.getUUID().equals(currentVehicle.getUUID()))) return;
        if (previousVehicle != null) this.dismounted.accept(previousVehicle);
        this.mounted.accept(currentVehicle);
    }

    private boolean canStillFollow(@NotNull Entity previousVehicle, @NotNull Level level) {
        if ((previousVehicle.level() != level) && (++this.ticksWithoutVehicle <= MAX_TICKS_TO_FOLLOW)) return true;
        this.ticksWithoutVehicle = 0;
        return false;
    }

}
