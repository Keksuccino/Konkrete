package de.keksuccino.persephone.config.gui;

import com.mojang.blaze3d.platform.InputConstants;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.config.ConfigValue;
import de.keksuccino.persephone.config.options.Option;
import de.keksuccino.persephone.config.options.OptionSection;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ScrollableLayout;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.tabs.MenuTabBar;
import net.minecraft.client.gui.components.tabs.Tab;
import net.minecraft.client.gui.components.tabs.TabManager;
import net.minecraft.client.gui.layouts.HeaderAndFooterLayout;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.client.gui.layouts.LayoutElement;
import net.minecraft.client.gui.layouts.LayoutSettings;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * A screen where players can change the options of a mod, sorted into tabs. Extend it and create the tabs in {@link #buildTabs()}:
 *
 * <pre>{@code
 * public class ExampleScreen extends ConfigScreen {
 *
 *     private final ExampleOptions options;
 *
 *     public ExampleScreen(Screen parent, ExampleOptions options) {
 *         super(parent, Component.translatable("example.options.title"), "example.options");
 *         this.options = options;
 *     }
 *
 *     @Override
 *     protected List<OptionsTab> buildTabs() {
 *         // Has all options of the section
 *         OptionsTab hud = this.createTab(this.options.hud);
 *         // Only has what gets added to it
 *         OptionsTab general = this.createTab(Component.translatable("example.options.tab.general"));
 *         this.addOption(general, this.options.maxMessages);
 *         this.addPercentageSliderOption(general, this.options.strength, "example.options.strength", 0, 100);
 *         return List.of(general, hud);
 *     }
 *
 * }
 *
 * Minecraft.getInstance().gui.setScreen(new ExampleScreen(parent, options));
 * }</pre>
 *
 * <p>Every method that adds an option creates a row with a control and a reset button. Changes get saved right away, and the rows also fit on narrow windows. There are two rules:</p>
 * <ul>
 *     <li>Only call these methods while {@code buildTabs()} runs, because the screen forgets everything from before and gets its layout right after it. They are public, so big screens can move their
 *     tabs to separate classes.</li>
 *     <li>All options need a default value for the reset button. Values from {@link de.keksuccino.persephone.config.JsonConfig#optional(String, Class)} have none, so opening the screen would
 *     fail.</li>
 * </ul>
 *
 * <p>For options that are declared in a {@link de.keksuccino.persephone.config.options.ModOptions} class, {@link #createTab(OptionSection)} and {@link #addOption(OptionsTab, Option)} find the fitting
 * controls on their own. Only the translations are up to the mod. With the prefix {@code example.options}, an option with the key {@code corner} in the section {@code hud} uses these keys:</p>
 *
 * <ul>
 *     <li>{@code example.options.tab.hud} for the title of the tab</li>
 *     <li>{@code example.options.corner} for the label, like {@code Corner: %s}. Input fields have no {@code %s}, because the value is next to the label.</li>
 *     <li>{@code example.options.corner.desc} for the tooltip</li>
 *     <li>{@code example.options.corner.top_left} for the value {@code TOP_LEFT}. Only enums and options with a list of allowed texts need this.</li>
 * </ul>
 *
 * <p>If the standard controls don't fit, {@link #addWidgetOption(OptionsTab, ConfigValue, AbstractWidget, Runnable)} turns any widget into an option, and {@link OptionsTab#addChild(LayoutElement)}
 * adds everything else, like headings or complete layouts.</p>
 */
public abstract class ConfigScreen extends Screen {

    public static final int BUTTON_HEIGHT = 20;
    public static final int BUTTON_ROW_MAX_WIDTH = 360;
    public static final int CONTROL_GAP = 5;
    public static final int INPUT_GAP = 5;
    /** The maximum text length of input fields. Existing values that are longer don't get cut off. */
    public static final int INPUT_MAX_LENGTH = 32_767;
    public static final int INPUT_MIN_WIDTH = 75;
    public static final int INVALID_INPUT_COLOR = ARGB.opaque(TextColor.RED.getValue());
    public static final int OPTION_ROW_ADVANCE = 26;
    /** Preferred value color for normal cycle states. */
    public static final ChatFormatting OPTION_VALUE_COLOR = ChatFormatting.GOLD;
    /** Preferred value color for cycle states that represent disabled or equivalent behavior. */
    public static final ChatFormatting DISABLED_OPTION_VALUE_COLOR = ChatFormatting.RED;
    public static final int RESET_BUTTON_WIDTH = 50;
    public static final Identifier TAB_HEADER_BACKGROUND = Identifier.withDefaultNamespace("textures/gui/tab_header_background.png");
    public static final Consumer<LayoutSettings> NO_LAYOUT_ADJUSTMENTS = ignored -> {
    };

    @Nullable
    protected Screen parent;
    protected final String translationPrefix;
    protected final HeaderAndFooterLayout layout = new HeaderAndFooterLayout(this);
    protected final TabManager tabManager = new TabManager(this::addRenderableWidget, this::removeWidget);
    /** All widgets that get resized to the standard width of a control. */
    protected final List<AbstractWidget> primaryControls = new ArrayList<>();
    protected final List<InputControl> inputControls = new ArrayList<>();
    /** The reset buttons of all options. {@link #updateOptionResetButtons()} updates them. */
    protected final List<OptionControl> optionControls = new ArrayList<>();
    protected final List<KeybindControl> keybindControls = new ArrayList<>();
    /** Only {@code null} before {@link #init()} has built the tabs. */
    @Nullable
    protected MenuTabBar tabNavigationBar;
    /** The keybind that gets the next pressed key, or {@code null} if no keybind is waiting for one. */
    @Nullable
    protected KeybindSetting waitingForKeybind;

    /**
     * @param translationPrefix The start of the translation keys for declared options and their tabs, like {@code example.options}.
     */
    protected ConfigScreen(@Nullable Screen parent, @NotNull Component title, @NotNull String translationPrefix) {
        super(Objects.requireNonNull(title));
        this.parent = parent;
        this.translationPrefix = requireTranslationPrefix(translationPrefix);
    }

    /**
     * Creates the tabs with all of their options, see {@link ConfigScreen} for an example. Only runs once when the screen opens, and not again when the window changes its size or when the player
     * comes back to the same screen object. Call {@link #rebuildWidgets()} to run it again, for example because there are other options now.
     *
     * @return The tabs in the order players see them. The first one is selected at the start. With an empty list, opening the screen fails with an {@link IllegalStateException}.
     */
    @NotNull
    protected abstract List<OptionsTab> buildTabs();

    @Override
    protected void init() {

        this.layout.removeChildren();
        this.primaryControls.clear();
        this.inputControls.clear();
        this.optionControls.clear();
        this.keybindControls.clear();
        this.tabNavigationBar = null;
        this.waitingForKeybind = null;
        this.beforeBuildTabs();

        List<OptionsTab> tabs = List.copyOf(Objects.requireNonNull(this.buildTabs()));
        if (tabs.isEmpty()) throw new IllegalStateException("A config screen must contain at least one tab.");

        MenuTabBar.Builder tabBuilder = MenuTabBar.builder(this.tabManager, this.width);
        for (OptionsTab tab : tabs) {
            tabBuilder.addTab(tab.getTabTitle(), tab);
        }
        this.tabNavigationBar = tabBuilder.build();
        this.addRenderableWidget(this.tabNavigationBar);

        this.buildFooter();
        this.layout.visitWidgets(widget -> {
            widget.setTabOrderGroup(1);
            this.addRenderableWidget(widget);
        });

        this.updateControlWidths();
        this.updateOptionResetButtons();
        this.updateKeybindButtons();
        this.tabNavigationBar.selectTab(0, false);
        this.repositionElements();
        this.afterBuildTabs();

    }

    /** Lifecycle hook invoked after old controls are discarded and before {@link #buildTabs()}. */
    protected void beforeBuildTabs() {
    }

    /** Lifecycle hook invoked after all controls are registered and positioned. */
    protected void afterBuildTabs() {
    }

    /** Fills the footer of {@link #layout}, which only has the done button by default. To have multiple widgets next to each other, add them as one {@link LinearLayout}. */
    protected void buildFooter() {
        this.layout.addToFooter(Button.builder(CommonComponents.GUI_DONE, ignored -> this.onClose()).size(150, BUTTON_HEIGHT).build());
    }

    /**
     * Creates an empty tab. It only shows up if {@link #buildTabs()} returns it.
     */
    @NotNull
    public OptionsTab createTab(@NotNull Component title) {
        return new OptionsTab(Objects.requireNonNull(title));
    }

    /**
     * Creates a tab with all options of a section, in the order of their declaration. It only shows up if {@link #buildTabs()} returns it. See {@link ConfigScreen} for the translation keys.
     *
     * @throws IllegalArgumentException If one of the options has a type without a standard control, for example a list. For such a section, use {@link #createTab(Component)} and add the options one
     *         by one, the special ones with {@link #addWidgetOption(OptionsTab, ConfigValue, AbstractWidget, Runnable)}.
     */
    @NotNull
    public OptionsTab createTab(@NotNull OptionSection section) {
        OptionsTab tab = this.createTab(Component.translatable(this.translationPrefix + ".tab." + section.getName()));
        section.getOptions().forEach(option -> this.addOption(tab, option));
        return tab;
    }

    /**
     * Adds a declared option with the control that fits to its type and limits: a toggle for booleans, a cycle button for enums and lists of allowed values, a slider for ranges with steps, and an
     * input field for all other numbers and texts.
     *
     * <p>The translation key of the label is the prefix of this screen with the key of the option, but without its section. If options of different sections have the same key and need different
     * texts, use {@link #addOption(OptionsTab, Option, String)}.</p>
     *
     * @throws IllegalArgumentException If the option has another type, for example a list. Those need their own widget, see
     *         {@link #addWidgetOption(OptionsTab, ConfigValue, AbstractWidget, Runnable)}.
     */
    public void addOption(@NotNull OptionsTab tab, @NotNull Option<?> option) {
        this.addOption(tab, option, this.translationPrefix + "." + option.getKey());
    }

    /**
     * Adds a declared option with the control that fits to its type and limits: a toggle for booleans, a cycle button for enums and lists of allowed values, a slider for ranges with steps, and an
     * input field for all other numbers and texts.
     *
     * @param labelBaseKey The translation key of the label, which needs a {@code %s} for the value, except for input fields. The tooltip uses the same key with {@code .desc} at the end, and the names
     *                     of enum values and allowed texts use it with the lowercase value, like {@code .top_left}.
     * @throws IllegalArgumentException If the option has another type, for example a list. Those need their own widget, see
     *         {@link #addWidgetOption(OptionsTab, ConfigValue, AbstractWidget, Runnable)}.
     */
    public void addOption(@NotNull OptionsTab tab, @NotNull Option<?> option, @NotNull String labelBaseKey) {
        OptionControls.add(this, tab, option, labelBaseKey);
    }

    /**
     * Adds a button that turns an option on and off.
     *
     * @param labelBaseKey The translation key of the label, which needs a {@code %s} for the value. The tooltip uses the same key with {@code .desc} at the end.
     */
    public void addToggleOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Boolean> option, @NotNull String labelBaseKey) {
        this.addToggleOption(tab, option, labelBaseKey, NO_LAYOUT_ADJUSTMENTS);
    }

    /**
     * Adds a button that turns an option on and off, and changes the layout of its row.
     *
     * @param labelBaseKey The translation key of the label, which needs a {@code %s} for the value. The tooltip uses the same key with {@code .desc} at the end.
     * @param settings Changes the layout of the whole row, for example with {@code settings -> settings.paddingTop(10)}.
     */
    public void addToggleOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Boolean> option, @NotNull String labelBaseKey, @NotNull Consumer<LayoutSettings> settings) {
        Button button = this.buildToggleButton(option, labelBaseKey);
        this.addWidgetOption(tab, option, button, () -> button.setMessage(this.toggleMessage(option, labelBaseKey)), settings);
    }

    /**
     * Adds a button that switches to the next value with every click.
     *
     * @param nextValue Gets the current value and returns the next one. Has to start again after the last value.
     * @param messageFactory Gets the value and returns the complete text of the button, so with the name of the option. It should have the value in {@link #OPTION_VALUE_COLOR}, or in
     *                       {@link #DISABLED_OPTION_VALUE_COLOR} if the value turns something off.
     * @param descriptionKey The complete translation key of the tooltip. Nothing gets added to it.
     */
    public <T> void addCycleOption(@NotNull OptionsTab tab, @NotNull ConfigValue<T> option, @NotNull UnaryOperator<T> nextValue, @NotNull Function<T, Component> messageFactory, @NotNull String descriptionKey) {
        Button button = this.buildCycleButton(option, nextValue, messageFactory, descriptionKey);
        this.addWidgetOption(tab, option, button, () -> button.setMessage(messageFactory.apply(option.getValue())));
    }

    /**
     * Turns any widget into an option with the standard width and a reset button. <b>The widget has to do two things by itself after every change:</b> store the value in the option, and then call
     * {@link #updateOptionResetButtons()}. Otherwise, the reset button stays inactive.
     *
     * @param refreshControl Makes the widget show the current value of the option. Gets called after a reset.
     */
    public void addWidgetOption(@NotNull OptionsTab tab, @NotNull ConfigValue<?> option, @NotNull AbstractWidget widget, @NotNull Runnable refreshControl) {
        this.addWidgetOption(tab, option, widget, refreshControl, NO_LAYOUT_ADJUSTMENTS);
    }

    /**
     * Turns any widget into an option with the standard width and a reset button, and changes the layout of its row. <b>The widget has to do two things by itself after every change:</b> store the
     * value in the option, and then call {@link #updateOptionResetButtons()}. Otherwise, the reset button stays inactive.
     *
     * @param refreshControl Makes the widget show the current value of the option. Gets called after a reset.
     * @param settings Changes the layout of the whole row, for example with {@code settings -> settings.paddingTop(10)}.
     */
    public void addWidgetOption(@NotNull OptionsTab tab, @NotNull ConfigValue<?> option, @NotNull AbstractWidget widget, @NotNull Runnable refreshControl, @NotNull Consumer<LayoutSettings> settings) {
        this.addWidgetOption(tab, option, widget, this.buildResetButton(option, widget::getMessage, refreshControl), settings);
    }

    /**
     * Adds a widget as an option with a certain reset button. All options of this screen end up here, except for input fields and keybinds.
     */
    protected void addWidgetOption(@NotNull OptionsTab tab, @NotNull ConfigValue<?> option, @NotNull AbstractWidget widget, @NotNull Button resetButton, @NotNull Consumer<LayoutSettings> settings) {
        this.primaryControls.add(widget);
        this.optionControls.add(new OptionControl(() -> isOptionDefault(option), resetButton));
        tab.addChild(this.buildControlRowLayout(widget, resetButton), settings);
    }

    /**
     * Adds a slider for whole numbers. The range must divide evenly by the step.
     *
     * @param messageFactory Gets the value and returns the complete text of the slider, so with the name of the option.
     * @param descriptionKey The complete translation key of the tooltip. Nothing gets added to it.
     */
    @NotNull
    public ConfigSlider<Integer> addIntegerSliderOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Integer> option, int minimum, int maximum, int step, @NotNull Function<Integer, Component> messageFactory, @NotNull String descriptionKey) {
        return this.addIntegerSliderOption(tab, option, minimum, maximum, step, messageFactory, descriptionKey, (slider, value) -> {
        });
    }

    /**
     * Adds a slider for whole numbers and calls something after every change of the player. The range must divide evenly by the step.
     *
     * @param messageFactory Gets the value and returns the complete text of the slider, so with the name of the option.
     * @param descriptionKey The complete translation key of the tooltip. Nothing gets added to it.
     * @param valueChanged Gets called after the player changed the value with the slider or the reset button and it got saved. To also react to changes that don't come from this screen, use
     *                     {@link Option#onChange(Consumer)}.
     */
    @NotNull
    public ConfigSlider<Integer> addIntegerSliderOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Integer> option, int minimum, int maximum, int step, @NotNull Function<Integer, Component> messageFactory, @NotNull String descriptionKey, @NotNull BiConsumer<ConfigSlider<Integer>, Integer> valueChanged) {
        return this.addSliderOption(tab, option, ConfigSlider.SliderRange.integers(minimum, maximum, step), messageFactory, descriptionKey, valueChanged);
    }

    /**
     * Adds a slider for whole percentages. It shows the value with a percent sign.
     *
     * @param labelBaseKey The translation key of the label, which needs a {@code %s} for the value. The tooltip uses the same key with {@code .desc} at the end.
     */
    @NotNull
    public ConfigSlider<Integer> addPercentageSliderOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Integer> option, @NotNull String labelBaseKey, int minimumPercentage, int maximumPercentage) {
        return this.addPercentageSliderOption(tab, option, labelBaseKey, minimumPercentage, maximumPercentage, (slider, value) -> {
        });
    }

    /**
     * Adds a slider for whole percentages and calls something after every change of the player. It shows the value with a percent sign.
     *
     * @param labelBaseKey The translation key of the label, which needs a {@code %s} for the value. The tooltip uses the same key with {@code .desc} at the end.
     * @param valueChanged Gets called after the player changed the value with the slider or the reset button and it got saved. To also react to changes that don't come from this screen, use
     *                     {@link Option#onChange(Consumer)}.
     */
    @NotNull
    public ConfigSlider<Integer> addPercentageSliderOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Integer> option, @NotNull String labelBaseKey, int minimumPercentage, int maximumPercentage, @NotNull BiConsumer<ConfigSlider<Integer>, Integer> valueChanged) {
        return this.addIntegerSliderOption(tab, option, minimumPercentage, maximumPercentage, 1, value -> Component.translatable(labelBaseKey, Component.translatable("persephone.config.percentage", value)), labelBaseKey + ".desc", valueChanged);
    }

    /**
     * Adds a slider for decimal numbers. The range must divide evenly by the step.
     *
     * @param messageFactory Gets the value and returns the complete text of the slider, so with the name of the option.
     * @param descriptionKey The complete translation key of the tooltip. Nothing gets added to it.
     */
    @NotNull
    public ConfigSlider<Float> addFloatSliderOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Float> option, float minimum, float maximum, float step, @NotNull Function<Float, Component> messageFactory, @NotNull String descriptionKey) {
        return this.addFloatSliderOption(tab, option, minimum, maximum, step, messageFactory, descriptionKey, (slider, value) -> {
        });
    }

    /**
     * Adds a slider for decimal numbers and calls something after every change of the player. The range must divide evenly by the step.
     *
     * @param messageFactory Gets the value and returns the complete text of the slider, so with the name of the option.
     * @param descriptionKey The complete translation key of the tooltip. Nothing gets added to it.
     * @param valueChanged Gets called after the player changed the value with the slider or the reset button and it got saved. To also react to changes that don't come from this screen, use
     *                     {@link Option#onChange(Consumer)}.
     */
    @NotNull
    public ConfigSlider<Float> addFloatSliderOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Float> option, float minimum, float maximum, float step, @NotNull Function<Float, Component> messageFactory, @NotNull String descriptionKey, @NotNull BiConsumer<ConfigSlider<Float>, Float> valueChanged) {
        return this.addSliderOption(tab, option, ConfigSlider.SliderRange.floats(minimum, maximum, step), messageFactory, descriptionKey, valueChanged);
    }

    /**
     * Adds a slider with an own range, for all types of values and scales that the other slider methods don't cover.
     *
     * @param messageFactory Gets the value and returns the complete text of the slider, so with the name of the option.
     * @param descriptionKey The complete translation key of the tooltip. Nothing gets added to it.
     * @param valueChanged Gets called after the player changed the value with the slider or the reset button and it got saved. To also react to changes that don't come from this screen, use
     *                     {@link Option#onChange(Consumer)}.
     */
    @NotNull
    public <T> ConfigSlider<T> addSliderOption(@NotNull OptionsTab tab, @NotNull ConfigValue<T> option, @NotNull ConfigSlider.SliderRange<T> range, @NotNull Function<T, Component> messageFactory, @NotNull String descriptionKey, @NotNull BiConsumer<ConfigSlider<T>, T> valueChanged) {
        ConfigSlider<T> slider = new ConfigSlider<>(option, range, messageFactory, valueChanged, this::updateOptionResetButtons, this.getButtonWidth());
        slider.setTooltip(Tooltip.create(Component.translatable(descriptionKey)));
        Button resetButton = this.buildResetButton(option, slider::getMessage, slider::refreshFromOption, value -> valueChanged.accept(slider, value));
        this.addWidgetOption(tab, option, slider, resetButton, NO_LAYOUT_ADJUSTMENTS);
        return slider;
    }

    /**
     * Adds an input field for a decimal number of any size. Valid numbers get saved while the player types. Other text turns red, and the option keeps its last value.
     *
     * <p>Use {@link #addOption(OptionsTab, Option, String)} for options with a range. This field doesn't know the range, so it would replace numbers outside of it while the player still types.</p>
     *
     * @param labelBaseKey The translation key of the label, without a {@code %s}, because the value is in the input field. The tooltip uses the same key with {@code .desc} at the end.
     */
    @NotNull
    public EditBox addFloatInputOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Float> option, @NotNull String labelBaseKey) {
        return this.addInputOption(tab, option, Component.translatable(labelBaseKey), Tooltip.create(Component.translatable(labelBaseKey + ".desc")), value -> Float.toString(value), ConfigScreen::parseFloatInput, value -> {
        });
    }

    /**
     * Adds an input field for any type of value. Valid values get saved while the player types. Text that isn't valid turns red, and the option keeps its last value.
     *
     * @param label The text next to the field. The narrator reads it too.
     * @param formatter Turns the value into the text of the field, when the screen opens and after a reset.
     * @param parser Turns the text of the field into a value every time it changes. {@link Optional#empty()} means that the text isn't valid. That also has to be the result for values the option
     *               doesn't allow, like numbers outside of its range. Otherwise, the field replaces them with the closest allowed one while the player still types, so nobody could type 25 with a
     *               minimum of 10.
     */
    @NotNull
    public <T> EditBox addInputOption(@NotNull OptionsTab tab, @NotNull ConfigValue<T> option, @NotNull Component label, @NotNull Tooltip tooltip, @NotNull Function<T, String> formatter, @NotNull Function<String, Optional<T>> parser) {
        return this.addInputOption(tab, option, label, tooltip, formatter, parser, value -> {
        });
    }

    /**
     * Adds an input field for any type of value and calls something after every change of the player. Valid values get saved while the player types. Text that isn't valid turns red, and the option
     * keeps its last value.
     *
     * @param label The text next to the field. The narrator reads it too.
     * @param formatter Turns the value into the text of the field, when the screen opens and after a reset.
     * @param parser Turns the text of the field into a value every time it changes. {@link Optional#empty()} means that the text isn't valid. That also has to be the result for values the option
     *               doesn't allow, like numbers outside of its range. Otherwise, the field replaces them with the closest allowed one while the player still types, so nobody could type 25 with a
     *               minimum of 10.
     * @param valueChanged Gets called after the player changed the value with the field or the reset button and it got saved. To also react to changes that don't come from this screen, use
     *                     {@link Option#onChange(Consumer)}.
     */
    @NotNull
    public <T> EditBox addInputOption(@NotNull OptionsTab tab, @NotNull ConfigValue<T> option, @NotNull Component label, @NotNull Tooltip tooltip, @NotNull Function<T, String> formatter, @NotNull Function<String, Optional<T>> parser, @NotNull Consumer<T> valueChanged) {
        Objects.requireNonNull(tab);
        Objects.requireNonNull(option);
        Objects.requireNonNull(label);
        Objects.requireNonNull(tooltip);
        Objects.requireNonNull(formatter);
        Objects.requireNonNull(parser);
        Objects.requireNonNull(valueChanged);

        StringWidget labelWidget = new StringWidget(label, this.font);
        labelWidget.setTooltip(tooltip);

        EditBox input = new EditBox(this.font, INPUT_MIN_WIDTH, BUTTON_HEIGHT, label);
        input.setTooltip(tooltip);
        OptionInput<T> optionInput = new OptionInput<>(input, option, formatter, parser, valueChanged, this::updateOptionResetButtons);

        LinearLayout inputLayout = LinearLayout.horizontal().spacing(INPUT_GAP);
        inputLayout.addChild(labelWidget, settings -> settings.alignVerticallyMiddle());
        inputLayout.addChild(input);
        Button resetButton = this.buildResetButton(option, () -> label, optionInput::refreshFromOption, valueChanged);
        this.inputControls.add(new InputControl(labelWidget, input, labelWidget.getWidth()));
        this.optionControls.add(new OptionControl(optionInput::isDefault, resetButton));
        tab.addChild(this.buildControlRowLayout(inputLayout, resetButton));
        return input;
    }

    /**
     * Adds a button that changes the key of a {@link KeyMapping}, like in Minecraft's own controls screen. So this changes no option of the mod, and the key gets saved in the {@code options.txt} of
     * Minecraft.
     *
     * <p>After a click, the button waits for the next key or mouse button and uses it. Escape removes the key. If another keybind has the same key, the button gets brackets and its tooltip lists the
     * others. Two keybinds that both still have their default key don't count for that.</p>
     */
    public void addKeybindOption(@NotNull OptionsTab tab, @NotNull KeybindSetting setting) {
        Button keybindButton = this.buildKeybindButton(setting);
        Button resetButton = this.buildKeybindResetButton(setting);
        this.keybindControls.add(new KeybindControl(setting, keybindButton, resetButton));
        tab.addChild(this.buildControlRowLayout(keybindButton, resetButton));
    }

    /**
     * Creates the button of {@link #addToggleOption(OptionsTab, ConfigValue, String)}, but doesn't add it to the screen. For own widgets that contain it, or to change the button before adding it with
     * {@link #addWidgetOption(OptionsTab, ConfigValue, AbstractWidget, Runnable)}. {@link #toggleMessage} returns its text for a refresh.
     *
     * @param labelBaseKey The translation key of the label, which needs a {@code %s} for the value. The tooltip uses the same key with {@code .desc} at the end.
     */
    @NotNull
    public Button buildToggleButton(@NotNull ConfigValue<Boolean> option, @NotNull String labelBaseKey) {
        Button button = Button.builder(this.toggleMessage(option, labelBaseKey), pressedButton -> {
            option.setValue(!option.getValue());
            pressedButton.setMessage(this.toggleMessage(option, labelBaseKey));
            this.updateOptionResetButtons();
        }).size(this.getButtonWidth(), BUTTON_HEIGHT).tooltip(Tooltip.create(Component.translatable(labelBaseKey + ".desc"))).build();
        return button;
    }

    /**
     * Creates the button of {@link #addCycleOption}, but doesn't add it to the screen. For own widgets that contain it, or to change the button before adding it with
     * {@link #addWidgetOption(OptionsTab, ConfigValue, AbstractWidget, Runnable)}.
     *
     * @param nextValue Gets the current value and returns the next one. Has to start again after the last value.
     * @param messageFactory Gets the value and returns the complete text of the button, so with the name of the option. It should have the value in {@link #OPTION_VALUE_COLOR}, or in
     *                       {@link #DISABLED_OPTION_VALUE_COLOR} if the value turns something off.
     * @param descriptionKey The complete translation key of the tooltip. Nothing gets added to it.
     */
    @NotNull
    public <T> Button buildCycleButton(@NotNull ConfigValue<T> option, @NotNull UnaryOperator<T> nextValue, @NotNull Function<T, Component> messageFactory, @NotNull String descriptionKey) {
        Button button = Button.builder(messageFactory.apply(option.getValue()), pressedButton -> {
            option.update(nextValue);
            pressedButton.setMessage(messageFactory.apply(option.getValue()));
            this.updateOptionResetButtons();
        }).size(this.getButtonWidth(), BUTTON_HEIGHT).tooltip(Tooltip.create(Component.translatable(descriptionKey))).build();
        return button;
    }

    /**
     * Creates a button that changes an option back to its default. Only for completely own rows, because all methods that add an option already add this button. {@link #updateOptionResetButtons()}
     * only knows buttons that are in {@link #optionControls}, all others are always active.
     *
     * @param optionName The name of the option for the narrator.
     * @param refreshControl Makes the control show the current value of the option. Gets called after the reset.
     */
    @NotNull
    public Button buildResetButton(@NotNull ConfigValue<?> option, @NotNull Supplier<Component> optionName, @NotNull Runnable refreshControl) {
        return this.buildResetButton(option, optionName, refreshControl, value -> {
        });
    }

    /**
     * Creates a button that changes an option back to its default, like {@link #buildResetButton(ConfigValue, Supplier, Runnable)}, and calls something after that. The reset buttons of all options in
     * this screen come from here.
     *
     * @param optionName The name of the option for the narrator.
     * @param refreshControl Makes the control show the current value of the option. Gets called after the reset.
     * @param valueChanged Gets called with the new value after that. Doesn't get called if the option had its default value already, or if the config couldn't save the change and took it back.
     */
    @NotNull
    public <T> Button buildResetButton(@NotNull ConfigValue<T> option, @NotNull Supplier<Component> optionName, @NotNull Runnable refreshControl, @NotNull Consumer<? super T> valueChanged) {
        return Button.builder(Component.translatable("controls.reset"), ignored -> {
            resetOption(option, refreshControl, valueChanged);
            this.updateOptionResetButtons();
        }).size(RESET_BUTTON_WIDTH, BUTTON_HEIGHT).createNarration(defaultNarrationSupplier -> Component.translatable("narrator.controls.reset", optionName.get())).build();
    }

    /**
     * Returns the text of a toggle button: the label with a green or red text for the current value.
     *
     * @param labelBaseKey The translation key of the label, which needs a {@code %s} for the value.
     */
    @NotNull
    public Component toggleMessage(@NotNull ConfigValue<Boolean> option, @NotNull String labelBaseKey) {
        boolean enabled = option.getValue();
        Component value = Component.translatable(enabled ? "persephone.config.toggle.enabled" : "persephone.config.toggle.disabled").withStyle(Style.EMPTY.withColor(enabled ? ChatFormatting.GREEN : ChatFormatting.RED));
        return Component.translatable(labelBaseKey, value);
    }

    public boolean isTabSelected(@Nullable OptionsTab tab) {
        return tab != null && this.tabManager.getCurrentTab() == tab;
    }

    /**
     * Activates the reset buttons of all options that don't have their default value, and deactivates all others. The standard controls call this on their own. Own widgets have to call it after every
     * change.
     */
    public void updateOptionResetButtons() {
        for (OptionControl control : this.optionControls) {
            control.resetButton().active = !control.defaultState().getAsBoolean();
        }
    }

    protected void updateControlWidths() {
        int rowWidth = this.getButtonWidth();
        int controlWidth = calculatePrimaryControlWidth(rowWidth);
        for (AbstractWidget control : this.primaryControls) {
            control.setWidth(controlWidth);
        }
        for (InputControl control : this.inputControls) {
            InputWidths widths = calculateInputWidths(controlWidth, control.preferredLabelWidth());
            control.label().setWidth(widths.labelWidth());
            control.input().setWidth(widths.inputWidth());
        }
        for (OptionControl control : this.optionControls) {
            control.resetButton().setWidth(RESET_BUTTON_WIDTH);
        }
        for (KeybindControl control : this.keybindControls) {
            control.keybindButton().setWidth(controlWidth);
            control.resetButton().setWidth(RESET_BUTTON_WIDTH);
        }
    }

    /**
     * The width of a whole option row, with the control, the gap and the reset button. See {@link #calculatePrimaryControlWidth(int)} for the control alone.
     */
    public int getButtonWidth() {
        return Math.min(BUTTON_ROW_MAX_WIDTH, Math.max(RESET_BUTTON_WIDTH + CONTROL_GAP + 1, this.width - 40));
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent event, boolean doubleClick) {
        if (this.waitingForKeybind != null) {
            Services.PLATFORM.setKeyMappingKey(this.waitingForKeybind.keyMapping(), InputConstants.Type.MOUSE.getOrCreate(event.button()));
            this.afterKeybindChanged();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent event) {
        if (this.waitingForKeybind != null) {
            Services.PLATFORM.setKeyMappingKey(this.waitingForKeybind.keyMapping(), event.isEscape() ? InputConstants.UNKNOWN : InputConstants.getKey(event));
            this.afterKeybindChanged();
            return true;
        }
        if (this.tabNavigationBar != null && this.tabNavigationBar.keyPressed(event)) return true;
        return super.keyPressed(event);
    }

    @Override
    protected void repositionElements() {
        if (this.tabNavigationBar == null) return;
        this.tabNavigationBar.arrangeElements(this.width);
        int tabAreaTop = this.tabNavigationBar.getRectangle().bottom();
        ScreenRectangle tabArea = new ScreenRectangle(0, tabAreaTop, this.width, Math.max(0, this.height - this.layout.getFooterHeight() - tabAreaTop));
        this.tabManager.setTabArea(tabArea);
        this.layout.setHeaderHeight(tabAreaTop);
        this.layout.arrangeElements();
    }

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        if (this.shouldRenderFooterSeparator()) {
            graphics.blit(GuiPipeline.TEXTURED, Screen.FOOTER_SEPARATOR, 0, this.height - this.layout.getFooterHeight() - 2, 0.0F, 0.0F, this.width, 2, 32, 2);
        }
    }

    protected boolean shouldRenderFooterSeparator() {
        return true;
    }

    @Override
    protected void extractMenuBackground(@NotNull GuiGraphicsExtractor graphics) {
        graphics.blit(GuiPipeline.TEXTURED, TAB_HEADER_BACKGROUND, 0, 0, 0.0F, 0.0F, this.width, this.layout.getHeaderHeight(), 16, 16);
        this.extractMenuBackground(graphics, 0, this.layout.getHeaderHeight(), this.width, this.height);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().gui.setScreen(this.parent);
    }

    @NotNull
    protected Button buildKeybindButton(@NotNull KeybindSetting setting) {
        KeyMapping keyMapping = setting.keyMapping();
        return Button.builder(Component.empty(), ignored -> {
            this.waitingForKeybind = setting;
            this.updateKeybindButtons();
        }).size(calculatePrimaryControlWidth(this.getButtonWidth()), BUTTON_HEIGHT).createNarration(defaultNarrationSupplier -> keyMapping.isUnbound() ? Component.translatable("narrator.controls.unbound", Component.translatable(keyMapping.getName())) : Component.translatable("narrator.controls.bound", Component.translatable(keyMapping.getName()), defaultNarrationSupplier.get())).build();
    }

    @NotNull
    protected Button buildKeybindResetButton(@NotNull KeybindSetting setting) {
        KeyMapping keyMapping = setting.keyMapping();
        return Button.builder(Component.translatable("controls.reset"), ignored -> {
            Services.PLATFORM.setKeyMappingKey(keyMapping, keyMapping.getDefaultKey());
            this.afterKeybindChanged();
        }).size(RESET_BUTTON_WIDTH, BUTTON_HEIGHT).createNarration(defaultNarrationSupplier -> Component.translatable("narrator.controls.reset", Component.translatable(keyMapping.getName()))).build();
    }

    protected void updateKeybindButtons() {
        for (KeybindControl control : this.keybindControls) {
            KeyMapping keyMapping = control.setting().keyMapping();
            control.keybindButton().setMessage(this.keybindMessage(control.setting()));
            control.keybindButton().setTooltip(this.keybindTooltip(control.setting()));
            control.resetButton().active = !keyMapping.isDefault();
        }
    }

    @NotNull
    protected Component keybindMessage(@NotNull KeybindSetting setting) {
        KeyMapping keyMapping = setting.keyMapping();
        Component value = keyMapping.getTranslatedKeyMessage().copy().withStyle(Style.EMPTY.withColor(OPTION_VALUE_COLOR));
        Component message = Component.translatable(setting.labelKey(), value);
        if (this.waitingForKeybind == setting) {
            return Component.literal("> ").append(message.copy().withStyle(ChatFormatting.WHITE, ChatFormatting.UNDERLINE)).append(" <").withStyle(ChatFormatting.YELLOW);
        }
        if (this.hasKeybindCollision(keyMapping)) {
            return Component.literal("[ ").append(message.copy().withStyle(ChatFormatting.WHITE)).append(" ]").withStyle(ChatFormatting.YELLOW);
        }
        return message;
    }

    @Nullable
    protected Tooltip keybindTooltip(@NotNull KeybindSetting setting) {
        KeyMapping keyMapping = setting.keyMapping();
        if (!this.hasKeybindCollision(keyMapping)) return Tooltip.create(Component.translatable(setting.descriptionKey()));

        MutableComponent collisions = Component.empty();
        boolean first = true;
        if (this.minecraft != null) {
            for (KeyMapping otherKey : this.minecraft.options.keyMappings) {
                if (otherKey != keyMapping && keyMapping.same(otherKey) && (!otherKey.isDefault() || !keyMapping.isDefault())) {
                    if (!first) collisions.append(", ");
                    collisions.append(Component.translatable(otherKey.getName()));
                    first = false;
                }
            }
        }
        return Tooltip.create(Component.translatable("persephone.config.keybind.duplicate", collisions));
    }

    protected boolean hasKeybindCollision(@NotNull KeyMapping keyMapping) {
        return this.minecraft != null && hasKeybindCollision(keyMapping, this.minecraft.options.keyMappings);
    }

    /** Has to get called after the keybind in {@link #waitingForKeybind} got its new key. */
    protected void afterKeybindChanged() {
        this.waitingForKeybind = null;
        KeyMapping.resetMapping();
        if (this.minecraft != null) this.minecraft.options.save();
        this.updateKeybindButtons();
    }

    /** Puts a control and its reset button next to each other, like in all standard option rows. */
    @NotNull
    public LinearLayout buildControlRowLayout(@NotNull LayoutElement control, @NotNull Button resetButton) {
        LinearLayout row = LinearLayout.horizontal().spacing(CONTROL_GAP);
        row.addChild(control);
        row.addChild(resetButton);
        return row;
    }

    /**
     * The width of the control in an option row, without the gap and the reset button.
     *
     * @param rowWidth See {@link #getButtonWidth()}.
     */
    public static int calculatePrimaryControlWidth(int rowWidth) {
        return rowWidth - RESET_BUTTON_WIDTH - CONTROL_GAP;
    }

    /**
     * What a reset button does, see {@link #buildResetButton(ConfigValue, Supplier, Runnable, Consumer)}.
     */
    static <T> void resetOption(@NotNull ConfigValue<T> option, @NotNull Runnable refreshControl, @NotNull Consumer<? super T> valueChanged) {
        T previousValue = option.getValue();
        option.resetToDefault();
        refreshControl.run();
        T value = option.getValue();
        if (!Objects.equals(previousValue, value)) valueChanged.accept(value);
    }

    public static boolean isOptionDefault(@NotNull ConfigValue<?> option) {
        return Objects.equals(option.getValue(), option.getDefaultValue());
    }

    public static <T> boolean isInputDefault(@NotNull ConfigValue<T> option, @NotNull String inputValue, @NotNull Function<String, Optional<T>> parser) {
        Optional<T> parsedValue = Objects.requireNonNull(parser.apply(inputValue));
        return isOptionDefault(option) && parsedValue.isPresent() && Objects.equals(option.getDefaultValue(), parsedValue.get());
    }

    @NotNull
    public static Optional<Float> parseFloatInput(@NotNull String value) {
        try {
            float parsedValue = Float.parseFloat(value);
            return Float.isFinite(parsedValue) ? Optional.of(parsedValue) : Optional.empty();
        } catch (NumberFormatException ignored) {
            return Optional.empty();
        }
    }

    @NotNull
    public static InputWidths calculateInputWidths(int rowWidth, int preferredLabelWidth) {
        int availableWidth = Math.max(2, rowWidth - INPUT_GAP);
        int labelWidth = Math.min(Math.max(1, preferredLabelWidth), Math.max(1, availableWidth - INPUT_MIN_WIDTH));
        return new InputWidths(labelWidth, availableWidth - labelWidth);
    }

    public static boolean hasKeybindCollision(@NotNull KeyMapping keyMapping, @NotNull KeyMapping[] keyMappings) {
        if (keyMapping.isUnbound()) return false;
        for (KeyMapping otherKey : keyMappings) {
            if (otherKey != keyMapping && keyMapping.same(otherKey) && (!otherKey.isDefault() || !keyMapping.isDefault())) return true;
        }
        return false;
    }

    @NotNull
    private static String requireTranslationPrefix(@NotNull String translationPrefix) {
        String prefix = Objects.requireNonNull(translationPrefix);
        if (prefix.isBlank()) throw new IllegalArgumentException("The config screen translation prefix cannot be blank.");
        return prefix;
    }

    /**
     * A keybind that players can change in a {@link ConfigScreen}, see {@link ConfigScreen#addKeybindOption}.
     *
     * @param keyMapping Has to be registered in the game like every other keybind, otherwise its key doesn't get saved.
     * @param labelKey The translation key of the button, which needs a {@code %s} for the name of the key.
     * @param descriptionKey The complete translation key of the tooltip.
     */
    public record KeybindSetting(@NotNull KeyMapping keyMapping, @NotNull String labelKey, @NotNull String descriptionKey) {

        public KeybindSetting {
            Objects.requireNonNull(keyMapping);
            Objects.requireNonNull(labelKey);
            Objects.requireNonNull(descriptionKey);
        }

    }

    public record InputWidths(int labelWidth, int inputWidth) {
    }

    public record InputControl(@NotNull StringWidget label, @NotNull EditBox input, int preferredLabelWidth) {
    }

    public record OptionControl(@NotNull BooleanSupplier defaultState, @NotNull Button resetButton) {
    }

    public record KeybindControl(@NotNull KeybindSetting setting, @NotNull Button keybindButton, @NotNull Button resetButton) {
    }

    /** A scrollable list of options. Extend it for tabs that need a different layout. */
    public class OptionsTab implements Tab {

        protected final Component title;
        protected final LinearLayout optionsLayout;
        protected final ScrollableLayout scrollableLayout;

        public OptionsTab(@NotNull Component title) {
            this.title = title;
            this.optionsLayout = LinearLayout.vertical().spacing(OPTION_ROW_ADVANCE - BUTTON_HEIGHT);
            this.optionsLayout.defaultCellSetting().alignHorizontallyCenter();
            this.scrollableLayout = new ScrollableLayout(ConfigScreen.this.minecraft, this.optionsLayout, BUTTON_HEIGHT);
            this.scrollableLayout.setScrollbarSpacing(2);
        }

        /**
         * Adds a row with any content, like a heading or a complete layout. It keeps its own size. To give a widget
         * the standard width of a control, use {@link ConfigScreen#addWidgetOption(OptionsTab, ConfigValue, AbstractWidget, Runnable)}
         * or add it to {@link ConfigScreen#primaryControls} as well.
         */
        public void addChild(@NotNull LayoutElement child) {
            this.optionsLayout.addChild(child);
        }

        /**
         * Adds a row with any content, like {@link #addChild(LayoutElement)}, and changes its layout.
         *
         * @param settings For example {@code settings -> settings.paddingTop(10)}.
         */
        public void addChild(@NotNull LayoutElement child, @NotNull Consumer<LayoutSettings> settings) {
            this.optionsLayout.addChild(child, settings);
        }

        /** The label of this tab's button in the tab bar. */
        @NotNull
        public Component getTabTitle() {
            return this.title;
        }

        @Override
        public Component getTabExtraNarration() {
            return Component.empty();
        }

        @Override
        public void visitChildren(@NotNull Consumer<AbstractWidget> childrenConsumer) {
            // ScrollableLayout caches its content widgets, so refresh before TabManager registers it.
            this.scrollableLayout.arrangeElements();
            this.scrollableLayout.visitWidgets(childrenConsumer);
        }

        @Override
        public void doLayout(@NotNull ScreenRectangle screenRectangle) {
            ConfigScreen.this.updateControlWidths();
            int topY = Math.max(screenRectangle.top() + 4, Math.min(50, screenRectangle.bottom() - BUTTON_HEIGHT));
            this.scrollableLayout.setMinWidth(ConfigScreen.this.getButtonWidth());
            this.scrollableLayout.arrangeElements();
            this.scrollableLayout.setMaxHeight(Math.max(BUTTON_HEIGHT, screenRectangle.bottom() - topY));
            this.scrollableLayout.setPosition((ConfigScreen.this.width - this.scrollableLayout.getWidth()) / 2, topY);
        }

        @Override
        public Layout getLayout() {
            return this.scrollableLayout;
        }

    }

}
