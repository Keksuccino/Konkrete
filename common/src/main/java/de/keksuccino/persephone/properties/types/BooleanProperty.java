package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.properties.PropertyCodec;
import org.jetbrains.annotations.NotNull;

/**
 * A property that is true or false. Use {@link #getBoolean()} to read it.
 *
 * <p>Players can also enter a text instead, for example with a placeholder, see {@link ManualInputProperty}. It has to be {@code true} or {@code false}, but upper case and spaces around it don't
 * matter. With any other text, the property uses its normal value.</p>
 */
public class BooleanProperty extends ManualInputProperty<Boolean> {

    public BooleanProperty(@NotNull String key, boolean defaultValue) {
        super(key, defaultValue, PropertyCodec.BOOLEAN);
    }

    /**
     * The current value, also if it comes from a text a player entered. If the property got set to NULL, this is the default value, or false if there is none.
     */
    public boolean getBoolean() {
        Boolean value = this.getOrNullableDefault();
        return (value != null) && value;
    }

}
