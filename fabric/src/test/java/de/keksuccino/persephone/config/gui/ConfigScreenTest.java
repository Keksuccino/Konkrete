package de.keksuccino.persephone.config.gui;

import de.keksuccino.persephone.config.ConfigValue;
import de.keksuccino.persephone.config.JsonConfig;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class ConfigScreenTest {

    private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("persephone", "test.config_screen"));

    @TempDir
    Path temporaryDirectory;

    @Test
    void detectsChangedKeyThatMatchesAnotherBinding() {
        KeyMapping changed = keyMapping("changed", InputConstants.KEY_X);
        KeyMapping other = keyMapping("other", InputConstants.KEY_Z);
        changed.setKey(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_Z));

        assertTrue(ConfigScreen.hasKeybindCollision(changed, new KeyMapping[]{changed, other}));
    }

    @Test
    void detectsDefaultKeyThatMatchesAnotherChangedBinding() {
        KeyMapping defaultMapping = keyMapping("default", InputConstants.KEY_Z);
        KeyMapping changed = keyMapping("changed_other", InputConstants.KEY_X);
        changed.setKey(InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_Z));

        assertTrue(ConfigScreen.hasKeybindCollision(defaultMapping, new KeyMapping[]{defaultMapping, changed}));
    }

    @Test
    void ignoresMatchingDefaultBindingsUntilOneIsChanged() {
        KeyMapping first = keyMapping("first_default", InputConstants.KEY_Z);
        KeyMapping second = keyMapping("second_default", InputConstants.KEY_Z);

        assertFalse(ConfigScreen.hasKeybindCollision(first, new KeyMapping[]{first, second}));
    }

    @Test
    void ignoresDifferentUnboundAndSelfBindings() {
        KeyMapping first = keyMapping("first", InputConstants.KEY_Z);
        KeyMapping second = keyMapping("second", InputConstants.KEY_X);

        assertFalse(ConfigScreen.hasKeybindCollision(first, new KeyMapping[]{first, second}));
        assertFalse(ConfigScreen.hasKeybindCollision(first, new KeyMapping[]{first}));

        first.setKey(InputConstants.UNKNOWN);
        assertFalse(ConfigScreen.hasKeybindCollision(first, new KeyMapping[]{first, second}));
    }

    @Test
    void optionDefaultStateTracksTheStoredValue() {
        ConfigValue<Integer> option = this.option("default_state", 75);

        assertTrue(ConfigScreen.isOptionDefault(option));

        option.setValue(50);
        assertFalse(ConfigScreen.isOptionDefault(option));

        option.resetToDefault();
        assertTrue(ConfigScreen.isOptionDefault(option));
    }

    @Test
    void resettingTellsTheNewValueAfterTheControlShowsIt() {
        ConfigValue<Integer> option = this.option("reset", 75);
        option.setValue(50);
        List<Object> calls = new ArrayList<>();

        // The second click changes nothing
        for (int click = 0; click < 2; click++) ConfigScreen.resetOption(option, () -> calls.add("control shows " + option.getValue()), calls::add);

        assertEquals(List.of("control shows 75", 75, "control shows 75"), calls);
    }

    @Test
    void resettingTellsNothingIfTheConfigTookTheChangeBack() throws IOException {
        ConfigValue<Integer> option = this.option("reset", 75);
        option.setValue(50);
        // A directory with content can't get replaced with the file
        Path file = option.getConfig().getFile();
        Files.delete(file);
        Files.createDirectories(file.resolve("child"));

        ConfigScreen.resetOption(option, () -> { }, value -> fail());

        assertEquals(50, option.getValue());
    }

    @Test
    void floatInputAcceptsOnlyFiniteFloats() {
        assertEquals(Optional.of(0.25F), ConfigScreen.parseFloatInput("0.25"));
        assertEquals(Optional.of(-1.5F), ConfigScreen.parseFloatInput("-1.5"));
        assertEquals(Optional.empty(), ConfigScreen.parseFloatInput(""));
        assertEquals(Optional.empty(), ConfigScreen.parseFloatInput("-"));
        assertEquals(Optional.empty(), ConfigScreen.parseFloatInput("NaN"));
        assertEquals(Optional.empty(), ConfigScreen.parseFloatInput("Infinity"));
    }

    @Test
    void inputDefaultStateRequiresValidDefaultTextAndTheStoredDefault() {
        ConfigValue<Float> option = this.option("float_input", 0.25F);

        assertTrue(ConfigScreen.isInputDefault(option, ".25", ConfigScreen::parseFloatInput));
        assertFalse(ConfigScreen.isInputDefault(option, "invalid", ConfigScreen::parseFloatInput));
        assertFalse(ConfigScreen.isInputDefault(option, "0.5", ConfigScreen::parseFloatInput));

        option.setValue(0.5F);
        assertFalse(ConfigScreen.isInputDefault(option, "0.25", ConfigScreen::parseFloatInput));
    }

    @Test
    void inputWidthsPreserveTheRowWidthAndMinimumInputWhenPossible() {
        ConfigScreen.InputWidths preferred = ConfigScreen.calculateInputWidths(305, 100);
        ConfigScreen.InputWidths constrained = ConfigScreen.calculateInputWidths(100, 100);

        assertEquals(100, preferred.labelWidth());
        assertEquals(200, preferred.inputWidth());
        assertEquals(20, constrained.labelWidth());
        assertEquals(75, constrained.inputWidth());
    }

    private <T> ConfigValue<T> option(String key, T defaultValue) {
        JsonConfig config = new JsonConfig(this.temporaryDirectory.resolve(key + ".json"));
        return config.option(key, defaultValue);
    }

    private static KeyMapping keyMapping(String suffix, int defaultKey) {
        return new KeyMapping("persephone.test." + suffix, defaultKey, CATEGORY);
    }

}
