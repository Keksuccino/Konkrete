package de.keksuccino.persephone.debug.video;

import de.keksuccino.persephone.media.video.Demuxers;
import de.keksuccino.persephone.media.video.container.Attachment;
import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.Demuxer;
import de.keksuccino.persephone.media.video.container.FileByteSource;
import de.keksuccino.persephone.media.video.player.SubtitleFile;
import de.keksuccino.persephone.media.video.player.VideoPlayer;
import de.keksuccino.persephone.media.video.player.VideoScaling;
import de.keksuccino.persephone.threading.BackgroundTask;
import de.keksuccino.persephone.threading.ClientExecutor;
import de.keksuccino.persephone.web.WebUrls;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * The video of a {@link VideoDebugScreen} together with all settings of its player. The settings stay the same when another video gets opened. Only for the main thread.
 */
final class VideoDebugSession {

    /** Every change opens the subtitles again, so there is only one while somebody moves a slider or types. */
    private static final int OPTIONS_DELAY_TICKS = 6;

    final VideoEventLog events = new VideoEventLog();
    boolean looping = true;
    double speed = 1.0D;
    boolean preservingPitch;
    float volume = 1.0F;
    boolean muted;
    SoundSource soundSource = SoundSource.MASTER;
    boolean pausingWithGame;
    VideoScaling scaling = VideoScaling.FIT;
    float opacity = 1.0F;
    boolean subtitlesInTexture;
    double subtitleDelay;
    /** Changes in here need a call of {@link #changeSubtitleOptions()}. */
    SubtitleSettings subtitleSettings = new SubtitleSettings();
    /** The last text in the field for the URL of subtitles. */
    String subtitleUrl = "";
    private int optionsDelay;

    /** Opens the current video again, NULL if there is none. */
    @Nullable
    private Supplier<VideoPlayer> opener;
    @Nullable
    private VideoPlayer player;
    private Component name = Component.empty();
    /** What the player doesn't know. Only exists for local files, because it needs a second reader for the file. */
    @Nullable
    private FileDetails fileDetails;

    void openFile(@NotNull Path file) {
        this.open(Component.literal(getFileName(file)), () -> VideoPlayer.ofFile(file));
        VideoPlayer player = this.player;
        BackgroundTask.start("Persephone-VideoDebugDetails", () -> FileDetails.read(file)).whenCompleteAsync((details, failure) -> {
            // The player tells why the file can't get read
            if ((failure == null) && (this.player == player)) this.fileDetails = details;
        }, ClientExecutor.INSTANCE);
    }

    /**
     * Whole drives have no name, and users can drop them into the window too.
     */
    @NotNull
    static String getFileName(@NotNull Path file) {
        Path name = file.getFileName();
        return ((name != null) ? name : file).toString();
    }

    void openUrl(@NotNull URI url) {
        String fileName = WebUrls.getFileName(url);
        this.open(Component.literal((fileName != null) ? fileName : WebUrls.hideSecrets(url)), () -> VideoPlayer.ofUrl(url.toString()));
    }

    /**
     * Closes the current video and starts it again from the beginning, with everything that happens while a video gets opened.
     */
    void reopen() {
        FileDetails details = this.fileDetails;
        if (this.opener == null) return;
        this.open(this.name, this.opener);
        this.fileDetails = details;
    }

    private void open(@NotNull Component name, @NotNull Supplier<VideoPlayer> opener) {
        this.close();
        this.name = name;
        this.opener = opener;
        VideoPlayer player = opener.get();
        this.player = player;
        this.events.start(player);
        this.applySettings();
        this.optionsDelay = 0;
        player.setSubtitleOptions(this.subtitleSettings.toOptions());
        player.play();
    }

    void close() {
        if (this.player != null) this.player.close();
        this.player = null;
        this.opener = null;
        this.fileDetails = null;
        this.name = Component.empty();
    }

    /**
     * Has to get called after every change of a setting.
     */
    void applySettings() {
        VideoPlayer player = this.player;
        if (player == null) return;
        player.setLooping(this.looping);
        player.setSpeed(this.speed);
        player.setPreservingPitch(this.preservingPitch);
        player.setVolume(this.volume);
        player.setMuted(this.muted);
        player.setSoundSource(this.soundSource);
        player.setPausingWithGame(this.pausingWithGame);
        player.setSubtitlesInTexture(this.subtitlesInTexture);
        player.setSubtitleDelay(this.subtitleDelay);
    }

    void tick() {
        if ((this.optionsDelay > 0) && (--this.optionsDelay == 0) && (this.player != null)) this.player.setSubtitleOptions(this.subtitleSettings.toOptions());
    }

    void render(@NotNull GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        if (this.player != null) this.player.render(graphics, x, y, width, height, this.scaling, ARGB.white(this.opacity));
    }

    @Nullable
    VideoPlayer getPlayer() {
        return this.player;
    }

    @NotNull
    Component getName() {
        return this.name;
    }

    @Nullable
    FileDetails getFileDetails() {
        return this.fileDetails;
    }

    void changeSubtitleOptions() {
        this.optionsDelay = OPTIONS_DELAY_TICKS;
    }

    void setSubtitleFile(@NotNull SubtitleFile file) {
        if (this.player != null) this.player.setSubtitleFile(file);
    }

    /**
     * Adds a chapter at the current position to the ones that are there already.
     */
    void addChapter() {
        VideoPlayer player = this.player;
        if (player == null) return;
        List<Chapter> chapters = new ArrayList<>();
        for (Chapter chapter : player.getChapters()) {
            // Without its end, it goes until the new one if that starts in the middle of it
            chapters.add(new Chapter(0, 0, chapter.startNanos(), Chapter.UNKNOWN_END, chapter.type(), chapter.names()));
        }
        chapters.add(Chapter.of(player.getCurrentTime(), Component.translatable("persephone.video_player.chapter", chapters.size() + 1).getString()));
        player.setChapters(chapters);
    }

    /**
     * @param size Size of the file in bytes.
     * @param startOffsetNanos See {@link Demuxer#getStartOffsetNanos()}.
     */
    record FileDetails(long size, long startOffsetNanos, @NotNull List<Attachment> attachments) {

        @NotNull
        private static FileDetails read(@NotNull Path file) throws IOException {
            try (Demuxer demuxer = Demuxers.open(new FileByteSource(file))) {
                return new FileDetails(Files.size(file), demuxer.getStartOffsetNanos(), List.copyOf(demuxer.getAttachments()));
            }
        }

    }

}
