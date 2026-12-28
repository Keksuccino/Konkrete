package de.keksuccino.persephone.properties;

import org.jetbrains.annotations.Nullable;

/**
 * Exactly what a property had stored, for undoing changes or copying the value to another property.
 *
 * @param value the stored value, without the changes of the {@link Property#setGetProcessor get processor}
 * @param manualInput the text a player entered instead of a value, see {@link de.keksuccino.persephone.properties.types.ManualInputProperty}
 * @see Property#createSnapshot()
 */
public record PropertySnapshot<T>(@Nullable T value, @Nullable String manualInput) {
}
