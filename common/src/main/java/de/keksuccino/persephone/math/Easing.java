package de.keksuccino.persephone.math;

import org.jetbrains.annotations.NotNull;
import java.util.function.DoubleUnaryOperator;

/**
 * Curves that make animations look more natural than moving with a constant speed.<br>
 * {@code IN} curves start slowly, {@code OUT} curves end slowly, and {@code IN_OUT} curves do both.
 * The names are the same as on <a href="https://easings.net">easings.net</a>, which shows how the curves look.<br>
 * Use the result as progress for {@link MathUtils#lerp(float, float, float)}.
 */
public enum Easing {

    LINEAR(Mode.IN, t -> t),
    IN_SINE(Mode.IN, Easing::sine),
    OUT_SINE(Mode.OUT, Easing::sine),
    IN_OUT_SINE(Mode.IN_OUT, Easing::sine),
    IN_QUAD(Mode.IN, Easing::quad),
    OUT_QUAD(Mode.OUT, Easing::quad),
    IN_OUT_QUAD(Mode.IN_OUT, Easing::quad),
    IN_CUBIC(Mode.IN, Easing::cubic),
    OUT_CUBIC(Mode.OUT, Easing::cubic),
    IN_OUT_CUBIC(Mode.IN_OUT, Easing::cubic),
    IN_EXPO(Mode.IN, Easing::expo),
    OUT_EXPO(Mode.OUT, Easing::expo),
    IN_OUT_EXPO(Mode.IN_OUT, Easing::expo),
    /** Moves back a bit before it starts. */
    IN_BACK(Mode.IN, Easing::back),
    /** Moves past the end a bit and then back to it. */
    OUT_BACK(Mode.OUT, Easing::back),
    IN_OUT_BACK(Mode.IN_OUT, Easing::back),
    /** Swings back and forth like a spring before it starts. */
    IN_ELASTIC(Mode.IN, Easing::elastic),
    /** Swings back and forth around the end like a spring. */
    OUT_ELASTIC(Mode.OUT, Easing::elastic),
    IN_OUT_ELASTIC(Mode.IN_OUT, Easing::elastic),
    IN_BOUNCE(Mode.IN, Easing::bounce),
    /** Bounces at the end like a ball that falls on the ground. */
    OUT_BOUNCE(Mode.OUT, Easing::bounce),
    IN_OUT_BOUNCE(Mode.IN_OUT, Easing::bounce);

    private static final double HALF_PI = Math.PI / 2.0D;
    /** The expo curve doubles its value 10 times. */
    private static final double EXPO_GROWTH = 10.0D * Math.log(2.0D);
    private static final double EXPO_RANGE = 1023.0D;
    /** Makes the back curve move back by 10% of the distance (5% for {@code IN_OUT}, because each half only moves half of the distance). */
    private static final double BACK_OVERSHOOT = 1.70158D;
    private static final double ELASTIC_SWING_SPEED = Math.TAU / 3.0D;

    private final Mode mode;
    private final DoubleUnaryOperator inCurve;

    /**
     * @param inCurve The {@code IN} version of the curve. The other versions are the same curve, just mirrored or put together from both.
     */
    Easing(@NotNull Mode mode, @NotNull DoubleUnaryOperator inCurve) {
        this.mode = mode;
        this.inCurve = inCurve;
    }

    /**
     * Turns the progress of the time into the progress of the movement, for example with {@code Easing.OUT_CUBIC.ease(progress)}.
     *
     * @param progress How much of the time is over, from 0 to 1. Gets limited to that range, only {@code NaN} stays {@code NaN}.
     * @return How much of the movement is done. Always exactly 0 at the start and 1 at the end. {@code BACK} and {@code ELASTIC} curves go outside of that range in between.
     */
    public float ease(float progress) {
        return (float) this.ease((double) progress);
    }

    /**
     * Turns the progress of the time into the progress of the movement, for example with {@code Easing.OUT_CUBIC.ease(progress)}.
     *
     * @param progress How much of the time is over, from 0 to 1. Gets limited to that range, only {@code NaN} stays {@code NaN}.
     * @return How much of the movement is done. Always exactly 0 at the start and 1 at the end. {@code BACK} and {@code ELASTIC} curves go outside of that range in between.
     */
    public double ease(double progress) {
        if (progress <= 0.0D) return 0.0D;
        if (progress >= 1.0D) return 1.0D;
        return switch (this.mode) {
            case IN -> this.inCurve.applyAsDouble(progress);
            case OUT -> 1.0D - this.inCurve.applyAsDouble(1.0D - progress);
            case IN_OUT -> (progress < 0.5D) ? (this.inCurve.applyAsDouble(progress * 2.0D) / 2.0D) : (1.0D - (this.inCurve.applyAsDouble(2.0D - (progress * 2.0D)) / 2.0D));
        };
    }

    private static double sine(double t) {
        return 1.0D - Math.cos(t * HALF_PI);
    }

    private static double quad(double t) {
        return t * t;
    }

    private static double cubic(double t) {
        return t * t * t;
    }

    private static double expo(double t) {
        return (Math.exp(t * EXPO_GROWTH) - 1.0D) / EXPO_RANGE;
    }

    private static double back(double t) {
        return t * t * (((BACK_OVERSHOOT + 1.0D) * t) - BACK_OVERSHOOT);
    }

    private static double elastic(double t) {
        return -Math.exp((t - 1.0D) * EXPO_GROWTH) * Math.sin(((t * 10.0D) - 10.75D) * ELASTIC_SWING_SPEED);
    }

    /**
     * Four parabolas, one for each bounce. The factor and the offsets make each one touch the ground exactly where the next one starts.
     */
    private static double bounce(double t) {
        double fall = 1.0D - t;
        double factor = 7.5625D;
        if (fall < (1.0D / 2.75D)) return 1.0D - (factor * fall * fall);
        if (fall < (2.0D / 2.75D)) {
            fall -= 1.5D / 2.75D;
            return 0.25D - (factor * fall * fall);
        }
        if (fall < (2.5D / 2.75D)) {
            fall -= 2.25D / 2.75D;
            return 0.0625D - (factor * fall * fall);
        }
        fall -= 2.625D / 2.75D;
        return 0.015625D - (factor * fall * fall);
    }

    private enum Mode {

        IN,
        OUT,
        IN_OUT

    }

}
