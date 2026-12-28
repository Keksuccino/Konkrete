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
import java.util.function.DoubleFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * Reusable tabbed options UI for {@link ConfigValue} backed settings.
 *
 * <p>Subclasses only need to create tabs in {@link #buildTabs()} and add controls with the provided
 * templates. Each template writes changes immediately, adds a reset button, handles narrow screens,
 * and refreshes its reset state.</p>
 *
 * <p>For options that are declared in a {@link de.keksuccino.persephone.config.options.ModOptions} class, {@link #createTab(OptionSection)}
 * and {@link #addOption(OptionsTab, Option)} find the fitting controls on their own. Only the translations are up to the mod. With the prefix {@code example.options},
 * an option with the key {@code corner} in the section {@code hud} uses these keys:</p>
 *
 * <ul>
 *     <li>{@code example.options.tab.hud} for the title of the tab</li>
 *     <li>{@code example.options.corner} for the label, like {@code Corner: %s}. Input fields have no {@code %s}, because the value is next to the label.</li>
 *     <li>{@code example.options.corner.desc} for the tooltip</li>
 *     <li>{@code example.options.corner.top_left} for the value {@code TOP_LEFT}. Only enums and options with a list of allowed texts need this.</li>
 * </ul>
 *
 * <p>If the templates don't fit, {@link #addWidgetOption(OptionsTab, ConfigValue, AbstractWidget, Runnable)} turns any widget
 * into an option, and {@link OptionsTab#addChild(LayoutElement)} adds everything else, like headings or complete layouts.
 * All methods that build options are public, so big screens can move their tabs to separate classes.</p>
 *
 * <pre>{@code
 * @Override
 * protected List<OptionsTab> buildTabs() {
 *     // Has all options of the section
 *     OptionsTab hud = this.createTab(options.hud);
 *     // Only has what gets added to it
 *     OptionsTab general = this.createTab(Component.translatable("example.options.tab.general"));
 *     this.addOption(general, options.maxMessages);
 *     this.addPercentageSliderOption(general, options.strength, "example.options.strength", 0, 100);
 *     return List.of(general, hud);
 * }
 * }</pre>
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

    /** Creates and populates this screen's tabs in display order. */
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

    @NotNull
    public OptionsTab createTab(@NotNull Component title) {
        return new OptionsTab(Objects.requireNonNull(title));
    }

    /** Creates a tab with all options of a section, in the order of their declaration. See {@link #addOption(OptionsTab, Option)} for the supported types. */
    @NotNull
    public OptionsTab createTab(@NotNull OptionSection section) {
        OptionsTab tab = this.createTab(Component.translatable(this.translationPrefix + ".tab." + section.getName()));
        section.getOptions().forEach(option -> this.addOption(tab, option));
        return tab;
    }

    /**
     * Adds a declared option with the control that fits to its type and limits, see {@link #addOption(OptionsTab, Option, String)}. The translation key of the label is the prefix of this screen with the key of the option.
     */
    public void addOption(@NotNull OptionsTab tab, @NotNull Option<?> option) {
        this.addOption(tab, option, this.translationPrefix + "." + option.getKey());
    }

    /**
     * Adds a declared option with the control that fits to its type and limits: a toggle for booleans, a cycle button for enums and lists of allowed values, a slider for ranges with steps, and an input field for all other numbers and texts.
     *
     * @throws IllegalArgumentException If the option has another type. Those need their own widget, see {@link #addWidgetOption(OptionsTab, ConfigValue, AbstractWidget, Runnable)}.
     */
    public void addOption(@NotNull OptionsTab tab, @NotNull Option<?> option, @NotNull String labelBaseKey) {
        OptionControls.add(this, tab, option, labelBaseKey);
    }

    public void addToggleOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Boolean> option, @NotNull String labelBaseKey) {
        this.addToggleOption(tab, option, labelBaseKey, NO_LAYOUT_ADJUSTMENTS);
    }

    public void addToggleOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Boolean> option, @NotNull String labelBaseKey, @NotNull Consumer<LayoutSettings> settings) {
        Button button = this.buildToggleButton(option, labelBaseKey);
        this.addWidgetOption(tab, option, button, () -> button.setMessage(this.toggleMessage(option, labelBaseKey)), settings);
    }

    /**
     * Adds a cycling option. The value produced by {@code messageFactory} should preferably use
     * {@link #OPTION_VALUE_COLOR}, or {@link #DISABLED_OPTION_VALUE_COLOR} for a disabled-like state.
     */
    public <T> void addCycleOption(@NotNull OptionsTab tab, @NotNull ConfigValue<T> option, @NotNull UnaryOperator<T> nextValue, @NotNull Function<T, Component> messageFactory, @NotNull String descriptionKey) {
        Button button = this.buildCycleButton(option, nextValue, messageFactory, descriptionKey);
        this.addWidgetOption(tab, option, button, () -> button.setMessage(messageFactory.apply(option.getValue())));
    }

    /**
     * Turns any widget into an option with standard sizing and a reset button. The widget has to store
     * changed values itself and call {@link #updateOptionResetButtons()} afterwards.
     *
     * @param refreshControl Makes the widget show the current config value. Gets called after a reset.
     */
    public void addWidgetOption(@NotNull OptionsTab tab, @NotNull ConfigValue<?> option, @NotNull AbstractWidget widget, @NotNull Runnable refreshControl) {
        this.addWidgetOption(tab, option, widget, refreshControl, NO_LAYOUT_ADJUSTMENTS);
    }

    /** Turns any widget into an option with layout adjustments, standard sizing and a reset button. */
    public void addWidgetOption(@NotNull OptionsTab tab, @NotNull ConfigValue<?> option, @NotNull AbstractWidget widget, @NotNull Runnable refreshControl, @NotNull Consumer<LayoutSettings> settings) {
        Button resetButton = this.buildResetButton(option, widget::getMessage, refreshControl);
        this.primaryControls.add(widget);
        this.optionControls.add(new OptionControl(() -> isOptionDefault(option), resetButton));
        tab.addChild(this.buildControlRowLayout(widget, resetButton), settings);
    }

    /** Adds a whole-number slider. The range must divide evenly by the step. */
    @NotNull
    public ConfigSlider<Integer> addIntegerSliderOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Integer> option, int minimum, int maximum, int step, @NotNull Function<Integer, Component> messageFactory, @NotNull String descriptionKey) {
        return this.addIntegerSliderOption(tab, option, minimum, maximum, step, messageFactory, descriptionKey, (slider, value) -> {
        });
    }

    /** Adds a whole-number slider and invokes a callback after a changed value is stored. */
    @NotNull
    public ConfigSlider<Integer> addIntegerSliderOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Integer> option, int minimum, int maximum, int step, @NotNull Function<Integer, Component> messageFactory, @NotNull String descriptionKey, @NotNull BiConsumer<ConfigSlider<Integer>, Integer> valueChanged) {
        return this.addSliderOption(tab, option, ConfigSlider.SliderRange.integers(minimum, maximum, step), messageFactory, descriptionKey, valueChanged);
    }

    /** Adds a whole-percentage slider with a standard {@code label: value%} message. */
    @NotNull
    public ConfigSlider<Integer> addPercentageSliderOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Integer> option, @NotNull String labelBaseKey, int minimumPercentage, int maximumPercentage) {
        return this.addPercentageSliderOption(tab, option, labelBaseKey, minimumPercentage, maximumPercentage, (slider, value) -> {
        });
    }

    /** Adds a whole-percentage slider and invokes a callback after a changed value is stored. */
    @NotNull
    public ConfigSlider<Integer> addPercentageSliderOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Integer> option, @NotNull String labelBaseKey, int minimumPercentage, int maximumPercentage, @NotNull BiConsumer<ConfigSlider<Integer>, Integer> valueChanged) {
        return this.addIntegerSliderOption(tab, option, minimumPercentage, maximumPercentage, 1, value -> Component.translatable(labelBaseKey, Component.translatable("persephone.config.percentage", value)), labelBaseKey + ".desc", valueChanged);
    }

    /** Adds a stepped float slider. The range must divide evenly by the step. */
    @NotNull
    public ConfigSlider<Float> addFloatSliderOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Float> option, float minimum, float maximum, float step, @NotNull Function<Float, Component> messageFactory, @NotNull String descriptionKey) {
        return this.addFloatSliderOption(tab, option, minimum, maximum, step, messageFactory, descriptionKey, (slider, value) -> {
        });
    }

    /** Adds a stepped float slider and invokes a callback after a changed value is stored. */
    @NotNull
    public ConfigSlider<Float> addFloatSliderOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Float> option, float minimum, float maximum, float step, @NotNull Function<Float, Component> messageFactory, @NotNull String descriptionKey, @NotNull BiConsumer<ConfigSlider<Float>, Float> valueChanged) {
        return this.addSliderOption(tab, option, ConfigSlider.SliderRange.floats(minimum, maximum, step), messageFactory, descriptionKey, valueChanged);
    }

    /** Adds a slider with a custom range, for all value types and scales, and invokes a callback after a changed value is stored. */
    @NotNull
    public <T> ConfigSlider<T> addSliderOption(@NotNull OptionsTab tab, @NotNull ConfigValue<T> option, @NotNull ConfigSlider.SliderRange<T> range, @NotNull Function<T, Component> messageFactory, @NotNull String descriptionKey, @NotNull BiConsumer<ConfigSlider<T>, T> valueChanged) {
        ConfigSlider<T> slider = new ConfigSlider<>(option, range, messageFactory, valueChanged, this::updateOptionResetButtons, this.getButtonWidth());
        slider.setTooltip(Tooltip.create(Component.translatable(descriptionKey)));
        this.addWidgetOption(tab, option, slider, slider::refreshFromOption);
        return slider;
    }

    /**
     * Adds a float input field. Valid values are stored as the user types, while incomplete or
     * invalid text stays editable without replacing the last valid value.
     */
    @NotNull
    public EditBox addFloatInputOption(@NotNull OptionsTab tab, @NotNull ConfigValue<Float> option, @NotNull String labelBaseKey) {
        return this.addInputOption(tab, option, Component.translatable(labelBaseKey), Tooltip.create(Component.translatable(labelBaseKey + ".desc")), value -> Float.toString(value), ConfigScreen::parseFloatInput, value -> {
        });
    }

    /**
     * Adds a generic validated input field. Returning {@link Optional#empty()} keeps the current config
     * value and marks the field invalid; returning a value stores it immediately.
     */
    @NotNull
    public <T> EditBox addInputOption(@NotNull OptionsTab tab, @NotNull ConfigValue<T> option, @NotNull Component label, @NotNull Tooltip tooltip, @NotNull Function<T, String> formatter, @NotNull Function<String, Optional<T>> parser) {
        return this.addInputOption(tab, option, label, tooltip, formatter, parser, value -> {
        });
    }

    /**
     * Adds a generic validated input field and invokes a callback after a changed value is stored.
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
        String initialText = Objects.requireNonNull(formatter.apply(option.getValue()));
        // Vanilla cuts off everything after 32 characters by default, and the first edit would then store the shortened text
        input.setMaxLength(Math.max(INPUT_MAX_LENGTH, initialText.length()));
        input.setValue(initialText);
        input.setTooltip(tooltip);
        input.setResponder(text -> {
            Optional<T> parsedValue = Objects.requireNonNull(parser.apply(text));
            input.setTextColor(parsedValue.isPresent() ? EditBox.DEFAULT_TEXT_COLOR : INVALID_INPUT_COLOR);
            parsedValue.ifPresent(value -> {
                if (!Objects.equals(option.getValue(), value)) {
                    option.setValue(value);
                    if (Objects.equals(option.getValue(), value)) {
                        valueChanged.accept(value);
                    } else {
                        // ConfigValue rolls back failed writes. Mirror that rollback so the field never claims an unsaved value.
                        input.setValue(Objects.requireNonNull(formatter.apply(option.getValue())));
                    }
                }
            });
            this.updateOptionResetButtons();
        });

        LinearLayout inputLayout = LinearLayout.horizontal().spacing(INPUT_GAP);
        inputLayout.addChild(labelWidget, settings -> settings.alignVerticallyMiddle());
        inputLayout.addChild(input);
        Button resetButton = this.buildResetButton(option, () -> label, () -> input.setValue(Objects.requireNonNull(formatter.apply(option.getValue()))));
        this.inputControls.add(new InputControl(labelWidget, input, labelWidget.getWidth()));
        this.optionControls.add(new OptionControl(() -> isInputDefault(option, input.getValue(), parser), resetButton));
        tab.addChild(this.buildControlRowLayout(inputLayout, resetButton));
        return input;
    }

    public void addKeybindOption(@NotNull OptionsTab tab, @NotNull KeybindSetting setting) {
        Button keybindButton = this.buildKeybindButton(setting);
        Button resetButton = this.buildKeybindResetButton(setting);
        this.keybindControls.add(new KeybindControl(setting, keybindButton, resetButton));
        tab.addChild(this.buildControlRowLayout(keybindButton, resetButton));
    }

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
     * Builds a cycling button. The value produced by {@code messageFactory} should preferably use
     * {@link #OPTION_VALUE_COLOR}, or {@link #DISABLED_OPTION_VALUE_COLOR} for a disabled-like state.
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

    @NotNull
    public Button buildResetButton(@NotNull ConfigValue<?> option, @NotNull Supplier<Component> optionName, @NotNull Runnable refreshControl) {
        return Button.builder(Component.translatable("controls.reset"), ignored -> {
            option.resetToDefault();
            refreshControl.run();
            this.updateOptionResetButtons();
        }).size(RESET_BUTTON_WIDTH, BUTTON_HEIGHT).createNarration(defaultNarrationSupplier -> Component.translatable("narrator.controls.reset", optionName.get())).build();
    }

    @NotNull
    public Component toggleMessage(@NotNull ConfigValue<Boolean> option, @NotNull String labelBaseKey) {
        boolean enabled = option.getValue();
        Component value = Component.translatable(enabled ? "persephone.config.toggle.enabled" : "persephone.config.toggle.disabled").withStyle(Style.EMPTY.withColor(enabled ? ChatFormatting.GREEN : ChatFormatting.RED));
        return Component.translatable(labelBaseKey, value);
    }

    public boolean isTabSelected(@Nullable OptionsTab tab) {
        return tab != null && this.tabManager.getCurrentTab() == tab;
    }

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
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (this.waitingForKeybind != null) {
            InputConstants.Key wheelKey = this.waitingForKeybind.getMouseWheelKey(deltaY);
            if (wheelKey != null && wheelKey != InputConstants.UNKNOWN) {
                Services.PLATFORM.setKeyMappingKey(this.waitingForKeybind.keyMapping(), wheelKey);
                this.afterKeybindChanged();
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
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

    public static int calculatePrimaryControlWidth(int rowWidth) {
        return rowWidth - RESET_BUTTON_WIDTH - CONTROL_GAP;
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

    public record KeybindSetting(@NotNull KeyMapping keyMapping, @NotNull String labelKey, @NotNull String descriptionKey, @Nullable DoubleFunction<InputConstants.Key> mouseWheelKeyFactory) {

        public KeybindSetting {
            Objects.requireNonNull(keyMapping);
            Objects.requireNonNull(labelKey);
            Objects.requireNonNull(descriptionKey);
        }

        public KeybindSetting(@NotNull KeyMapping keyMapping, @NotNull String labelKey, @NotNull String descriptionKey) {
            this(keyMapping, labelKey, descriptionKey, null);
        }

        /** The key for a scroll direction, or {@code null} if this keybind doesn't support the mouse wheel. */
        @Nullable
        public InputConstants.Key getMouseWheelKey(double deltaY) {
            return this.mouseWheelKeyFactory != null ? this.mouseWheelKeyFactory.apply(deltaY) : null;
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
