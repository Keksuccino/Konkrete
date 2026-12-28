package de.keksuccino.persephone.player;

import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Calculates how much something moved and turned between two samples.
 */
final class MovementSampler {

    /** What got sampled the last time. The first sample of something new has nothing to compare with, so it counts as no movement instead of a jump from another place. */
    @Nullable
    private Object target;
    private double x;
    private double y;
    private double z;
    private float pitch;
    private float yaw;
    double deltaX;
    double deltaY;
    double deltaZ;
    float deltaPitch;
    float deltaYaw;

    void sample(@NotNull Object target, double x, double y, double z, float pitch, float yaw) {
        boolean comparable = this.target == target;
        this.deltaX = comparable ? (x - this.x) : 0.0D;
        this.deltaY = comparable ? (y - this.y) : 0.0D;
        this.deltaZ = comparable ? (z - this.z) : 0.0D;
        this.deltaPitch = comparable ? (pitch - this.pitch) : 0.0F;
        // The game doesn't keep the yaw between -180 and 180 degrees, but sometimes resets it to that, which must not look like a full turn
        this.deltaYaw = comparable ? Mth.wrapDegrees(yaw - this.yaw) : 0.0F;
        this.target = target;
        this.x = x;
        this.y = y;
        this.z = z;
        this.pitch = pitch;
        this.yaw = yaw;
    }

    void reset() {
        this.target = null;
        this.deltaX = 0.0D;
        this.deltaY = 0.0D;
        this.deltaZ = 0.0D;
        this.deltaPitch = 0.0F;
        this.deltaYaw = 0.0F;
    }

}
