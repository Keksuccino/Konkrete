package de.keksuccino.persephone.config.extension;

import com.google.gson.Gson;
import com.google.gson.JsonDeserializer;
import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;
import com.google.gson.JsonSerializer;
import de.keksuccino.persephone.config.ConfigValue;
import de.keksuccino.persephone.config.JsonConfig;
import de.keksuccino.persephone.config.LegacyConfigReader;
import de.keksuccino.persephone.config.gui.ConfigScreen;
import de.keksuccino.persephone.config.gui.ConfigSlider;
import de.keksuccino.persephone.config.options.ModOptions;
import de.keksuccino.persephone.config.options.Option;
import de.keksuccino.persephone.config.options.OptionSection;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Uses the config API like a mod that customizes it. This class has to stay outside of the config packages, because that way it only compiles as long as
 * everything it uses is accessible for other mods.
 */
class ConfigExtensionTest {

    @TempDir
    Path directory;

    @Test
    void ownGsonStoresTypesThatNeedAnAdapter() {
        Gson gson = JsonConfig.DEFAULT_GSON.newBuilder().registerTypeAdapter(Duration.class, (JsonSerializer<Duration>) (value, type, context) -> new JsonPrimitive(value.toString())).registerTypeAdapter(Duration.class, (JsonDeserializer<Duration>) (json, type, context) -> Duration.parse(json.getAsString())).create();
        new JsonConfig(this.file(), null, gson).option("delay", Duration.ofSeconds(1L)).setValue(Duration.ofMinutes(5L));

        assertEquals(Duration.ofMinutes(5L), new JsonConfig(this.file(), null, gson).option("delay", Duration.ofSeconds(1L)).getValue());
    }

    @Test
    void ownTypeCheckAcceptsEnumsThatAreStoredAsNumbers() {
        new NumberedEnumConfig(this.file()).level.setValue(Level.HIGH);

        assertEquals(Level.HIGH, new NumberedEnumConfig(this.file()).level.getValue());
    }

    @Test
    void ownValuesSeeEveryKindOfChange() {
        LimitedConfig config = new LimitedConfig(this.file());

        assertEquals(10, config.amount.setValue(50).getValue());
        assertEquals(10, config.amount.update(value -> value + 1).getValue());
        assertEquals(8, config.amount.update(value -> value - 2).getValue());
        assertEquals(5, config.amount.resetToDefault().getValue());
        assertEquals(List.of(10, 8, 5), config.changes);
    }

    @Test
    void overriddenSaveCanDelayWriting() throws IOException {
        DelayedConfig config = new DelayedConfig(this.file(), null);
        config.first.setValue(2);
        config.second.setValue(3);
        assertFalse(Files.exists(this.file()));
        assertEquals(2, config.first.getValue());

        config.delayed = false;
        assertTrue(config.save());

        DelayedConfig reloaded = new DelayedConfig(this.file(), null);
        assertEquals(2, reloaded.first.getValue());
        assertEquals(3, reloaded.second.getValue());
    }

    @Test
    void convertingALegacyFileNeverCallsOverriddenSaveInTheConstructor() throws IOException {
        Path legacyFile = this.directory.resolve("config.txt");
        Files.writeString(legacyFile, "##[general]\nI:count = '8';\n");
        assertEquals(8, LegacyConfigReader.read(legacyFile).getValues().getAsJsonObject("general").get("count").getAsInt());

        DelayedConfig config = new DelayedConfig(this.file(), legacyFile);

        assertEquals(0, config.saveCalls.size());
        assertTrue(Files.exists(this.file()));
        assertFalse(Files.exists(legacyFile));
    }

    @Test
    void registeredValuesAllowResettingTheWholeConfig() {
        DelayedConfig config = new DelayedConfig(this.file(), null);
        config.first.setValue(7);
        config.second.setValue(8);

        assertEquals(List.of(config.first, config.second), config.getRegisteredValues());
        config.getRegisteredValues().forEach(ConfigValue::resetToDefault);

        assertEquals(0, config.first.getValue());
        assertEquals(0, config.second.getValue());
    }

    @Test
    void optionsOfAModWorkOutsideOfTheConfigPackage() throws IOException {
        Files.writeString(this.file(), "{\"general\": {\"alpha\": 0.5}}");
        ExampleOptions options = new ExampleOptions(this.file());
        List<Level> levels = new ArrayList<>();
        Option.Listener listener = options.level.onChange(levels::add);

        options.level.setValue(Level.HIGH);
        listener.remove();
        options.level.resetToDefault();

        assertEquals(0.5F, options.opacity.getValue());
        assertEquals(10_000, options.maxMessages.setValue(50_000).getValue());
        assertEquals("Hello!", options.welcomeMessage.setValue(" ").getValue());
        assertEquals(List.of(Level.HIGH), levels);
        assertEquals(10_000, new ExampleOptions(this.file()).maxMessages.getValue());
    }

    @Test
    void ownSliderRangeSupportsOtherTypesAndScales() {
        ConfigValue<Long> option = new JsonConfig(this.file()).option("size", 1L);
        List<Long> changes = new ArrayList<>();
        ConfigSlider<Long> slider = new ConfigSlider<>(option, new PowerOfTwoRange(), value -> Component.literal(value + " MB"), (movedSlider, value) -> changes.add(value), () -> {}, 200) {
            @Override
            protected void updateMessage() {
                super.updateMessage();
                if (this.getSelectedValue() == 1024L) this.setMessage(Component.literal("1 GB"));
            }
        };
        assertEquals("1 MB", slider.getMessage().getString());

        option.setValue(1024L);
        slider.refreshFromOption();

        assertEquals("1 GB", slider.getMessage().getString());
        assertEquals(1024L, slider.getSelectedValue());
        assertEquals(List.of(), changes);
    }

    private Path file() {
        return this.directory.resolve("config.json");
    }

    private enum Level {

        LOW,
        HIGH

    }

    private static final class NumberedEnumConfig extends JsonConfig {

        private final ConfigValue<Level> level = this.option("level", Level.LOW);

        private NumberedEnumConfig(Path file) {
            super(file, null, DEFAULT_GSON.newBuilder().registerTypeAdapter(Level.class, (JsonSerializer<Level>) (value, type, context) -> new JsonPrimitive(value.ordinal())).registerTypeAdapter(Level.class, (JsonDeserializer<Level>) (json, type, context) -> Level.values()[json.getAsInt()]).create());
        }

        @Override
        protected boolean isCompatibleJsonType(@NotNull JsonElement element, @NotNull Type type) {
            return type == Level.class ? element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber() : super.isCompatibleJsonType(element, type);
        }

    }

    private static final class ExampleOptions extends ModOptions {

        private final OptionSection general = this.section("general");
        private final OptionSection hud = this.section("hud");
        private final Option<Integer> maxMessages = this.general.define("max_messages", 100).range(1, 10_000).create();
        private final Option<String> welcomeMessage = this.general.define("welcome_message", "Hello!").limits(text -> text.isBlank() ? null : text).create();
        private final Option<Float> opacity = this.hud.define("opacity", 0.8F).range(0.0F, 1.0F, 0.05F).renamedFrom("general", "alpha").create();
        private final Option<Level> level = this.hud.define("level", Level.LOW).allowedValues(Level.values()).create();

        private ExampleOptions(Path file) {
            super(file);
        }

    }

    private static final class LimitedConfig extends JsonConfig {

        private final List<Object> changes = new ArrayList<>();
        private final ConfigValue<Integer> amount = this.option("amount", 5);

        private LimitedConfig(Path file) {
            super(file);
        }

        @NotNull
        @Override
        protected <T> ConfigValue<T> createValue(@NotNull ValuePath path, @NotNull Type type, @Nullable T defaultValue, boolean hasDefaultValue) {
            return new ConfigValue<>(this, path, type, defaultValue, hasDefaultValue) {
                @Override
                @SuppressWarnings("unchecked")
                protected T limitValue(@NotNull T value) {
                    return value instanceof Integer number ? (T) (Integer) Math.min(number, 10) : value;
                }

                @Override
                protected void onValueChanged(@Nullable T previousValue, @Nullable T newValue) {
                    LimitedConfig.this.changes.add(newValue);
                }
            };
        }

    }

    private static final class DelayedConfig extends JsonConfig {

        // Is still null while the constructor of JsonConfig runs, so calling save() in there would fail
        private final List<Boolean> saveCalls = new ArrayList<>();
        private boolean delayed = true;
        private final ConfigValue<Integer> first = this.option("first", 0);
        private final ConfigValue<Integer> second = this.option("second", 0);

        private DelayedConfig(Path file, Path legacyFile) {
            super(file, legacyFile);
        }

        @Override
        public synchronized boolean save() {
            this.saveCalls.add(this.delayed);
            return this.delayed || super.save();
        }

    }

    private static final class PowerOfTwoRange implements ConfigSlider.SliderRange<Long> {

        @Override
        public int stepCount() {
            return 10;
        }

        @Override
        public double toSliderValue(@NotNull Long value, @NotNull Long fallback) {
            return (63 - Long.numberOfLeadingZeros(value)) / 10.0D;
        }

        @NotNull
        @Override
        public Long fromSliderValue(double sliderValue, @NotNull Long fallback) {
            return 1L << Math.round(Math.clamp(sliderValue, 0.0D, 1.0D) * 10.0D);
        }

    }

    /**
     * Never gets opened, because screens need a running game. It only has to compile.
     */
    @SuppressWarnings("unused")
    private static final class CustomScreen extends ConfigScreen {

        private final ConfigValue<Boolean> option;
        private final ExampleOptions options;

        private CustomScreen(@Nullable Screen parent, ConfigValue<Boolean> option, ExampleOptions options) {
            super(parent, Component.empty(), "test");
            this.option = option;
            this.options = options;
        }

        @NotNull
        @Override
        protected List<OptionsTab> buildTabs() {
            OptionsTab tab = new CustomTab();
            CustomTabContent.build(this, tab, this.option);
            Button resetButton = this.buildResetButton(this.option, Component::empty, this::updateKeybindButtons);
            this.optionControls.add(new OptionControl(() -> isOptionDefault(this.option), resetButton));
            tab.addChild(this.buildControlRowLayout(LinearLayout.horizontal(), resetButton));
            this.addOption(tab, this.options.maxMessages);
            this.addOption(tab, this.options.opacity, "test.other_key");
            return List.of(tab, this.createTab(this.options.hud), this.createTab(Component.empty()));
        }

        @Override
        protected void afterBuildTabs() {
            if (this.tabNavigationBar != null) this.tabNavigationBar.selectTab(1, false);
        }

        @Override
        protected void buildFooter() {
            super.buildFooter();
            this.layout.addToFooter(new StringWidget(Component.empty(), this.font));
        }

        @Nullable
        @Override
        protected Tooltip keybindTooltip(@NotNull KeybindSetting setting) {
            return this.waitingForKeybind == setting ? null : super.keybindTooltip(setting);
        }

        private final class CustomTab extends OptionsTab {

            private CustomTab() {
                super(Component.empty());
                this.optionsLayout.spacing(CONTROL_GAP);
            }

        }

    }

    /**
     * Fills a tab without being part of the screen.
     */
    private static final class CustomTabContent {

        private static void build(ConfigScreen screen, ConfigScreen.OptionsTab tab, ConfigValue<Boolean> option) {
            tab.addChild(new StringWidget(Component.empty(), screen.getFont()));
            screen.addToggleOption(tab, option, "test.option");
            Button button = screen.buildToggleButton(option, "test.option");
            screen.addWidgetOption(tab, option, button, () -> button.setMessage(screen.toggleMessage(option, "test.option")));
        }

    }

}
