package de.keksuccino.persephone.properties.types;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Objects;

/**
 * How user interfaces should let players choose a number. Never changes, so it can get shared by many properties.
 *
 * <pre>{@code
 * NumericInputBehavior<Integer> amount = NumericInputBehavior.range(25, 300).withStep(25);
 * }</pre>
 */
public final class NumericInputBehavior<N extends Number & Comparable<N>> {

    private static final NumericInputBehavior<?> FREE = new NumericInputBehavior<Integer>(Mode.FREE, null, null, List.of(), null);

    private final Mode mode;
    @Nullable
    private final N min;
    @Nullable
    private final N max;
    private final List<N> cycleValues;
    @Nullable
    private final N step;

    private NumericInputBehavior(@NotNull Mode mode, @Nullable N min, @Nullable N max, @NotNull List<N> cycleValues, @Nullable N step) {
        this.mode = mode;
        this.min = min;
        this.max = max;
        this.cycleValues = cycleValues;
        this.step = step;
    }

    /**
     * For an input field that accepts every number.
     */
    @SuppressWarnings("unchecked")
    @NotNull
    public static <N extends Number & Comparable<N>> NumericInputBehavior<N> free() {
        // Safe, because it contains no number
        return (NumericInputBehavior<N>) FREE;
    }

    /**
     * For a slider.
     */
    @NotNull
    public static <N extends Number & Comparable<N>> NumericInputBehavior<N> range(@NotNull N min, @NotNull N max) {
        if (min.compareTo(max) > 0) throw new IllegalArgumentException("The minimum is greater than the maximum: " + min + " > " + max);
        return new NumericInputBehavior<>(Mode.RANGE, min, max, List.of(), null);
    }

    /**
     * For a button that goes through some fixed numbers.
     */
    @NotNull
    public static <N extends Number & Comparable<N>> NumericInputBehavior<N> cycle(@NotNull List<N> values) {
        if (values.isEmpty()) throw new IllegalArgumentException("There has to be at least one number!");
        return new NumericInputBehavior<>(Mode.CYCLE, null, null, List.copyOf(values), null);
    }

    /**
     * @param step How much arrows next to the number should change it. Without this, they should change it by 1, which is too much for small numbers like factors.
     */
    @NotNull
    public NumericInputBehavior<N> withStep(@NotNull N step) {
        return new NumericInputBehavior<>(this.mode, this.min, this.max, this.cycleValues, Objects.requireNonNull(step));
    }

    @NotNull
    public Mode getMode() {
        return this.mode;
    }

    /**
     * @return NULL if the mode isn't {@link Mode#RANGE}
     */
    @Nullable
    public N getMin() {
        return this.min;
    }

    /**
     * @return NULL if the mode isn't {@link Mode#RANGE}
     */
    @Nullable
    public N getMax() {
        return this.max;
    }

    /**
     * Empty if the mode isn't {@link Mode#CYCLE}.
     */
    @NotNull
    public List<N> getCycleValues() {
        return this.cycleValues;
    }

    @Nullable
    public N getStep() {
        return this.step;
    }

    /**
     * Moves the number into the range, or returns it unchanged if the mode isn't {@link Mode#RANGE}. {@code NaN} becomes the minimum.
     */
    @NotNull
    public N clamp(@NotNull N number) {
        if ((this.min == null) || (this.max == null)) return number;
        if ((number.compareTo(this.min) < 0) || Double.isNaN(number.doubleValue())) return this.min;
        return (number.compareTo(this.max) > 0) ? this.max : number;
    }

    public enum Mode {

        FREE,
        RANGE,
        CYCLE

    }

}
