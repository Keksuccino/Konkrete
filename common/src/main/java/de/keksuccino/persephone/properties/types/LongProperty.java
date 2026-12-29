package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.properties.PropertyCodec;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A property with a whole number that can be too big for an {@link IntegerProperty}. Use {@link #getLong()} to read it.
 *
 * <p>Players can also enter a text instead, for example with a placeholder that returns the number, see {@link ManualInputProperty}. If the text is a decimal number, everything after the decimal
 * point gets cut off, so {@code 1.9} becomes 1 and {@code -1.9} becomes -1.</p>
 */
public class LongProperty extends NumberProperty<Long> {

    public LongProperty(@NotNull String key, long defaultValue) {
        this(key, defaultValue, NumericInputBehavior.free());
    }

    /**
     * @param inputBehavior how user interfaces should let players choose the number. <b>This doesn't limit the number</b>, see {@link NumericInputBehavior}.
     */
    public LongProperty(@NotNull String key, long defaultValue, @NotNull NumericInputBehavior<Long> inputBehavior) {
        super(key, defaultValue, PropertyCodec.LONG, inputBehavior);
    }

    /**
     * The current number, also if it comes from a text a player entered. If the property got set to NULL, this is the default value, or 0 if there is none.
     */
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
