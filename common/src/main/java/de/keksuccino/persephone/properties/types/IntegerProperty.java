package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.properties.PropertyCodec;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Also accepts decimals from placeholders, but cuts off everything after the decimal point.
 */
public class IntegerProperty extends NumberProperty<Integer> {

    public IntegerProperty(@NotNull String key, int defaultValue) {
        this(key, defaultValue, NumericInputBehavior.free());
    }

    public IntegerProperty(@NotNull String key, int defaultValue, @NotNull NumericInputBehavior<Integer> inputBehavior) {
        super(key, defaultValue, PropertyCodec.INTEGER, inputBehavior);
    }

    public int getInteger() {
        Integer value = this.getOrNullableDefault();
        return (value != null) ? value : 0;
    }

    @Override
    @Nullable
    protected Integer parseInput(@NotNull String text) {
        if (MathUtils.isInteger(text)) return Integer.valueOf(text);
        Double decimal = MathUtils.tryParseDouble(text);
        return (decimal != null) ? Integer.valueOf(decimal.intValue()) : null;
    }

    @Override
    public boolean isWholeNumber() {
        return true;
    }

    @Override
    @NotNull
    public Integer fromDouble(double number) {
        return Math.clamp(Math.round(number), Integer.MIN_VALUE, Integer.MAX_VALUE);
    }

}
