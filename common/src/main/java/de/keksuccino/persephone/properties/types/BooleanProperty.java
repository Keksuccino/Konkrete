package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.properties.PropertyCodec;
import org.jetbrains.annotations.NotNull;

/**
 * Manual inputs can be {@code true} and {@code false} in upper and lower case.
 */
public class BooleanProperty extends ManualInputProperty<Boolean> {

    public BooleanProperty(@NotNull String key, boolean defaultValue) {
        super(key, defaultValue, PropertyCodec.BOOLEAN);
    }

    public boolean getBoolean() {
        Boolean value = this.getOrNullableDefault();
        return (value != null) && value;
    }

}
