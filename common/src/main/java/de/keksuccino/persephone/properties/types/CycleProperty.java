package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.properties.Property;
import de.keksuccino.persephone.properties.PropertyCodec;
import org.jetbrains.annotations.NotNull;
import java.util.List;
import java.util.function.Function;

/**
 * A choice between fixed values. Names of values that don't exist (anymore) load as the default value.
 *
 * <pre>{@code
 * CycleProperty<Alignment> alignment = CycleProperty.ofEnum("alignment", Alignment.LEFT);
 * CycleProperty<SoundSource> channel = CycleProperty.ofNames("channel", SoundSource.MASTER, List.of(SoundSource.values()), SoundSource::getName);
 *
 * alignment.set(alignment.getNext());
 * }</pre>
 *
 * <p>{@link #set(Object)} doesn't check if the value is one of the possible ones. A wrong one even gets saved, but loads as the default value.</p>
 */
public class CycleProperty<T> extends Property<T> {

    private final List<T> values;

    public CycleProperty(@NotNull String key, @NotNull T defaultValue, @NotNull List<T> values, @NotNull PropertyCodec<T> codec) {
        super(key, defaultValue, codec);
        if (!values.contains(defaultValue)) throw new IllegalArgumentException("The default value is not one of the possible values: " + defaultValue);
        this.values = List.copyOf(values);
    }

    /**
     * All values of the enum in their normal order. Saves them as their lowercase name, see {@link PropertyCodec#ofEnum(Class)}.
     */
    @NotNull
    public static <E extends Enum<E>> CycleProperty<E> ofEnum(@NotNull String key, @NotNull E defaultValue) {
        Class<E> type = defaultValue.getDeclaringClass();
        return new CycleProperty<>(key, defaultValue, List.of(type.getEnumConstants()), PropertyCodec.ofEnum(type));
    }

    /**
     * @param nameGetter returns the name to save for a value, see {@link PropertyCodec#ofNames}
     */
    @NotNull
    public static <T> CycleProperty<T> ofNames(@NotNull String key, @NotNull T defaultValue, @NotNull List<T> values, @NotNull Function<T, String> nameGetter) {
        return new CycleProperty<>(key, defaultValue, values, PropertyCodec.ofNames(values, nameGetter));
    }

    @NotNull
    public final List<T> getValues() {
        return this.values;
    }

    /**
     * The value after the current one. The first value comes after the last one.
     */
    @NotNull
    public T getNext() {
        // Values that don't exist have the index -1, so the first one comes after them
        return this.values.get((this.getIndex() + 1) % this.values.size());
    }

    /**
     * The value before the current one. The last value comes before the first one.
     */
    @NotNull
    public T getPrevious() {
        int index = this.getIndex();
        return (index > 0) ? this.values.get(index - 1) : this.values.getLast();
    }

    private int getIndex() {
        return this.values.indexOf(this.getOrDefault());
    }

}
