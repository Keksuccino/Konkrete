package de.keksuccino.persephone.debug.video;

import de.keksuccino.persephone.file.NativeFileDialog;
import de.keksuccino.persephone.file.PathUtils;
import de.keksuccino.persephone.file.type.FileTypeGroup;
import de.keksuccino.persephone.file.type.FileTypes;
import de.keksuccino.persephone.media.video.player.SubtitleFile;
import de.keksuccino.persephone.media.video.player.VideoPlayer;
import de.keksuccino.persephone.web.WebUrls;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.tabs.MenuTabBar;
import net.minecraft.client.gui.components.tabs.TabManager;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Plays videos from local files and from the web, shows everything that a {@link VideoPlayer} knows about them, and lets the user change all of its settings.
 */
public final class VideoDebugScreen extends Screen {

    static final int ERROR_COLOR = 0xFFFF5555;
    /** Long enough for all URLs, also the ones with a login. */
    static final int MAX_TEXT_LENGTH = 8192;
    private static final String KEY = VideoDebugTab.KEY;
    private static final int GAP = 4;
    private static final int ROW_HEIGHT = Button.DEFAULT_HEIGHT + GAP;
    /** The seek bar, the controls, and the row for opening videos. */
    private static final int ROWS = 3;
    private static final int MIN_TAB_WIDTH = 140;
    private static final int MAX_TAB_WIDTH = 230;
    private static final int VIDEO_BACKGROUND = 0xFF000000;
    private static final double SKIP_SECONDS = 10.0D;
    private static final Set<String> SUBTITLE_EXTENSIONS = Set.of("srt", "ass", "ssa", "vtt", "sup");
    /** What the user typed the last time, so testing the same video again doesn't need the URL again. */
    private static String lastUrl = "";

    @Nullable
    private final Screen parent;
    private final VideoDebugSession session = new VideoDebugSession();
    private int selectedTab;
    /** If there is nothing else on the screen than the video. */
    private boolean onlyVideo;
    private boolean fileDialogOpen;
    private ScreenRectangle videoArea = ScreenRectangle.empty();

    // All of these are NULL while there is only the video
    @Nullable
    private TabManager tabManager;
    @Nullable
    private MenuTabBar tabBar;
    @Nullable
    private MultiLineTextWidget message;
    @Nullable
    private Button playButton;
    @Nullable
    private EditBox urlField;
    @Nullable
    private Button openUrlButton;
    /** The buttons that need a video. */
    private List<Button> controls = List.of();

    public VideoDebugScreen(@Nullable Screen parent) {
        super(Component.translatable("persephone.debug.video"));
        this.parent = parent;
    }

    // -------- Widgets --------

    @Override
    protected void init() {
        this.tabManager = null;
        this.tabBar = null;
        this.message = null;
        this.playButton = null;
        this.urlField = null;
        this.openUrlButton = null;
        this.controls = List.of();
        if (this.onlyVideo) {
            this.videoArea = new ScreenRectangle(0, 0, this.width, this.height);
            return;
        }
        int tabWidth = Math.clamp((this.width * 2) / 5, MIN_TAB_WIDTH, MAX_TAB_WIDTH);
        int rowsY = this.height - (ROWS * ROW_HEIGHT);
        this.addTabs(tabWidth, rowsY);
        int top = this.tabBar.getRectangle().bottom() + GAP;
        this.videoArea = new ScreenRectangle(GAP, top, this.width - tabWidth - (3 * GAP), rowsY - GAP - top);
        this.message = this.addRenderableWidget(new MultiLineTextWidget(CommonComponents.EMPTY, this.font).setMaxWidth(this.videoArea.width() - (2 * GAP)).setCentered(true));
        this.addRenderableWidget(new SeekSlider(GAP, rowsY, this.width - (2 * GAP), this.session));
        this.addControls(rowsY + ROW_HEIGHT);
        this.addOpenRow(rowsY + (2 * ROW_HEIGHT));
        this.updateWidgets();
    }

    private void addTabs(int tabWidth, int bottom) {
        List<VideoDebugTab> tabs = List.of(new PlaybackTab(this.session, tabWidth, () -> this.setOnlyVideo(true)), new SubtitlesTab(this.session, tabWidth, this::chooseSubtitles), new ChaptersTab(this.session, tabWidth), new InfoTab(this.session, tabWidth), new EventsTab(this.session, tabWidth));
        this.tabManager = new TabManager(this::addRenderableWidget, this::removeWidget, tab -> this.selectedTab = tabs.indexOf(tab), tab -> {});
        MenuTabBar.Builder builder = MenuTabBar.builder(this.tabManager, this.width);
        tabs.forEach(tab -> builder.addTab(tab.getTitle(), tab));
        this.tabBar = this.addRenderableWidget(builder.build());
        this.tabBar.arrangeElements(this.width);
        int top = this.tabBar.getRectangle().bottom() + GAP;
        this.tabManager.setTabArea(new ScreenRectangle(this.width - GAP - tabWidth, top, tabWidth, bottom - GAP - top));
        this.tabBar.selectTab(this.selectedTab, false);
    }

    private void addControls(int y) {
        this.playButton = this.createControl("play", VideoPlayer::togglePause);
        this.controls = List.of(this.playButton, this.createControl("stop", VideoPlayer::stop), this.createControl("back", player -> player.seekBy(-SKIP_SECONDS)), this.createControl("forward", player -> player.seekBy(SKIP_SECONDS)), this.createControl("next_picture", VideoPlayer::stepForward));
        this.addRow(y, VideoDebugTab.createRow(this.width - (2 * GAP), this.controls));
    }

    @NotNull
    private Button createControl(@NotNull String name, @NotNull Consumer<VideoPlayer> action) {
        return Button.builder(Component.translatable(KEY + "controls." + name), button -> {
            if (this.session.getPlayer() != null) action.accept(this.session.getPlayer());
        }).build();
    }

    private void addOpenRow(int y) {
        int buttonWidth = Math.min(100, (this.width - (5 * GAP)) / 5);
        LinearLayout row = LinearLayout.horizontal().spacing(GAP);
        row.addChild(Button.builder(Component.translatable(KEY + "open_file"), button -> this.chooseVideo()).width(buttonWidth).tooltip(Tooltip.create(Component.translatable(KEY + "open_file.desc"))).build());
        this.urlField = row.addChild(new EditBox(this.font, this.width - (3 * buttonWidth) - (5 * GAP), Button.DEFAULT_HEIGHT, Component.translatable(KEY + "url")));
        this.urlField.setMaxLength(MAX_TEXT_LENGTH);
        this.urlField.setHint(Component.translatable(KEY + "url"));
        this.urlField.setValue(lastUrl);
        this.urlField.setResponder(text -> lastUrl = text);
        this.openUrlButton = row.addChild(Button.builder(Component.translatable(KEY + "open_url"), button -> this.openUrl()).width(buttonWidth).build());
        row.addChild(Button.builder(CommonComponents.GUI_DONE, button -> this.onClose()).width(buttonWidth).build());
        this.addRow(y, row);
    }

    private void addRow(int y, @NotNull LinearLayout row) {
        row.setPosition(GAP, y);
        row.arrangeElements();
        row.visitWidgets(this::addRenderableWidget);
    }

    /**
     * Everything here depends on the video, which changes on its own.
     */
    private void updateWidgets() {
        VideoPlayer player = this.session.getPlayer();
        for (Button control : this.controls) control.active = player != null;
        if (this.playButton != null) this.playButton.setMessage(Component.translatable(KEY + "controls." + (((player != null) && player.isPlaying()) ? "pause" : "play")));
        if (this.openUrlButton != null) this.openUrlButton.active = WebUrls.parseUserInput(lastUrl) != null;
        if (this.message == null) return;
        Component error = (player != null) ? player.getErrorMessage() : null;
        this.message.setMessage((player == null) ? Component.translatable(KEY + "drop_here") : ((error != null) ? error.copy().withColor(ERROR_COLOR) : CommonComponents.EMPTY));
        this.message.setPosition(this.videoArea.left() + ((this.videoArea.width() - this.message.getWidth()) / 2), this.videoArea.top() + ((this.videoArea.height() - this.message.getHeight()) / 2));
    }

    // -------- Opening Files and URLs --------

    private void chooseVideo() {
        this.showFileDialog(NativeFileDialog.openFile().title(Component.translatable(KEY + "choose_video")).filter(FileTypeGroup.of(FileTypeGroup.VIDEOS.getDisplayName(), FileTypes.MP4, FileTypes.WEBM, FileTypes.MKV)), this.session::openFile);
    }

    private void chooseSubtitles() {
        this.showFileDialog(NativeFileDialog.openFile().title(Component.translatable(KEY + "choose_subtitles")).filter(Component.translatable(KEY + "tab.subtitles"), SUBTITLE_EXTENSIONS.toArray(String[]::new)), file -> this.session.setSubtitleFile(SubtitleFile.ofFile(file)));
    }

    private void showFileDialog(@NotNull NativeFileDialog dialog, @NotNull Consumer<Path> listener) {
        if (this.fileDialogOpen) return;
        this.fileDialogOpen = true;
        dialog.allFilesFilter().show(result -> {
            this.fileDialogOpen = false;
            // The user can leave the screen while the dialog is still open. A video that starts then would never stop
            if ((result.file() != null) && (this.minecraft.gui.screen() == this)) listener.accept(result.file());
        });
    }

    private void openUrl() {
        URI url = WebUrls.parseUserInput(lastUrl);
        if (url != null) this.session.openUrl(url);
    }

    @Override
    public void onFilesDrop(@NotNull List<Path> files) {
        if (files.isEmpty()) return;
        Path file = files.getFirst();
        boolean subtitles = SUBTITLE_EXTENSIONS.contains(PathUtils.getExtension(VideoDebugSession.getFileName(file)).toLowerCase(Locale.ROOT));
        if (!subtitles) {
            this.session.openFile(file);
        } else if (this.session.getPlayer() != null) {
            this.session.setSubtitleFile(SubtitleFile.ofFile(file));
        }
    }

    // -------- Screen --------

    private void setOnlyVideo(boolean onlyVideo) {
        this.onlyVideo = onlyVideo;
        this.rebuildWidgets();
    }

    @Override
    public void tick() {
        this.session.tick();
        // The music of the title screen would start again after a while
        if (this.session.getPlayer() != null) this.minecraft.getMusicManager().stopPlaying();
        if ((this.tabManager != null) && (this.tabManager.getCurrentTab() instanceof VideoDebugTab tab)) tab.tick();
    }

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor graphics) {
        this.updateWidgets();
        graphics.fill(this.videoArea.left(), this.videoArea.top(), this.videoArea.right(), this.videoArea.bottom(), VIDEO_BACKGROUND);
        this.session.render(graphics, this.videoArea.left(), this.videoArea.top(), this.videoArea.width(), this.videoArea.height());
        super.extractRenderState(graphics);
    }

    @Override
    public boolean mouseClicked(@NotNull MouseButtonEvent event, boolean doubleClick) {
        if (!this.onlyVideo) return super.mouseClicked(event, doubleClick);
        this.setOnlyVideo(false);
        return true;
    }

    @Override
    public boolean keyPressed(@NotNull KeyEvent event) {
        if ((this.urlField != null) && this.urlField.isFocused() && event.isConfirmation()) {
            this.openUrl();
            return true;
        }
        return ((this.tabBar != null) && this.tabBar.keyPressed(event)) || super.keyPressed(event);
    }

    @Override
    public void onClose() {
        if (this.onlyVideo) {
            this.setOnlyVideo(false);
        } else {
            this.minecraft.gui.setScreen(this.parent);
        }
    }

    @Override
    public void removed() {
        this.session.close();
    }

}
