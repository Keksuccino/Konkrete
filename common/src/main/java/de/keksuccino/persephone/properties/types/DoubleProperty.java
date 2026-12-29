package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.properties.PropertyCodec;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A property with a decimal number that needs more digits than a {@link FloatProperty} has. Use {@link #getDouble()} to read it.
 *
 * <p>Players can also enter a text instead, for example with a placeholder that returns the number, see {@link ManualInputProperty}. If the text is {@code NaN} or an infinite number, the property
 * uses its normal value. That one can still be {@code NaN} or infinite if something sets or loads it.</p>
 */
public class DoubleProperty extends NumberProperty<Double> {

    public DoubleProperty(@NotNull String key, double defaultValue) {
        this(key, defaultValue, NumericInputBehavior.free());
    }

    /**
     * @param inputBehavior how user interfaces should let players choose the number. <b>This doesn't limit the number</b>, see {@link NumericInputBehavior}.
     */
    public DoubleProperty(@NotNull String key, double defaultValue, @NotNull NumericInputBehavior<Double> inputBehavior) {
        super(key, defaultValue, PropertyCodec.DOUBLE, inputBehavior);
    }

    /**
     * The current number, also if it comes from a text a player entered. If the property got set to NULL, this is the default value, or 0 if there is none.
     */
    public double getDouble() {
        Double value = this.getOrNullableDefault();
        return (value != null) ? value : 0.0D;
    }

    @Override
    @Nullable
    protected Double parseInput(@NotNull String text) {
        return MathUtils.tryParseDouble(text);
    }

    @Override
    public boolean isWholeNumber() {
        return false;
    }

    @Override
    @NotNull
    public Double fromDouble(double number) {
        return number;
    }

}
