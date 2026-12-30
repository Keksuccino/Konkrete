package de.keksuccino.persephone.debug.video;

import de.keksuccino.persephone.config.options.NumberRange;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.player.TrackNames;
import de.keksuccino.persephone.media.video.player.VideoPlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.ScrollableLayout;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.tabs.Tab;
import net.minecraft.client.gui.layouts.Layout;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.Function;

/**
 * One tab of the {@link VideoDebugScreen}: a scrollable list of normal widgets. All translation keys start with {@code persephone.debug.video.}, and tooltips have the key of their widget with
 * {@code .desc} at the end. Only widgets that need an explanation have one.
 */
abstract class VideoDebugTab implements Tab {

    static final String KEY = "persephone.debug.video.";
    private static final int GAP = 4;
    private static final int LABEL_WIDTH_PERCENT = 45;
    private static final int SCROLL_RATE = 16;
    private static final int TEXT_LINE_HEIGHT = 9;

    protected final Minecraft minecraft = Minecraft.getInstance();
    protected final VideoDebugSession session;
    /** The width of all rows. */
    protected final int width;
    private final Component title;
    private final LinearLayout rows = LinearLayout.vertical().spacing(GAP);
    private final ScrollableLayout layout = new ScrollableLayout(this.minecraft, this.rows, 0, AbstractScrollArea.defaultSettings(SCROLL_RATE), GAP, ScrollableLayout.ReserveStrategy.RIGHT, null);
    @Nullable
    private ScreenRectangle area;
    /** What {@link #getContentKey()} returned when the rows got built. */
    @Nullable
    private Object builtKey;

    /**
     * @param width The space for the tab, together with its scroll bar.
     */
    VideoDebugTab(@NotNull String name, @NotNull VideoDebugSession session, int width) {
        this.title = Component.translatable(KEY + "tab." + name);
        this.session = session;
        this.width = width - GAP - AbstractScrollArea.SCROLLBAR_WIDTH;
    }

    /**
     * Adds all rows.
     */
    protected abstract void build();

    /**
     * Everything that decides which rows there are. When it changes, the rows get built again, so it must not have values that the user changes in this tab.
     */
    @NotNull
    protected abstract Object getContentKey();

    /**
     * Shows values that change on their own. Gets called in every tick while the tab is open.
     */
    protected void update() {
    }

    void tick() {
        Object key = this.getContentKey();
        if (!key.equals(this.builtKey)) {
            this.rebuild(key);
            this.arrange();
        }
        this.update();
    }

    private void rebuild(@NotNull Object key) {
        this.builtKey = key;
        this.rows.removeChildren();
        this.build();
    }

    /**
     * Has to get called when a row got higher or lower.
     */
    protected void arrange() {
        this.layout.arrangeElements();
        if (this.area == null) return;
        this.layout.setMaxHeight(this.area.height());
        this.layout.setX(this.area.left());
        // Not only when it changes, because the rows also move with it
        this.layout.setY(this.area.top());
    }

    @NotNull
    Component getTitle() {
        return this.title;
    }

    @Override
    public void visitChildren(@NotNull Consumer<AbstractWidget> childrenConsumer) {
        if (this.builtKey == null) this.rebuild(this.getContentKey());
        this.layout.arrangeElements();
        this.layout.visitWidgets(childrenConsumer);
    }

    @Override
    public void doLayout(@NotNull ScreenRectangle area) {
        this.area = area;
        this.arrange();
    }

    @Override
    @NotNull
    public Layout getLayout() {
        return this.layout;
    }

    // -------- Rows --------

    /**
     * Puts widgets with the same width next to each other.
     */
    @NotNull
    static LinearLayout createRow(int width, @NotNull List<? extends AbstractWidget> widgets) {
        LinearLayout row = LinearLayout.horizontal().spacing(GAP);
        int left = width;
        for (int i = 0; i < widgets.size(); i++) {
            int widgetWidth = (left - ((widgets.size() - i - 1) * GAP)) / (widgets.size() - i);
            widgets.get(i).setWidth(widgetWidth);
            row.addChild(widgets.get(i));
            left -= widgetWidth + GAP;
        }
        return row;
    }

    protected void addRow(@NotNull AbstractWidget @NotNull ... widgets) {
        this.rows.addChild(createRow(this.width, List.of(widgets)));
    }

    @NotNull
    protected Button createButton(@NotNull String name, @NotNull Runnable action) {
        return Button.builder(Component.translatable(KEY + name), button -> action.run()).tooltip(createTooltip(name)).build();
    }

    protected void addToggle(@NotNull String name, boolean value, @NotNull Consumer<Boolean> changed) {
        this.addRow(CycleButton.onOffBuilder(value).withTooltip(ignored -> createTooltip(name)).create(Component.translatable(KEY + name), (button, newValue) -> changed.accept(newValue)));
    }

    @NotNull
    protected <T> CycleButton<T> addChoice(@NotNull String name, @NotNull List<T> values, @NotNull T value, @NotNull Function<T, Component> valueName, @NotNull Consumer<T> changed) {
        CycleButton<T> button = CycleButton.builder(valueName, value).withValues(values).withTooltip(ignored -> createTooltip(name)).create(Component.translatable(KEY + name), (ignored, newValue) -> changed.accept(newValue));
        this.addRow(button);
        return button;
    }

    /**
     * Lets the user choose between all tracks of a type that can get played, and none.
     *
     * @return For {@link #updateChoice(CycleButton, TrackInfo)}.
     */
    @NotNull
    protected CycleButton<Optional<TrackInfo>> addTrackChoice(@NotNull String name, @NotNull TrackType type, @NotNull VideoPlayer player, @Nullable TrackInfo selected, @NotNull Consumer<TrackInfo> changed) {
        List<Optional<TrackInfo>> tracks = new ArrayList<>();
        tracks.add(Optional.empty());
        player.getTracks(type).stream().filter(TrackInfo::isPlayable).map(Optional::of).forEach(tracks::add);
        Optional<TrackInfo> value = Optional.ofNullable(selected);
        return this.addChoice(name, tracks, tracks.contains(value) ? value : Optional.empty(), track -> track.map(TrackNames::get).orElse(CommonComponents.OPTION_OFF), track -> changed.accept(track.orElse(null)));
    }

    /**
     * Shows the track that really gets used. The player can also change it on its own, for example because it's broken.
     */
    protected static void updateChoice(@NotNull CycleButton<Optional<TrackInfo>> button, @Nullable TrackInfo track) {
        Optional<TrackInfo> value = Optional.ofNullable(track);
        if (!button.getValue().equals(value)) button.setValue(value);
    }

    /**
     * @param valueText Turns the value into the text behind the label.
     */
    protected void addSlider(@NotNull String name, @NotNull NumberRange<Double> range, double value, @NotNull DoubleFunction<Component> valueText, @NotNull DoubleConsumer changed) {
        DebugSlider slider = new DebugSlider(this.width, range, value, newValue -> Component.translatable("options.generic_value", Component.translatable(KEY + name), valueText.apply(newValue)), changed);
        slider.setTooltip(createTooltip(name));
        this.addRow(slider);
    }

    /**
     * Adds a text field with its label in front of it.
     *
     * @param changed Gets called with every change, and returns if the text is valid. Otherwise, it turns red.
     */
    @NotNull
    protected EditBox addField(@NotNull String name, @NotNull String value, @NotNull Function<String, Boolean> changed) {
        Component label = Component.translatable(KEY + name);
        int labelWidth = (this.width * LABEL_WIDTH_PERCENT) / 100;
        StringWidget labelWidget = new StringWidget(labelWidth, Button.DEFAULT_HEIGHT, label, this.minecraft.font).setMaxWidth(labelWidth, StringWidget.TextOverflow.SCROLLING);
        EditBox field = new EditBox(this.minecraft.font, this.width - labelWidth - GAP, Button.DEFAULT_HEIGHT, label);
        field.setMaxLength(VideoDebugScreen.MAX_TEXT_LENGTH);
        field.setValue(value);
        field.moveCursorToStart(false);
        field.setTooltip(createTooltip(name));
        field.setResponder(text -> field.setTextColor(changed.apply(text) ? EditBox.DEFAULT_TEXT_COLOR : VideoDebugScreen.ERROR_COLOR));
        LinearLayout row = LinearLayout.horizontal().spacing(GAP);
        // The width of the text can be smaller than the space for it
        row.addChild(labelWidget, settings -> settings.paddingRight(labelWidth - labelWidget.getWidth()));
        row.addChild(field);
        this.rows.addChild(row);
        return field;
    }

    @NotNull
    protected MultiLineTextWidget addText(@NotNull Component text) {
        MultiLineTextWidget widget = new MultiLineTextWidget(text, this.minecraft.font).setMaxWidth(this.width);
        this.rows.addChild(widget);
        return widget;
    }

    @Nullable
    protected static Tooltip createTooltip(@NotNull String name) {
        String key = KEY + name + ".desc";
        return Language.getInstance().has(key) ? Tooltip.create(Component.translatable(key)) : null;
    }

    /**
     * Puts one line below the other.
     */
    @NotNull
    protected static Component joinLines(@NotNull List<Component> lines) {
        return CommonComponents.joinLines(lines);
    }

}
