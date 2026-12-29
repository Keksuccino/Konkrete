package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.properties.PropertyCodec;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A property with a decimal number. Use {@link #getFloat()} to read it.
 *
 * <p>Players can also enter a text instead, for example with a placeholder that returns the number, see {@link ManualInputProperty}. If the text is {@code NaN} or an infinite number, the property
 * uses its normal value. That one can still be {@code NaN} or infinite if something sets or loads it.</p>
 */
public class FloatProperty extends NumberProperty<Float> {

    public FloatProperty(@NotNull String key, float defaultValue) {
        this(key, defaultValue, NumericInputBehavior.free());
    }

    /**
     * @param inputBehavior how user interfaces should let players choose the number. <b>This doesn't limit the number</b>, see {@link NumericInputBehavior}.
     */
    public FloatProperty(@NotNull String key, float defaultValue, @NotNull NumericInputBehavior<Float> inputBehavior) {
        super(key, defaultValue, PropertyCodec.FLOAT, inputBehavior);
    }

    /**
     * The current number, also if it comes from a text a player entered. If the property got set to NULL, this is the default value, or 0 if there is none.
     */
    public float getFloat() {
        Float value = this.getOrNullableDefault();
        return (value != null) ? value : 0.0F;
    }

    @Override
    @Nullable
    protected Float parseInput(@NotNull String text) {
        return MathUtils.tryParseFloat(text);
    }

    @Override
    public boolean isWholeNumber() {
        return false;
    }

    @Override
    @NotNull
    public Float fromDouble(double number) {
        return (float) number;
    }

}
