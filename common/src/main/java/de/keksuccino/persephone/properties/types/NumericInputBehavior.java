package de.keksuccino.persephone.properties.types;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Objects;

/**
 * How user interfaces should let players choose a number: with an input field, a slider or a button.
 *
 * <p><b>This is only for user interfaces and never limits the number itself.</b> Code, files and text that players enter can still use every number. To limit it as well:</p>
 *
 * <pre>{@code
 * NumericInputBehavior<Integer> behavior = NumericInputBehavior.range(10, 500);
 * IntegerProperty width = new IntegerProperty("width", 100, behavior);
 * // For all numbers that get set or loaded
 * width.setSetProcessor(behavior::clamp);
 * // For text that players enter instead of a number, for example with placeholders, because that never goes through the processor
 * int currentWidth = behavior.clamp(width.getInteger());
 * }</pre>
 *
 * <p>Objects of this class never change, so many properties can share one.</p>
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
     * For a slider from the minimum to the maximum. This doesn't limit the number itself, see {@link NumericInputBehavior}.
     *
     * @throws IllegalArgumentException If the minimum is greater than the maximum.
     */
    @NotNull
    public static <N extends Number & Comparable<N>> NumericInputBehavior<N> range(@NotNull N min, @NotNull N max) {
        if (min.compareTo(max) > 0) throw new IllegalArgumentException("The minimum is greater than the maximum: " + min + " > " + max);
        return new NumericInputBehavior<>(Mode.RANGE, min, max, List.of(), null);
    }

    /**
     * For a button that goes through some fixed numbers. The property can still have other numbers, see {@link NumericInputBehavior}.
     *
     * @throws IllegalArgumentException If the list is empty.
     */
    @NotNull
    public static <N extends Number & Comparable<N>> NumericInputBehavior<N> cycle(@NotNull List<N> values) {
        if (values.isEmpty()) throw new IllegalArgumentException("There has to be at least one number!");
        return new NumericInputBehavior<>(Mode.CYCLE, null, null, List.copyOf(values), null);
    }

    /**
     * Returns a copy with another step for the arrows next to the number, like {@code NumericInputBehavior.range(25, 300).withStep(25)}. This object stays the same. The step doesn't limit the number.
     *
     * @param step How much the arrows should change the number. Without this, they should change it by 1, which is too much for small numbers like factors.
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

    /**
     * @return How much arrows next to the number should change it, or NULL if nobody set that. Use 1 then.
     */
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
