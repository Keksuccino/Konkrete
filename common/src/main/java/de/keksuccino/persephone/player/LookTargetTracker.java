package de.keksuccino.persephone.player;

import de.keksuccino.persephone.lifecycle.ClientHook;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;

/**
 * Checks after every tick which block or entity the player looks at, and tells when that changes. Only works in the main thread of the client.
 *
 * <pre>{@code
 * LookTargetTracker tracker = LookTargetTracker.start(20.0D, new LookTargetTracker.Listener() {
 *
 *     public void onEntityChanged(LookTargetTracker.LookedEntity previous, LookTargetTracker.LookedEntity current) {
 *         if (current != null) showName(current.entity());
 *     }
 *
 * });
 * // Later, when it's not needed anymore
 * tracker.stop();
 * }</pre>
 *
 * <p>The player only looks at one thing at a time, so there is no block while an entity is in front of it. What the player already looks at when the tracker starts doesn't count as change.
 * Use {@link LookTargets} to only check it once, or in every frame.</p>
 */
public final class LookTargetTracker {

    private final double maxDistance;
    private final Listener listener;
    private final ClientHook.Listener tickListener;
    @Nullable
    private LookedBlock block;
    @Nullable
    private LookedEntity entity;
    private boolean stopped = false;

    private LookTargetTracker(double maxDistance, @NotNull Listener listener) {
        this.maxDistance = maxDistance;
        this.listener = Objects.requireNonNull(listener);
        this.setTargets(this.findTarget());
        this.tickListener = ClientHooks.TICK_END.register(this::tick);
    }

    /**
     * Starts to check after every tick what the player looks at. Only call this in the main thread of the client. The listener doesn't get told about what the player already looks at, but
     * {@link #getBlock()} and {@link #getEntity()} already return it.
     *
     * @param maxDistance In blocks, starting at the eyes.
     * @param listener Runs in the main thread. If the player leaves the world, it gets NULL as new target.
     * @return Keep this and call {@link #stop()} when nobody needs the tracker anymore. It runs until then, also after leaving the world.
     */
    @NotNull
    public static LookTargetTracker start(double maxDistance, @NotNull Listener listener) {
        return new LookTargetTracker(maxDistance, listener);
    }

    /**
     * Stops the tracker for good. The listener doesn't get told about anything anymore, also not that the player stops looking at the current target.
     */
    public void stop() {
        this.stopped = true;
        this.tickListener.remove();
        this.block = null;
        this.entity = null;
    }

    /**
     * @return NULL if the player looks at no block.
     */
    @Nullable
    public LookedBlock getBlock() {
        return this.block;
    }

    /**
     * @return NULL if the player looks at no entity.
     */
    @Nullable
    public LookedEntity getEntity() {
        return this.entity;
    }

    private void tick() {
        LookedBlock previousBlock = this.block;
        LookedEntity previousEntity = this.entity;
        this.setTargets(this.findTarget());
        LookedBlock currentBlock = this.block;
        LookedEntity currentEntity = this.entity;
        if (!LookedBlock.isSame(previousBlock, currentBlock)) this.listener.onBlockChanged(previousBlock, currentBlock);
        // The listener could have stopped the tracker
        if (!this.stopped && !LookedEntity.isSame(previousEntity, currentEntity)) this.listener.onEntityChanged(previousEntity, currentEntity);
    }

    private void setTargets(@Nullable Object target) {
        this.block = (target instanceof LookedBlock lookedBlock) ? lookedBlock : null;
        this.entity = (target instanceof LookedEntity lookedEntity) ? lookedEntity : null;
    }

    /**
     * @return A {@link LookedBlock}, a {@link LookedEntity} or NULL.
     */
    @Nullable
    private Object findTarget() {
        Minecraft minecraft = Minecraft.getInstance();
        Entity viewer = minecraft.getCameraEntity();
        if ((viewer == null) || (minecraft.level == null)) return null;
        HitResult hit = LookTargets.find(viewer, this.maxDistance, 1.0F);
        if (hit == null) return null;
        double distance = Math.sqrt(hit.getLocation().distanceToSqr(viewer.getEyePosition()));
        if (hit instanceof EntityHitResult entityHit) return new LookedEntity(entityHit.getEntity(), entityHit.getEntity().position(), distance);
        BlockPos pos = ((BlockHitResult) hit).getBlockPos().immutable();
        return new LookedBlock(pos, minecraft.level.getBlockState(pos), minecraft.level.dimension(), distance);
    }

    /**
     * Both methods get NULL if there is no target. The distance and the position of a target can change without a call, because it still is the same target then.
     */
    public interface Listener {

        /**
         * Also gets called if the block at the same position changes, like a door that opens.
         */
        default void onBlockChanged(@Nullable LookedBlock previous, @Nullable LookedBlock current) {
        }

        default void onEntityChanged(@Nullable LookedEntity previous, @Nullable LookedEntity current) {
        }

    }

    /**
     * @param distance From the eyes of the player to the point they look at, in blocks.
     */
    public record LookedBlock(@NotNull BlockPos pos, @NotNull BlockState state, @NotNull ResourceKey<Level> dimension, double distance) {

        private static boolean isSame(@Nullable LookedBlock first, @Nullable LookedBlock second) {
            if ((first == null) || (second == null)) return first == second;
            return first.pos.equals(second.pos) && (first.state == second.state) && (first.dimension == second.dimension);
        }

    }

    /**
     * @param entity Can be dead or removed when the player stops looking at it, but still has its last position.
     * @param position Where the entity was while the player looked at it, which is the position of its feet.
     * @param distance From the eyes of the player to the point they look at, in blocks.
     */
    public record LookedEntity(@NotNull Entity entity, @NotNull Vec3 position, double distance) {

        private static boolean isSame(@Nullable LookedEntity first, @Nullable LookedEntity second) {
            if ((first == null) || (second == null)) return first == second;
            // The same entity gets a new object when the server sends it again
            return first.entity.getUUID().equals(second.entity.getUUID());
        }

    }

}
