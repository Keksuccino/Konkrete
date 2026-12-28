package de.keksuccino.persephone.properties;

import org.jetbrains.annotations.Nullable;

/**
 * @see Property#addListener(PropertyListener)
 */
@FunctionalInterface
public interface PropertyListener<T> {

    /**
     * Gets called after the property got a new value, so the property already returns it. Also gets called if both values are the same.
     *
     * @param oldValue what {@link Property#get()} returned before the change
     * @param newValue what {@link Property#get()} returns now
     */
    void onSet(@Nullable T oldValue, @Nullable T newValue);

}
