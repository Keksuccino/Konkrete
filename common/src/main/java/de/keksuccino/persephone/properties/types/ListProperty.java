package de.keksuccino.persephone.properties.types;

import de.keksuccino.persephone.properties.Property;
import de.keksuccino.persephone.properties.PropertyCodec;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * A list of values. The lists it returns are immutable, so set a new list to change something:
 *
 * <pre>{@code
 * ListProperty<String> names = ListProperty.ofStrings("names", List.of());
 * List<String> changed = new ArrayList<>(names.getOrDefault());
 * changed.add("Steve");
 * names.set(changed);
 * }</pre>
 *
 * See {@link PropertyCodec#ofList(PropertyCodec)} for how it gets saved.
 */
public class ListProperty<E> extends Property<List<E>> {

    /**
     * @param entryCodec saves and loads the single entries of the list
     */
    public ListProperty(@NotNull String key, @NotNull List<E> defaultValue, @NotNull PropertyCodec<E> entryCodec) {
        super(key, List.copyOf(defaultValue), PropertyCodec.ofList(entryCodec));
    }

    @NotNull
    public static ListProperty<String> ofStrings(@NotNull String key, @NotNull List<String> defaultValue) {
        return new ListProperty<>(key, defaultValue, PropertyCodec.STRING);
    }

    @Override
    @NotNull
    public Property<List<E>> setDefault(@Nullable List<E> value) {
        return super.setDefault((value != null) ? List.copyOf(value) : null);
    }

    @Override
    @Nullable
    protected List<E> processSet(@Nullable List<E> value) {
        List<E> processed = super.processSet(value);
        return (processed != null) ? List.copyOf(processed) : null;
    }

}
