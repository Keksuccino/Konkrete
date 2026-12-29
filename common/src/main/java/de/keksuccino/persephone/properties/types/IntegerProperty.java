package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.properties.PropertyCodec;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A property with a whole number. Use {@link #getInteger()} to read it.
 *
 * <p>Players can also enter a text instead, for example with a placeholder that returns the number, see {@link ManualInputProperty}. If the text is a decimal number, everything after the decimal
 * point gets cut off, so {@code 1.9} becomes 1 and {@code -1.9} becomes -1.</p>
 */
public class IntegerProperty extends NumberProperty<Integer> {

    public IntegerProperty(@NotNull String key, int defaultValue) {
        this(key, defaultValue, NumericInputBehavior.free());
    }

    /**
     * @param inputBehavior how user interfaces should let players choose the number. <b>This doesn't limit the number</b>, see {@link NumericInputBehavior}.
     */
    public IntegerProperty(@NotNull String key, int defaultValue, @NotNull NumericInputBehavior<Integer> inputBehavior) {
        super(key, defaultValue, PropertyCodec.INTEGER, inputBehavior);
    }

    /**
     * The current number, also if it comes from a text a player entered. If the property got set to NULL, this is the default value, or 0 if there is none.
     */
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
