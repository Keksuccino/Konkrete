package de.keksuccino.persephone.config.gui;

import de.keksuccino.persephone.config.ConfigValue;
import net.minecraft.client.gui.components.EditBox;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Connects an input field with its option. Everything valid that the player types gets saved right away.
 *
 * <p>The text of the field can be less exact than the value, for example if the formatter rounds numbers. So the text only gets saved when the player changed it, and never when it comes from the
 * option.</p>
 */
final class OptionInput<T> {

    private final EditBox field;
    private final ConfigValue<T> option;
    private final Function<T, String> formatter;
    private final Function<String, Optional<T>> parser;
    private final Consumer<? super T> valueChanged;
    private final Runnable controlsChanged;
    /** If the text that gets set right now comes from the option. */
    private boolean refreshing;

    /**
     * @param valueChanged Gets called with the new value after the player changed it by typing.
     * @param controlsChanged Gets called after every change of the text.
     */
    OptionInput(@NotNull EditBox field, @NotNull ConfigValue<T> option, @NotNull Function<T, String> formatter, @NotNull Function<String, Optional<T>> parser, @NotNull Consumer<? super T> valueChanged, @NotNull Runnable controlsChanged) {
        this.field = field;
        this.option = option;
        this.formatter = formatter;
        this.parser = parser;
        this.valueChanged = valueChanged;
        this.controlsChanged = controlsChanged;
        this.refreshFromOption();
        field.setResponder(this::onTextChanged);
    }

    /**
     * Shows the current value of the option.
     */
    void refreshFromOption() {
        String text = this.formatValue();
        this.refreshing = true;
        try {
            // Vanilla cuts off everything that is too long, and the next edit would then store the shortened text
            this.field.setMaxLength(Math.max(ConfigScreen.INPUT_MAX_LENGTH, text.length()));
            this.field.setValue(text);
        } finally {
            this.refreshing = false;
        }
    }

    /**
     * If the option has its default value and the field shows it.
     */
    boolean isDefault() {
        String text = this.field.getValue();
        return ConfigScreen.isInputDefault(this.option, text, this.parser) || (ConfigScreen.isOptionDefault(this.option) && text.equals(this.formatValue()));
    }

    private void onTextChanged(@NotNull String text) {
        Optional<T> value = Objects.requireNonNull(this.parser.apply(text));
        this.field.setTextColor(value.isPresent() ? EditBox.DEFAULT_TEXT_COLOR : ConfigScreen.INVALID_INPUT_COLOR);
        if (!this.refreshing) value.ifPresent(this::save);
        this.controlsChanged.run();
    }

    private void save(@NotNull T value) {
        T previousValue = this.option.getValue();
        if (Objects.equals(previousValue, value)) return;
        this.option.setValue(value);
        T newValue = this.option.getValue();
        // The config takes back changes that it can't write into the file, and options can have limits. The field must never claim a value that the option doesn't have.
        if (!Objects.equals(newValue, value)) this.refreshFromOption();
        if (!Objects.equals(newValue, previousValue)) this.valueChanged.accept(newValue);
    }

    @NotNull
    private String formatValue() {
        return Objects.requireNonNull(this.formatter.apply(this.option.getValue()));
    }

}
