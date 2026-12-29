package de.keksuccino.persephone.config.gui;

import de.keksuccino.persephone.config.ConfigValue;
import de.keksuccino.persephone.config.JsonConfig;
import de.keksuccino.persephone.config.options.ModOptions;
import de.keksuccino.persephone.config.options.Option;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OptionInputTest {

    @TempDir
    Path directory;

    private final EditBox field = new EditBox(null, 100, 20, Component.empty());
    private final List<Float> calls = new ArrayList<>();

    @Test
    void validTextGetsSavedAndTold() {
        ConfigValue<Float> option = this.option(0.5F);
        OptionInput<Float> input = this.input(option, String::valueOf);
        assertEquals("0.5", this.field.getValue());

        for (String text : List.of("0.75", "0.750", "0.7x", "0.5")) this.field.setValue(text);

        assertEquals(List.of(0.75F, 0.5F), this.calls);
        assertTrue(input.isDefault());
    }

    @Test
    void resettingKeepsTheExactDefaultIfTheTextIsRounded() {
        ConfigValue<Float> option = this.option(1.0F / 3.0F);
        OptionInput<Float> input = this.input(option, value -> String.format(Locale.ROOT, "%.2f", value));
        assertTrue(input.isDefault());
        this.field.setValue("0.7");
        assertFalse(input.isDefault());

        ConfigScreen.resetOption(option, input::refreshFromOption, this.calls::add);

        assertEquals("0.33", this.field.getValue());
        assertEquals(1.0F / 3.0F, option.getValue());
        assertEquals(List.of(0.7F, 1.0F / 3.0F), this.calls);
        assertTrue(input.isDefault());
    }

    @Test
    void veryLongTextsNeverGetCutOff() {
        String text = "a".repeat(ConfigScreen.INPUT_MAX_LENGTH + 1);
        ConfigValue<String> option = new JsonConfig(this.directory.resolve("config.json")).option("value", text);
        option.setValue("short");
        OptionInput<String> input = new OptionInput<>(this.field, option, value -> value, Optional::of, value -> { }, () -> { });

        ConfigScreen.resetOption(option, input::refreshFromOption, value -> { });

        assertEquals(text, this.field.getValue());
        assertTrue(input.isDefault());
    }

    @Test
    void invalidTextIsNotTheDefault() {
        ConfigValue<Float> option = this.option(0.5F);
        OptionInput<Float> input = this.input(option, String::valueOf);
        this.field.setValue("abc");
        assertFalse(input.isDefault());

        ConfigScreen.resetOption(option, input::refreshFromOption, this.calls::add);

        assertEquals("0.5", this.field.getValue());
        assertEquals(List.of(), this.calls);
    }

    @Test
    void limitedValuesReplaceTheText() {
        Option<Float> option = new ModOptions(this.directory.resolve("config.json")) { }.define("value", 5.0F).range(0.0F, 10.0F).create();
        this.input(option, String::valueOf);

        this.field.setValue("25");

        assertEquals("10.0", this.field.getValue());
        assertEquals(List.of(10.0F), this.calls);
    }

    @Test
    void valuesThatCannotGetSavedChangeNothing() throws IOException {
        ConfigValue<Float> option = this.option(0.5F);
        // A directory with content can't get replaced with the file
        Files.createDirectories(option.getConfig().getFile().resolve("child"));
        this.input(option, String::valueOf);

        this.field.setValue("0.7");

        assertEquals("0.5", this.field.getValue());
        assertEquals(List.of(), this.calls);
    }

    private ConfigValue<Float> option(float defaultValue) {
        return new JsonConfig(this.directory.resolve("config.json")).option("value", defaultValue);
    }

    private OptionInput<Float> input(ConfigValue<Float> option, Function<Float, String> formatter) {
        return new OptionInput<>(this.field, option, formatter, ConfigScreen::parseFloatInput, this.calls::add, () -> { });
    }

}
