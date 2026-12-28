package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.properties.PropertyCodec;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Also accepts decimals from placeholders, but cuts off everything after the decimal point.
 */
public class LongProperty extends NumberProperty<Long> {

    public LongProperty(@NotNull String key, long defaultValue) {
        this(key, defaultValue, NumericInputBehavior.free());
    }

    public LongProperty(@NotNull String key, long defaultValue, @NotNull NumericInputBehavior<Long> inputBehavior) {
        super(key, defaultValue, PropertyCodec.LONG, inputBehavior);
    }

    public long getLong() {
        Long value = this.getOrNullableDefault();
        return (value != null) ? value : 0L;
    }

    @Override
    @Nullable
    protected Long parseInput(@NotNull String text) {
        if (MathUtils.isLong(text)) return Long.valueOf(text);
        Double decimal = MathUtils.tryParseDouble(text);
        return (decimal != null) ? Long.valueOf(decimal.longValue()) : null;
    }

    @Override
    public boolean isWholeNumber() {
        return true;
    }

    @Override
    @NotNull
    public Long fromDouble(double number) {
        return Math.round(number);
    }

}
