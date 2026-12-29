package de.keksuccino.persephone.cycle;

import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Goes through a list of values, for buttons and menu entries that change a setting with every click. Also creates the text that shows the current value.
 *
 * <pre>{@code
 * // The label is "mymod.options.mode": "Mode: %s", and the values are "mymod.options.mode.fast" and "mymod.options.mode.pretty"
 * ValueCycle<Mode> cycle = ValueCycle.ofEnum(Mode.class).localized("mymod.options.mode").select(options.getMode()).onChange(options::setMode);
 * // When the player clicks the button
 * cycle.next();
 * button.setMessage(cycle.getLabel());
 * }</pre>
 *
 * Not thread-safe, use it in the main thread.
 */
public final class ValueCycle<T> {

    private final List<T> values;
    private final List<Consumer<? super T>> listeners = new ArrayList<>(1);
    private Function<? super T, ? extends Component> valueText = ValueCycle::createDefaultText;
    @Nullable
    private Function<? super T, Style> valueStyle;
    @Nullable
    private String labelKey;
    private int index;

    private ValueCycle(@NotNull Collection<? extends T> values) {
        this.values = List.copyOf(values);
        if (this.values.isEmpty()) throw new IllegalArgumentException("A cycle needs at least one value");
    }

    // ---------------------------------------- Creation ----------------------------------------

    /**
     * Creates a cycle that goes through the given values in their order and starts with the first one. NULL is no valid value.
     *
     * @throws IllegalArgumentException If there are no values.
     */
    @NotNull
    public static <T> ValueCycle<T> of(@NotNull Collection<? extends T> values) {
        return new ValueCycle<>(values);
    }

    /**
     * Goes through all values of an enum in their normal order.
     */
    @NotNull
    public static <E extends Enum<E>> ValueCycle<E> ofEnum(@NotNull Class<E> type) {
        return new ValueCycle<>(List.of(type.getEnumConstants()));
    }

    /**
     * Creates a cycle that switches between TRUE and FALSE, and shows them as the localized "ON" and "OFF" of Minecraft.
     *
     * @param selected The value it starts with.
     */
    @NotNull
    public static ValueCycle<Boolean> ofBoolean(boolean selected) {
        return new ValueCycle<>(List.of(true, false)).select(selected);
    }

    // ---------------------------------------- Values ----------------------------------------

    @NotNull
    @Unmodifiable
    public List<T> getValues() {
        return this.values;
    }

    @NotNull
    public T getSelected() {
        return this.values.get(this.index);
    }

    /**
     * Selects the value after the current one, or the first one after the last one.
     *
     * @return The new value.
     */
    @NotNull
    public T next() {
        return this.move(1);
    }

    /**
     * Selects the value before the current one, or the last one before the first one.
     *
     * @return The new value.
     */
    @NotNull
    public T previous() {
        return this.move(this.values.size() - 1);
    }

    @NotNull
    private T move(int steps) {
        this.index = (this.index + steps) % this.values.size();
        this.notifyListeners();
        return this.getSelected();
    }

    /**
     * Selects a value without telling the listeners, for example the saved one. Does nothing if the cycle doesn't have the value, so values that don't exist anymore are no problem.
     */
    @NotNull
    public ValueCycle<T> select(@Nullable T value) {
        return this.select(value, false);
    }

    /**
     * Selects a value. Does nothing if the cycle doesn't have it, and also doesn't call the listeners then.
     *
     * @param notifyListeners If the {@linkplain #onChange(Consumer) listeners} should get the value.
     */
    @NotNull
    public ValueCycle<T> select(@Nullable T value, boolean notifyListeners) {
        int newIndex = (value != null) ? this.values.indexOf(value) : -1;
        if (newIndex < 0) return this;
        this.index = newIndex;
        if (notifyListeners) this.notifyListeners();
        return this;
    }

    /**
     * Adds a listener that gets the selected value every time someone uses {@link #next()}, {@link #previous()} or {@link #select(Object, boolean)} with {@code true}, for example to save it.
     * It also gets called if that selected the same value again.
     *
     * <p>{@link #select(Object)} doesn't call it, so the saved value can get selected without saving it again.</p>
     */
    @NotNull
    public ValueCycle<T> onChange(@NotNull Consumer<? super T> listener) {
        this.listeners.add(listener);
        return this;
    }

    private void notifyListeners() {
        T value = this.getSelected();
        for (Consumer<? super T> listener : this.listeners) listener.accept(value);
    }

    // ---------------------------------------- Text ----------------------------------------

    /**
     * Takes the label and the texts of all values from the language files. For {@code mymod.options.mode}, these translations have to exist:
     * <ul>
     *     <li>{@code mymod.options.mode} is the label, with a {@code %s} for the value, like {@code Mode: %s}.</li>
     *     <li>{@code mymod.options.mode.fast} is the text of the value {@code FAST}. The end of the key is the serialized name if the value is a {@link StringRepresentable}, the constant name in lower
     *     case for all other enums, and {@code toString()} for everything else.</li>
     * </ul>
     * Replaces everything that {@link #label(String)} and {@link #valueText(Function)} did before.
     */
    @NotNull
    public ValueCycle<T> localized(@NotNull String key) {
        return this.label(key).valueText(value -> Component.translatable(key + "." + getName(value)));
    }

    /**
     * Sets the label that {@link #getLabel()} puts around the value. Without one, it only returns the value.
     *
     * @param key The key of a translation that contains the value as {@code %s}, like {@code Mode: %s}.
     */
    @NotNull
    public ValueCycle<T> label(@NotNull String key) {
        this.labelKey = key;
        return this;
    }

    /**
     * Sets which text every value has. By default, booleans are the localized "ON" and "OFF" of Minecraft, components stay the way they are, and everything else is its {@code toString()}, which doesn't
     * get translated. Use {@link #localized(String)} if the values have normal translations.
     */
    @NotNull
    public ValueCycle<T> valueText(@NotNull Function<? super T, ? extends Component> valueText) {
        this.valueText = valueText;
        return this;
    }

    /**
     * Adds a style to the text of the values, for example a color. Only the value gets it, not the rest of the label.
     */
    @NotNull
    public ValueCycle<T> valueStyle(@NotNull Function<? super T, Style> valueStyle) {
        this.valueStyle = valueStyle;
        return this;
    }

    /**
     * @return A new component with the text of the current value.
     */
    @NotNull
    public MutableComponent getValueText() {
        T value = this.getSelected();
        MutableComponent text = this.valueText.apply(value).copy();
        return (this.valueStyle != null) ? text.withStyle(this.valueStyle.apply(value)) : text;
    }

    /**
     * @return A new component with the label and the current value, or only the value if there is no label.
     */
    @NotNull
    public MutableComponent getLabel() {
        return (this.labelKey != null) ? Component.translatable(this.labelKey, this.getValueText()) : this.getValueText();
    }

    @NotNull
    private static Component createDefaultText(@NotNull Object value) {
        return switch (value) {
            case Boolean enabled -> CommonComponents.optionStatus(enabled);
            case Component component -> component;
            default -> Component.literal(value.toString());
        };
    }

    @NotNull
    private static String getName(@NotNull Object value) {
        return switch (value) {
            case StringRepresentable representable -> representable.getSerializedName();
            case Enum<?> constant -> constant.name().toLowerCase(Locale.ROOT);
            default -> value.toString();
        };
    }

}
