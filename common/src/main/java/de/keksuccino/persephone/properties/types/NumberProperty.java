package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.properties.PropertyCodec;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;

/**
 * The base of all properties with numbers.
 */
public abstract class NumberProperty<N extends Number & Comparable<N>> extends ManualInputProperty<N> {

    @NotNull
    private NumericInputBehavior<N> inputBehavior;

    protected NumberProperty(@NotNull String key, @NotNull N defaultValue, @NotNull PropertyCodec<N> codec, @NotNull NumericInputBehavior<N> inputBehavior) {
        super(key, defaultValue, codec);
        this.inputBehavior = Objects.requireNonNull(inputBehavior);
    }

    /**
     * How user interfaces should let players choose the number.
     */
    @NotNull
    public final NumericInputBehavior<N> getInputBehavior() {
        return this.inputBehavior;
    }

    /**
     * Changes what user interfaces offer, but doesn't limit the number itself. To limit all values that get set or loaded, also use {@code setSetProcessor(inputBehavior::clamp)}. See
     * {@link NumericInputBehavior} for text that players enter.
     */
    @NotNull
    public NumberProperty<N> setInputBehavior(@NotNull NumericInputBehavior<N> inputBehavior) {
        this.inputBehavior = Objects.requireNonNull(inputBehavior);
        return this;
    }

    /**
     * If the property can't have decimals.
     */
    public abstract boolean isWholeNumber();

    /**
     * Turns the number into the type of this property, for example for sliders. Rounds it if the property can't have decimals.
     */
    @NotNull
    public abstract N fromDouble(double number);

}
