package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.properties.PropertyCodec;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Ignores placeholders that return {@code NaN} or an infinite number.
 */
public class FloatProperty extends NumberProperty<Float> {

    public FloatProperty(@NotNull String key, float defaultValue) {
        this(key, defaultValue, NumericInputBehavior.free());
    }

    public FloatProperty(@NotNull String key, float defaultValue, @NotNull NumericInputBehavior<Float> inputBehavior) {
        super(key, defaultValue, PropertyCodec.FLOAT, inputBehavior);
    }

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
