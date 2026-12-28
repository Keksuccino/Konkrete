package de.keksuccino.persephone.config.options;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.math.BigDecimal;

/**
 * Limits numbers to a range, for the types Integer, Long, Float and Double. Numbers outside of it become the minimum or maximum.
 *
 * <p>The range can have steps, which are the positions of a slider in a config screen. They don't limit the value itself, so the config file and other code can still use numbers between them.</p>
 */
public final class NumberRange<T extends Number> implements OptionLimits<T> {

    private final T min;
    private final T max;
    @Nullable
    private final T step;
    private final boolean wholeNumbers;
    private final int stepCount;

    public NumberRange(@NotNull T min, @NotNull T max) {
        this(min, max, null);
    }

    /**
     * @param step The range must divide evenly by it.
     */
    public NumberRange(@NotNull T min, @NotNull T max, @Nullable T step) {
        this.wholeNumbers = min instanceof Integer || min instanceof Long;
        if (!this.wholeNumbers && !(min instanceof Float) && !(min instanceof Double)) throw new IllegalArgumentException("Unsupported number type: " + min.getClass().getName());
        if (min.getClass() != max.getClass() || (step != null && step.getClass() != min.getClass())) throw new IllegalArgumentException("All numbers of a range must have the same type.");
        if (!Double.isFinite(min.doubleValue()) || !Double.isFinite(max.doubleValue())) throw new IllegalArgumentException("The minimum and maximum must be finite.");
        this.min = min;
        this.max = max;
        this.step = step;
        if (this.compare(min, max) >= 0) throw new IllegalArgumentException("The maximum must be greater than the minimum: " + min + " to " + max);
        this.stepCount = step != null ? this.countSteps(step) : 0;
    }

    @Nullable
    @Override
    public T limit(@NotNull T value) {
        if (Double.isNaN(value.doubleValue())) return null;
        if (this.compare(value, this.min) < 0) return this.min;
        return this.compare(value, this.max) > 0 ? this.max : value;
    }

    @NotNull
    public T getMin() {
        return this.min;
    }

    @NotNull
    public T getMax() {
        return this.max;
    }

    public boolean hasSteps() {
        return this.step != null;
    }

    /**
     * @return How many steps it takes to get from the minimum to the maximum, or 0 if the range has no steps.
     */
    public int getStepCount() {
        return this.stepCount;
    }

    /**
     * @param index From 0 for the minimum to {@link #getStepCount()} for the maximum.
     */
    @NotNull
    public T getStepValue(int index) {
        if (this.step == null) throw new IllegalStateException("This range has no steps.");
        if (index <= 0) return this.min;
        if (index >= this.stepCount) return this.max;
        if (this.wholeNumbers) return this.toOriginalType(this.min.longValue() + index * this.step.longValue());
        // Calculating with doubles would give results like 0.30000000000000004, which then would not be equal to a default value of 0.3
        return this.toOriginalType(new BigDecimal(this.min.toString()).add(new BigDecimal(this.step.toString()).multiply(BigDecimal.valueOf(index))));
    }

    /**
     * @param value Can be outside of the range or between two steps, but must not be {@code NaN}.
     * @return The index of the closest step.
     */
    public int getClosestStep(@NotNull T value) {
        T limitedValue = this.limit(value);
        if (this.step == null || limitedValue == null) throw new IllegalArgumentException("There is no closest step for " + value);
        if (this.wholeNumbers) return (int) Math.round((limitedValue.longValue() - this.min.longValue()) / (double) this.step.longValue());
        return (int) Math.round((limitedValue.doubleValue() - this.min.doubleValue()) / (this.max.doubleValue() - this.min.doubleValue()) * this.stepCount);
    }

    private int countSteps(@NotNull T step) {
        if (!(step.doubleValue() > 0.0D)) throw new IllegalArgumentException("The step must be greater than 0: " + step);
        double steps;
        boolean dividesEvenly;
        if (this.wholeNumbers) {
            // Gets negative if it doesn't fit into a long
            long span = this.max.longValue() - this.min.longValue();
            steps = span >= 0L ? (double) (span / step.longValue()) : Double.POSITIVE_INFINITY;
            dividesEvenly = span % step.longValue() == 0L;
        } else {
            double exactSteps = (this.max.doubleValue() - this.min.doubleValue()) / step.doubleValue();
            steps = Math.rint(exactSteps);
            // Most decimal steps can't be stored exactly, so there always is a small difference
            dividesEvenly = steps >= 1.0D && Math.abs(exactSteps - steps) <= 0.00001D * Math.max(1.0D, exactSteps);
        }
        if (steps > Integer.MAX_VALUE) throw new IllegalArgumentException("The step is too small for this range: " + step);
        if (!dividesEvenly) throw new IllegalArgumentException("The range from " + this.min + " to " + this.max + " must divide evenly by its step: " + step);
        return (int) steps;
    }

    private int compare(@NotNull T first, @NotNull T second) {
        return this.wholeNumbers ? Long.compare(first.longValue(), second.longValue()) : Double.compare(first.doubleValue(), second.doubleValue());
    }

    @SuppressWarnings("unchecked")
    @NotNull
    private T toOriginalType(@NotNull Number number) {
        // No conditional expression, because it would convert all numbers to the same type
        if (this.min instanceof Integer) return (T) Integer.valueOf(number.intValue());
        if (this.min instanceof Long) return (T) Long.valueOf(number.longValue());
        if (this.min instanceof Float) return (T) Float.valueOf(number.floatValue());
        return (T) Double.valueOf(number.doubleValue());
    }

}
