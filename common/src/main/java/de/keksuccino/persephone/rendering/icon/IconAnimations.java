package de.keksuccino.persephone.rendering.icon;

import de.keksuccino.persephone.math.Easing;
import de.keksuccino.persephone.math.MathUtils;
import org.jetbrains.annotations.NotNull;

/**
 * Animations that are ready to use. The constants are made for icons with a size of about 16 GUI units. The methods create the same ones with other values. Distances are in GUI units and rotations in degrees.
 */
public final class IconAnimations {

    /** Quickly moves to the left and right. */
    public static final IconAnimation WIGGLE = wiggle(400.0F, -1.6F, 1.4F, 1.0F);
    /** Spins around two times, and gets slower at the end. */
    public static final IconAnimation SPIN = spin(500.0F, 720.0F, 0.25F, 0.32F);
    /** Spins around once, and gets slower at the end. */
    public static final IconAnimation SPIN_ONCE = spin(350.0F, 360.0F, 0.25F, 0.32F);
    /** Swings like a pendulum. */
    public static final IconAnimation SWAY = sway(380.0F, 1.1F, 0.3F, 0.12F);
    /** Jumps from the left to the right. */
    public static final IconAnimation HOP = hop(400.0F, 0.25F, 0.6F, 0.12F, 2.5F);
    /** Gets bigger and goes back to its normal size. */
    public static final IconAnimation PULSE = pulse(350.0F, 1.2F);
    /** Grows from nothing to its normal size, for icons that just appeared. Start it before the icon gets drawn for the first time, because the icon has its full size until then. */
    public static final IconAnimation POP_IN = popIn(300.0F);
    /** Turns quickly to the left and right, like a ringing bell. */
    public static final IconAnimation SHAKE = shake(450.0F, 14.0F, 3);
    /** One full turn at a constant speed. Repeat it without a pause for loading icons. */
    public static final IconAnimation ROTATE = new IconAnimation(1000.0F, progress -> IconTransform.rotate(progress * 360.0F));

    private IconAnimations() {
    }

    /**
     * @param leftPeak how far it moves at first, negative for the left
     * @param rightPeak how far it moves back after that
     * @param tailAmplitude how much it still swings at the end
     */
    @NotNull
    public static IconAnimation wiggle(float durationMillis, float leftPeak, float rightPeak, float tailAmplitude) {
        return new IconAnimation(durationMillis, progress -> IconTransform.move(getWiggleOffset(progress, leftPeak, rightPeak, tailAmplitude), 0.0F));
    }

    private static float getWiggleOffset(float progress, float leftPeak, float rightPeak, float tailAmplitude) {
        if (progress < 0.18F) return leftPeak * MathUtils.smoothstep(progress / 0.18F);
        if (progress < 0.32F) return leftPeak * (1.0F - MathUtils.smoothstep((progress - 0.18F) / 0.14F));
        if (progress < 0.5F) return rightPeak * MathUtils.smoothstep((progress - 0.32F) / 0.18F);
        if (progress < 0.64F) return rightPeak * (1.0F - MathUtils.smoothstep((progress - 0.5F) / 0.14F));
        float tail = (progress - 0.64F) / 0.36F;
        float remaining = 1.0F - tail;
        return (float)Math.sin(tail * Math.TAU) * tailAmplitude * remaining * remaining;
    }

    /**
     * @param rotation how far it turns, should be a multiple of 360
     * @param rampDuration the part of the time it needs to get fast, from 0.05 to 0.6
     * @param rampDistance the part of the rotation it does in that time, from 0.05 to 0.6
     */
    @NotNull
    public static IconAnimation spin(float durationMillis, float rotation, float rampDuration, float rampDistance) {
        float ramp = Math.clamp(rampDuration, 0.05F, 0.6F);
        float distance = Math.clamp(rampDistance, 0.05F, 0.6F);
        return new IconAnimation(durationMillis, progress -> {
            float turned = (progress <= ramp) ? (distance * Easing.IN_QUAD.ease(progress / ramp)) : (distance + ((1.0F - distance) * Easing.OUT_CUBIC.ease((progress - ramp) / (1.0F - ramp))));
            return IconTransform.rotate(rotation * turned);
        });
    }

    /**
     * @param verticalDelay the part of the time after which it also starts to move up and down, from 0 to 1
     */
    @NotNull
    public static IconAnimation sway(float durationMillis, float horizontalDistance, float verticalDistance, float verticalDelay) {
        return new IconAnimation(durationMillis, progress -> {
            float remaining = 1.0F - (0.2F * progress);
            float verticalProgress = (progress <= verticalDelay) ? 0.0F : ((progress - verticalDelay) / (1.0F - verticalDelay));
            float x = (float)Math.sin(Easing.IN_OUT_SINE.ease(progress) * Math.TAU) * horizontalDistance * remaining;
            float y = (float)Math.sin(Easing.IN_OUT_SINE.ease(verticalProgress) * Math.TAU) * verticalDistance * remaining * 0.8F;
            return IconTransform.move(x, y);
        });
    }

    /**
     * @param height how high it jumps
     * @param secondaryHeight how much it swings up and down while it jumps
     * @param rotation how much it leans into the direction it moves
     */
    @NotNull
    public static IconAnimation hop(float durationMillis, float horizontalDistance, float height, float secondaryHeight, float rotation) {
        return new IconAnimation(durationMillis, progress -> {
            float arc = (float)Math.sin(progress * Math.PI);
            // From -1 on the left to 1 on the right, and back to the center at the end
            float side = ((Easing.IN_OUT_SINE.ease(progress) * 2.0F) - 1.0F) * (1.0F - MathUtils.smoothstep((progress - 0.75F) / 0.25F));
            float y = (-arc * height) + ((float)Math.sin(progress * Math.TAU) * arc * secondaryHeight * 0.5F);
            return new IconTransform(side * horizontalDistance, y, side * rotation * arc, 1.0F, 1.0F, 1.0F);
        });
    }

    /**
     * @param scale the size at the middle of the animation, compared to the normal one
     */
    @NotNull
    public static IconAnimation pulse(float durationMillis, float scale) {
        return new IconAnimation(durationMillis, progress -> IconTransform.scale(1.0F + ((scale - 1.0F) * (float)Math.sin(progress * Math.PI))));
    }

    @NotNull
    public static IconAnimation popIn(float durationMillis) {
        return new IconAnimation(durationMillis, progress -> {
            float scale = Easing.OUT_BACK.ease(progress);
            return new IconTransform(0.0F, 0.0F, 0.0F, scale, scale, Easing.OUT_QUAD.ease(progress));
        });
    }

    /**
     * @param rotation how far it turns to each side at the start
     * @param swings how often it turns to both sides
     */
    @NotNull
    public static IconAnimation shake(float durationMillis, float rotation, int swings) {
        return new IconAnimation(durationMillis, progress -> IconTransform.rotate((float)Math.sin(progress * Math.TAU * swings) * rotation * (1.0F - progress)));
    }

}
