package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.properties.PropertyCodec;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Ignores placeholders that return {@code NaN} or an infinite number.
 */
public class DoubleProperty extends NumberProperty<Double> {

    public DoubleProperty(@NotNull String key, double defaultValue) {
        this(key, defaultValue, NumericInputBehavior.free());
    }

    public DoubleProperty(@NotNull String key, double defaultValue, @NotNull NumericInputBehavior<Double> inputBehavior) {
        super(key, defaultValue, PropertyCodec.DOUBLE, inputBehavior);
    }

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
