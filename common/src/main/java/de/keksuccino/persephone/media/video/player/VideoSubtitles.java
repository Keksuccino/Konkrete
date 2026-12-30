package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleOptions;
import de.keksuccino.persephone.media.subtitle.SubtitleRenderers;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.decoder.YuvMatrix;
import de.keksuccino.persephone.media.video.player.PlaybackEngine.ShownPicture;
import de.keksuccino.persephone.media.video.player.SubtitleWorker.Opener;
import de.keksuccino.persephone.rendering.transform.GuiTransform;
import de.keksuccino.persephone.threading.DaemonThreads;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Objects;

/**
 * The subtitles of a {@link VideoPlayer}: which ones got chosen, how large they get drawn, and everything that is needed to show them. Costs nothing as long as nobody chooses any.<br>
 * Must never have a reference to the player. The thread that draws the subtitles keeps this object alive, so a player that nobody closed could never get garbage collected then, and its threads, its
 * file and its sound would stay forever.
 */
final class VideoSubtitles {

    private static final Logger LOGGER = LogManager.getLogger();

    private final MediaSource source;
    private final PlaybackEngine engine;
    private final String videoName;
    private final SubtitleTexture texture;
    private final SubtitleWorker worker;

    private final Object lock = new Object();
    // Guarded by the lock
    @Nullable
    private TrackInfo track;
    @Nullable
    private SubtitleFile file;
    private SubtitleOptions options = SubtitleOptions.DEFAULT;
    /** In microseconds. */
    private long delay;
    /** If the worker doesn't know about the last change yet. */
    private boolean changed;
    /** If the last change was another track or file, so the old subtitles have to disappear. */
    private boolean replaced;
    /** Opens the track or file with the options. NULL if there is none, or if one of them changed and the worker didn't get it yet. */
    @Nullable
    private Opener opener;
    @Nullable
    private Exception problem;
    private boolean closed;

    /** If anybody ever chose subtitles, so the thread of the worker exists. */
    private volatile boolean used;
    private volatile boolean inVideo;
    /** The largest area that the subtitles got drawn to since the last frame. Only for the render thread. */
    @Nullable
    private SubtitleCanvas requestedCanvas;

    VideoSubtitles(@NotNull MediaSource source, @NotNull PlaybackEngine engine, @NotNull String videoName, @NotNull String textureLabel) {
        this.source = source;
        this.engine = engine;
        this.videoName = videoName;
        this.texture = new SubtitleTexture(textureLabel);
        this.worker = new SubtitleWorker(this.texture, this::onProblem, source::wakeWaitingReaders, System::nanoTime);
    }

    // -------- Any thread --------

    /**
     * @param track NULL for no subtitles.
     */
    void setTrack(@Nullable TrackInfo track) {
        MediaInfo info = this.engine.info;
        if ((track != null) && (info != null) && !info.canPlay(track)) throw new IllegalArgumentException("The video has no subtitle track like this that can get shown");
        this.choose(track, null);
    }

    @Nullable
    TrackInfo getTrack() {
        synchronized (this.lock) {
            return this.track;
        }
    }

    /**
     * @param file NULL for no subtitles.
     */
    void setFile(@Nullable SubtitleFile file) {
        this.choose(null, file);
    }

    private void choose(@Nullable TrackInfo track, @Nullable SubtitleFile file) {
        synchronized (this.lock) {
            if (this.closed) return;
            this.problem = null;
            if (Objects.equals(track, this.track) && (file == this.file)) return;
            this.track = track;
            this.file = file;
            this.opener = null;
            this.changed = true;
            this.replaced = true;
            if (this.used || ((track == null) && (file == null))) return;
            this.used = true;
            DaemonThreads.start("Persephone-VideoSubtitles", this.worker::run);
        }
    }

    @Nullable
    SubtitleFile getFile() {
        synchronized (this.lock) {
            return this.file;
        }
    }

    void setOptions(@NotNull SubtitleOptions options) {
        synchronized (this.lock) {
            if (options.equals(this.options)) return;
            this.options = options;
            this.opener = null;
            this.changed = true;
        }
    }

    @NotNull
    SubtitleOptions getOptions() {
        synchronized (this.lock) {
            return this.options;
        }
    }

    /**
     * @param delay In microseconds.
     */
    void setDelay(long delay) {
        synchronized (this.lock) {
            if (delay == this.delay) return;
            this.delay = delay;
            this.changed = true;
        }
    }

    long getDelay() {
        synchronized (this.lock) {
            return this.delay;
        }
    }

    /**
     * If the subtitles get drawn into the texture of the video.
     */
    void setInVideo(boolean inVideo) {
        this.inVideo = inVideo;
    }

    boolean isInVideo() {
        return this.inVideo;
    }

    @Nullable
    Exception getProblem() {
        synchronized (this.lock) {
            return this.problem;
        }
    }

    private void onProblem(@NotNull Opener opener, @NotNull Exception problem) {
        synchronized (this.lock) {
            // If the video itself failed, its source is closed, so it's no problem of the subtitles
            if (this.closed || (opener != this.opener) || (this.engine.getError() != null)) return;
            this.remove(problem);
        }
    }

    /** Needs the lock. */
    private void remove(@NotNull Exception problem) {
        LOGGER.error("[PERSEPHONE] The subtitles of a video can't get shown: {}, {}", this.videoName, (this.file != null) ? this.file : this.track, problem);
        this.track = null;
        this.file = null;
        this.opener = null;
        this.problem = problem;
    }

    /**
     * Works on any thread. Closing it again does nothing.
     */
    void close() {
        synchronized (this.lock) {
            if (this.closed) return;
            this.closed = true;
            // The worker notices it a bit later if it's busy, for example with a slow download
            this.worker.close();
            this.texture.close();
        }
    }

    // -------- Render thread --------

    /**
     * Shows the subtitles that belong to the picture on screen, and asks for the next ones. Has to get called right after the picture of the frame got uploaded.
     */
    void update(@NotNull VideoTexture videoTexture) {
        if (!this.used) return;
        try {
            this.showNext(videoTexture);
        } catch (RuntimeException ex) {
            // For example, the GPU has no memory left for the texture. That's no reason to stop the video
            synchronized (this.lock) {
                this.remove(ex);
                this.changed = true;
            }
        }
    }

    private void showNext(@NotNull VideoTexture videoTexture) {
        this.applyChanges();
        List<SubtitleMoment> moments = this.engine.getSubtitleMoments();
        if (moments.isEmpty()) return;
        boolean updated = this.texture.update(moments.get(0));
        boolean inVideo = this.inVideo;
        videoTexture.drawSubtitles(inVideo ? this.texture : null, updated);
        SubtitleCanvas canvas = inVideo ? this.createVideoCanvas() : this.requestedCanvas;
        this.requestedCanvas = null;
        if (canvas != null) this.worker.request(moments, canvas, this.engine.isRunning());
    }

    private void applyChanges() {
        synchronized (this.lock) {
            MediaInfo info = this.engine.info;
            if (!this.changed || (info == null) || this.closed) return;
            this.changed = false;
            if ((this.track != null) && !info.canPlay(this.track)) {
                LOGGER.warn("[PERSEPHONE] Somebody chose subtitles that a video doesn't have: {}, {}", this.videoName, this.track);
                this.track = null;
            }
            if (this.opener == null) this.opener = this.createOpener();
            // Tracks inside of the video have its times already
            this.worker.show(this.opener, ((this.file != null) ? info.startOffset() : 0L) - this.delay, this.replaced);
            this.replaced = false;
        }
    }

    /** Needs the lock. */
    @Nullable
    private Opener createOpener() {
        TrackInfo track = this.track;
        SubtitleFile file = this.file;
        SubtitleOptions options = this.options;
        if (track != null) return cancelled -> this.source.openSubtitles(track, options, cancelled);
        if (file != null) return cancelled -> new FileSubtitleReader(SubtitleRenderers.open(file.open(cancelled), options));
        return null;
    }

    @Nullable
    private SubtitleCanvas createVideoCanvas() {
        ShownPicture picture = this.engine.getShownPicture();
        return (picture != null) ? new SubtitleCanvas(picture.width(), picture.height(), 0, 0, picture.width(), picture.height(), picture.width(), picture.height(), isBt709(picture)) : null;
    }

    private static boolean isBt709(@NotNull ShownPicture picture) {
        return YuvMatrix.isLimitedBt709(picture.colors(), picture.width(), picture.height());
    }

    /**
     * Draws the subtitles above the video, exactly in the size they have on the screen.
     *
     * @param x The visible area, in GUI units.
     * @param videoWidth Size of the complete video in GUI units. Its center is the center of the visible area.
     * @param color Gets multiplied with the subtitles, ARGB.
     */
    void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, float videoWidth, float videoHeight, int color) {
        ShownPicture picture = this.engine.getShownPicture();
        if (!this.used || this.inVideo || (picture == null)) return;
        GuiTransform transform = GuiTransform.of(graphics);
        float scale = transform.pixelScale();
        if (!Float.isFinite(scale) || (scale <= 0.0F)) return;
        SubtitleArea area = new SubtitleArea(x, y, width, height);
        // Rotated videos can't fit to the pixels of the screen, so their subtitles are a bit blurry
        boolean upright = (transform.m01() == 0.0F) && (transform.m10() == 0.0F) && (transform.m00() == transform.m11());
        if (upright) area = area.alignToPixels(scale, transform.pixelTranslationX(), transform.pixelTranslationY());
        SubtitleCanvas canvas = area.createCanvas(scale, (double) videoWidth / width, (double) videoHeight / height, picture.width(), picture.height(), isBt709(picture));
        if (canvas == null) return;
        this.texture.render(graphics, area.x(), area.y(), area.width(), area.height(), color);
        this.request(canvas);
    }

    /**
     * The same player can get drawn several times per frame, and there is only one texture for all of them. The largest one wins, and the others scale it down.
     */
    private void request(@NotNull SubtitleCanvas canvas) {
        SubtitleCanvas other = this.requestedCanvas;
        if ((other == null) || (((long) canvas.width() * canvas.height()) > ((long) other.width() * other.height()))) this.requestedCanvas = canvas;
    }

}
