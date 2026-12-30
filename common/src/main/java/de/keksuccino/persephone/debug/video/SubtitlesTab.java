package de.keksuccino.persephone.debug.video;

import de.keksuccino.persephone.config.options.NumberRange;
import de.keksuccino.persephone.math.MathUtils;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.player.SubtitleFile;
import de.keksuccino.persephone.media.video.player.VideoPlayer;
import de.keksuccino.persephone.rendering.DrawableColor;
import de.keksuccino.persephone.web.WebUrls;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.net.URI;
import java.util.Arrays;
import java.util.Optional;
import java.util.function.IntConsumer;

/**
 * Which subtitles the video shows, and how they look.
 */
final class SubtitlesTab extends VideoDebugTab {

    private static final NumberRange<Double> DELAY_RANGE = new NumberRange<>(-10.0D, 10.0D, 0.1D);
    private static final NumberRange<Double> SIZE_RANGE = new NumberRange<>(8.0D, 160.0D, 1.0D);
    private static final NumberRange<Double> BORDER_RANGE = new NumberRange<>(0.0D, 10.0D, 0.25D);
    private static final NumberRange<Double> MARGIN_RANGE = new NumberRange<>(0.0D, 300.0D, 1.0D);

    private final Runnable openFile;
    @Nullable
    private CycleButton<Optional<TrackInfo>> trackButton;
    @Nullable
    private Button urlButton;
    @Nullable
    private MultiLineTextWidget fileText;

    /**
     * @param openFile Lets the user choose a file with subtitles.
     */
    SubtitlesTab(@NotNull VideoDebugSession session, int width, @NotNull Runnable openFile) {
        super("subtitles", session, width);
        this.openFile = openFile;
    }

    @Override
    protected void build() {
        VideoPlayer player = this.session.getPlayer();
        this.trackButton = null;
        this.urlButton = null;
        this.fileText = null;
        if (player != null) {
            this.trackButton = this.addTrackChoice("subtitles.track", TrackType.SUBTITLES, player, player.getSubtitleTrack(), player::setSubtitleTrack);
            this.addField("subtitles.url", this.session.subtitleUrl, this::changeUrl);
            this.urlButton = this.createButton("open_url", this::openUrl);
            this.addRow(this.createButton("open_file", this.openFile), this.urlButton);
            this.changeUrl(this.session.subtitleUrl);
            this.fileText = this.addText(this.createFileText(player));
            if (player.getSubtitleProblem() != null) this.addText(player.getSubtitleProblem().copy().withColor(VideoDebugScreen.ERROR_COLOR));
        }
        this.addSlider("subtitles.delay", DELAY_RANGE, this.session.subtitleDelay, value -> Component.literal(MathUtils.formatDecimal(value, 1) + " s"), value -> {
            this.session.subtitleDelay = value;
            this.session.applySettings();
        });
        this.addToggle("subtitles.in_texture", this.session.subtitlesInTexture, value -> {
            this.session.subtitlesInTexture = value;
            this.session.applySettings();
        });
        this.addStyle(this.session.subtitleSettings);
    }

    private void addStyle(@NotNull SubtitleSettings settings) {
        this.addToggle("subtitles.only_forced", settings.onlyForced, value -> this.change(() -> settings.onlyForced = value));
        this.addToggle("subtitles.system_fonts", settings.systemFonts, value -> this.change(() -> settings.systemFonts = value));
        this.addText(Component.translatable(KEY + "subtitles.look"));
        this.addToggle("subtitles.style_for_webvtt", settings.styleForWebVtt, value -> this.change(() -> settings.styleForWebVtt = value));
        this.addField("subtitles.font", settings.font, text -> {
            if (text.isBlank()) return false;
            this.change(() -> settings.font = text);
            return true;
        });
        this.addSlider("subtitles.size", SIZE_RANGE, settings.size, SubtitlesTab::formatNumber, value -> this.change(() -> settings.size = (float) value));
        this.addToggle("subtitles.bold", settings.bold, value -> this.change(() -> settings.bold = value));
        this.addColor("subtitles.color", settings.color, color -> settings.color = color);
        this.addColor("subtitles.border_color", settings.borderColor, color -> settings.borderColor = color);
        this.addSlider("subtitles.border", BORDER_RANGE, settings.border, SubtitlesTab::formatNumber, value -> this.change(() -> settings.border = (float) value));
        this.addColor("subtitles.shadow_color", settings.shadowColor, color -> settings.shadowColor = color);
        this.addSlider("subtitles.shadow", BORDER_RANGE, settings.shadow, SubtitlesTab::formatNumber, value -> this.change(() -> settings.shadow = (float) value));
        this.addSlider("subtitles.margin", MARGIN_RANGE, settings.margin, SubtitlesTab::formatNumber, value -> this.change(() -> settings.margin = (int) Math.round(value)));
        this.addRow(this.createButton("subtitles.reset", () -> this.change(() -> this.session.subtitleSettings = new SubtitleSettings())));
    }

    private void addColor(@NotNull String name, int color, @NotNull IntConsumer changed) {
        this.addField(name, DrawableColor.of(color).toHex(), text -> {
            DrawableColor newColor = DrawableColor.parse(text);
            if (newColor == null) return false;
            this.change(() -> changed.accept(newColor.argb()));
            return true;
        }).setTooltip(createTooltip("subtitles.color"));
    }

    private void change(@NotNull Runnable change) {
        change.run();
        this.session.changeSubtitleOptions();
    }

    @NotNull
    private static Component formatNumber(double value) {
        return Component.literal(MathUtils.formatDecimal(value, 2));
    }

    private boolean changeUrl(@NotNull String text) {
        this.session.subtitleUrl = text;
        boolean valid = WebUrls.parseUserInput(text) != null;
        if (this.urlButton != null) this.urlButton.active = valid;
        return valid || text.isEmpty();
    }

    private void openUrl() {
        URI url = WebUrls.parseUserInput(this.session.subtitleUrl);
        if (url != null) this.session.setSubtitleFile(SubtitleFile.ofUrl(url.toString()));
    }

    @NotNull
    private Component createFileText(@NotNull VideoPlayer player) {
        SubtitleFile file = player.getSubtitleFile();
        return VideoTexts.line("subtitle_file", (file != null) ? Component.literal(file.getName()) : Component.translatable(KEY + "info.none"));
    }

    @Override
    @NotNull
    protected Object getContentKey() {
        VideoPlayer player = this.session.getPlayer();
        return (player != null) ? Arrays.asList(this.session.subtitleSettings, player, player.isLoaded(), player.getSubtitleProblem()) : this.session.subtitleSettings;
    }

    @Override
    protected void update() {
        VideoPlayer player = this.session.getPlayer();
        if ((player == null) || (this.trackButton == null) || (this.fileText == null)) return;
        updateChoice(this.trackButton, player.getSubtitleTrack());
        Component text = this.createFileText(player);
        if (text.equals(this.fileText.getMessage())) return;
        this.fileText.setMessage(text);
        this.arrange();
    }

}
