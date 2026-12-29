package de.keksuccino.persephone.player;

import de.keksuccino.persephone.lifecycle.ClientHook;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * How much the camera moved and turned from the last tick to this one, for example to let HUD elements swing. Only works in the main thread of the client.
 * The camera is the player, or the entity a spectator looks through.
 *
 * <p>Only costs something while something asks for it. So the first value after 5 seconds without a call always is 0, and so are the ones right after the camera switched to another entity. Always ask
 * in every frame or tick, and not only once.</p>
 *
 * <p>The values only change once per tick, so things that move with them look jerky without some smoothing between the frames.</p>
 */
public final class CameraMovement {

    private static final int STOP_AFTER_UNUSED_TICKS = 100;

    private static final MovementSampler SAMPLER = new MovementSampler();
    @Nullable
    private static ClientHook.Listener tickListener;
    private static int unusedTicks;

    private CameraMovement() {
    }

    /**
     * @return How much the camera moved to the east (positive) or west (negative), in blocks per tick. This is the X axis of the world, no matter where the camera looks. For left and right as the
     *         player sees it, the X and Z movement have to get rotated by the yaw of the camera.
     */
    public static double getDeltaX() {
        return use().deltaX;
    }

    /**
     * @return How much the camera moved up (positive) or down (negative), in blocks per tick.
     */
    public static double getDeltaY() {
        return use().deltaY;
    }

    /**
     * @return How much the camera moved to the south (positive) or north (negative), in blocks per tick. This is the Z axis of the world, no matter where the camera looks. For forwards and backwards
     *         as the player sees it, the X and Z movement have to get rotated by the yaw of the camera.
     */
    public static double getDeltaZ() {
        return use().deltaZ;
    }

    /**
     * @return How much the camera turned up (negative) or down (positive), in degrees per tick.
     */
    public static float getDeltaPitch() {
        return use().deltaPitch;
    }

    /**
     * @return How much the camera turned to the left (negative) or right (positive), in degrees per tick. Always takes the short way, so it is between -180 and 180.
     */
    public static float getDeltaYaw() {
        return use().deltaYaw;
    }

    @NotNull
    private static MovementSampler use() {
        unusedTicks = 0;
        if (tickListener == null) {
            tickListener = ClientHooks.TICK_START.register(CameraMovement::tick);
            // The next tick then already has something to compare with
            sample();
        }
        return SAMPLER;
    }

    private static void tick() {
        if (++unusedTicks > STOP_AFTER_UNUSED_TICKS) {
            if (tickListener != null) tickListener.remove();
            tickListener = null;
            SAMPLER.reset();
            return;
        }
        sample();
    }

    private static void sample() {
        Entity camera = Minecraft.getInstance().getCameraEntity();
        if (camera != null) {
            SAMPLER.sample(camera, camera.getX(), camera.getY(), camera.getZ(), camera.getXRot(), camera.getYRot());
        } else {
            SAMPLER.reset();
        }
    }

}
