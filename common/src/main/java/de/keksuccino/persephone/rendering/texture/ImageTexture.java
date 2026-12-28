package de.keksuccino.persephone.rendering.texture;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.systems.SamplerCache;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.file.PersephoneDirectories;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.media.Playable;
import de.keksuccino.persephone.media.image.ImageFormat;
import de.keksuccino.persephone.media.image.ImageSource;
import de.keksuccino.persephone.media.image.animated.AnimatedFrameStream;
import de.keksuccino.persephone.media.image.animated.AnimatedFrameUpdate;
import de.keksuccino.persephone.media.image.animated.AnimatedImage;
import de.keksuccino.persephone.threading.BackgroundTask;
import de.keksuccino.persephone.web.WebRequest;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * Any image as texture: PNG, JPEG, BMP, and also GIF and APNG with their animations. It gets loaded in the background, and its content decides which format it has.
 *
 * <pre>{@code
 * ImageTexture texture = ImageTexture.ofUrl("https://example.com/cat.gif").smooth().load();
 *
 * // In every frame
 * Identifier location = texture.getTextureLocation();
 * if (location != null) graphics.blit(GuiPipeline.TEXTURED, location, x, y, 0.0F, 0.0F, width, height, width, height);
 *
 * // When it's not needed anymore
 * texture.close();
 * }</pre>
 *
 * <ul>
 *     <li>Animations play in real time, but only while something renders them by calling {@link #getTextureLocation()}. After a break, they go on with the frame that was visible.</li>
 *     <li>Only the next few frames of an animation are in the memory, so even long ones don't need much.</li>
 *     <li>Animations from files read them while they play. If the file changes, they stop at the visible frame. Closing the texture closes the file right away, so it can get moved after that.</li>
 *     <li>Only {@link #getTextureLocation()} needs the main thread, everything else works in every thread.</li>
 * </ul>
 */
public final class ImageTexture implements RenderableTexture, Playable, AutoCloseable {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final AtomicLong NEXT_ID = new AtomicLong();

    private final String name;
    @Nullable
    private final ImageTextureListener listener;
    /** NULL to use what the image wants. */
    @Nullable
    private final Integer plays;
    /** NULL for the default one. */
    @Nullable
    private final Path tempDirectory;
    private final StreamFactory streamFactory;
    private final ImageTarget.Factory targetFactory;
    private final LongSupplier clockNanos;
    private final ImagePlayback playback;

    /** Guards everything that loading and closing change, so nothing gets lost if both happen at the same time. */
    private final Object lock = new Object();
    private volatile State state = State.LOADING;
    @Nullable
    private volatile Throwable failure;
    /** Never complete this while holding the lock, because it runs code of others. */
    private final CompletableFuture<ImageTexture> loaded = new CompletableFuture<>();
    private volatile int width = 0;
    private volatile int height = 0;
    private volatile boolean animated = false;
    @Nullable
    private BackgroundTask<?> loadingTask;
    /** What loading reads from right now. */
    @Nullable
    private ImageSource loadingSource;
    /** There from the end of loading until no more frames are needed. */
    @Nullable
    private volatile AnimatedFrameStream stream;

    /** Only for the main thread. */
    @Nullable
    private ImageTarget target;

    private ImageTexture(@NotNull Builder builder) {
        TextureReleaser.prepare();
        this.name = builder.name;
        this.listener = builder.listener;
        this.plays = builder.plays;
        this.tempDirectory = builder.tempDirectory;
        this.streamFactory = builder.streamFactory;
        this.targetFactory = (builder.targetFactory != null) ? builder.targetFactory : createTargetFactory(builder.smooth);
        this.clockNanos = builder.clockNanos;
        this.playback = new ImagePlayback(new PlaybackOutput(), builder.playing);
    }

    @NotNull
    private static ImageTarget.Factory createTargetFactory(boolean smooth) {
        return (width, height) -> {
            SamplerCache samplers = RenderSystem.getSamplerCache();
            // With a repeating sampler, smoothing would mix the opposite edge into the edges
            GpuSampler sampler = smooth ? samplers.getClampToEdge(FilterMode.LINEAR) : samplers.getRepeat(FilterMode.NEAREST);
            return new WritableGpuTexture(Identifier.fromNamespaceAndPath(Persephone.MOD_ID, "image/" + NEXT_ID.incrementAndGet()), width, height, GpuFormat.RGBA8_UNORM, sampler);
        };
    }

    // ---------------------------------------- Sources ----------------------------------------

    @NotNull
    public static Builder ofFile(@NotNull Path file) {
        Objects.requireNonNull(file);
        return new Builder(file.toString(), true, texture -> ImageSource.open(file));
    }

    /**
     * An image from the mod or a resource pack. It stays the same if the resource packs change, so load it again then.
     */
    @NotNull
    public static Builder ofResource(@NotNull Identifier location) {
        Objects.requireNonNull(location);
        return new Builder(location.toString(), false, texture -> texture.copy(Minecraft.getInstance().getResourceManager().open(location)));
    }

    /**
     * Use {@link #ofRequest(WebRequest)} with {@link WebRequest#blockLocalAddresses()} for URLs that come from other players or servers.
     */
    @NotNull
    public static Builder ofUrl(@NotNull String url) {
        return ofRequest(WebRequest.get(url));
    }

    @NotNull
    public static Builder ofRequest(@NotNull WebRequest request) {
        WebRequest ownRequest = request.copy();
        return new Builder(ownRequest.toString(), false, texture -> ownRequest.fetch(response -> texture.copy(response.openStream())));
    }

    /**
     * Reads the stream in the background and closes it.
     *
     * @param name Only for log messages.
     */
    @NotNull
    public static Builder ofStream(@NotNull InputStream in, @NotNull String name) {
        Objects.requireNonNull(in);
        return new Builder(name, false, texture -> texture.copy(in));
    }

    /**
     * For everything else, like images in the memory with {@link ImageSource#of(byte[])}.
     *
     * @param name Only for log messages.
     * @param opener Gets called in a background thread, which gets interrupted if the texture gets closed before the image is loaded. The texture closes the source.
     */
    @NotNull
    public static Builder ofSource(@NotNull String name, @NotNull Callable<ImageSource> opener) {
        Objects.requireNonNull(opener);
        return new Builder(name, false, texture -> opener.call());
    }

    // ---------------------------------------- Loading ----------------------------------------

    private void startLoading(@NotNull Opener opener, boolean opensQuickly) {
        synchronized (this.lock) {
            this.loadingTask = BackgroundTask.start("Persephone-ImageLoader", () -> {
                this.load(opener, opensQuickly);
                return null;
            });
        }
    }

    private void load(@NotNull Opener opener, boolean opensQuickly) {
        ImageSource source = null;
        try {
            if (opensQuickly) {
                // With the lock, close() can never miss a file that gets opened at the same time
                synchronized (this.lock) {
                    if (this.state != State.LOADING) return;
                    source = opener.open(this);
                    this.loadingSource = source;
                }
            } else {
                // This can be a slow download, which close() must not wait for
                source = opener.open(this);
                synchronized (this.lock) {
                    this.requireLoading();
                    this.loadingSource = source;
                }
            }
            this.finishLoading(ImageFormat.readImage(source, this.name));
        } catch (Throwable ex) {
            if (source != null) source.close();
            if (this.fail(ex)) LOGGER.error("[PERSEPHONE] Failed to load an image: {}", this.name, ex);
        } finally {
            synchronized (this.lock) {
                this.loadingSource = null;
            }
        }
    }

    @NotNull
    private ImageSource copy(@NotNull InputStream in) throws IOException {
        try (in) {
            this.requireLoading();
            Path directory = (this.tempDirectory != null) ? this.tempDirectory : PersephoneDirectories.getTempDirectory();
            return ImageSource.copyOf(in, directory);
        }
    }

    private void requireLoading() throws IOException {
        if (this.state != State.LOADING) throw new IOException("The texture got closed while the image was loading");
    }

    private void finishLoading(@NotNull AnimatedImage image) throws IOException {
        synchronized (this.lock) {
            this.requireLoading();
            int plays = (this.plays != null) ? this.plays : image.getNumPlays();
            this.width = image.getWidth();
            this.height = image.getHeight();
            this.animated = image.isAnimated();
            this.playback.setPlays(plays);
            AnimatedFrameStream stream = this.streamFactory.create(image, plays, this.name);
            stream.start();
            this.stream = stream;
            this.state = State.READY;
        }
        this.loaded.complete(this);
    }

    /**
     * @return False if this isn't a real failure, because the texture or the game gets closed. That closes files and stops web requests, so whatever uses them at that time fails.
     */
    private boolean fail(@NotNull Throwable failure) {
        synchronized (this.lock) {
            if ((this.state == State.CLOSED) || (this.state == State.FAILED)) return false;
            this.failure = failure;
            this.state = State.FAILED;
        }
        TextureReleaser.run(this::freeFrames);
        this.loaded.completeExceptionally(failure);
        return !ClientHooks.isShuttingDown();
    }

    @NotNull
    public State getState() {
        return this.state;
    }

    /**
     * For code that has to wait until the size of the image is known. To continue in the main thread, use {@code whenLoaded().thenAcceptAsync(texture -> ..., ClientExecutor.INSTANCE)}.
     *
     * @return Fails if the image can't get loaded, or if the texture gets closed before that.
     */
    @NotNull
    public CompletableFuture<ImageTexture> whenLoaded() {
        return this.loaded.copy();
    }

    /**
     * Why the image can't get shown, or NULL if the state isn't {@link State#FAILED}.
     */
    @Nullable
    public Throwable getFailure() {
        return this.failure;
    }

    // ---------------------------------------- Rendering ----------------------------------------

    /**
     * Shows the next frame of the animation if it's time for it. This uploads pixels to the GPU, so never call it inside of a render pass. Everything that collects what should get rendered,
     * like screens and the HUD, is fine.
     *
     * @return NULL if the image isn't loaded yet, can't get loaded or is closed.
     */
    @Override
    @Nullable
    public Identifier getTextureLocation() {
        if (this.state != State.READY) return null;
        AnimatedFrameStream stream = this.stream;
        if (stream != null) {
            stream.markActive();
            try {
                this.playback.update(stream, this.clockNanos.getAsLong());
            } catch (RuntimeException ex) {
                if (this.fail(ex)) LOGGER.error("[PERSEPHONE] Failed to show an image: {}", this.name, ex);
                return null;
            }
            if (!this.playback.isFrameShown()) {
                // The stream already logged it
                Throwable failure = stream.getFailure();
                if (failure != null) this.fail(failure);
                return null;
            }
            // The texture has the only frame there is, or the last one that can get decoded
            if (!this.animated || stream.hasFailed()) this.closeStream();
            // The listener could have closed it
            if (this.state != State.READY) return null;
        }
        if (!this.animated) {
            this.playback.updateStillImage();
        } else if (this.stream == null) {
            // The file changed, so the animation can't go on
            this.playback.finish();
        }
        ImageTarget target = this.target;
        return (target != null) ? target.getLocation() : null;
    }

    private void closeStream() {
        AnimatedFrameStream stream;
        synchronized (this.lock) {
            stream = this.stream;
            this.stream = null;
        }
        if (stream != null) stream.close();
    }

    private void freeFrames() {
        this.closeStream();
        if (this.target != null) this.target.close();
        this.target = null;
    }

    @Override
    public int getWidth() {
        return this.width;
    }

    @Override
    public int getHeight() {
        return this.height;
    }

    /**
     * False while the image isn't loaded yet.
     */
    public boolean isAnimated() {
        return this.animated;
    }

    // ---------------------------------------- Playback ----------------------------------------

    /**
     * Starts again from the beginning if the animation is over.
     */
    @Override
    public void play() {
        this.playback.play();
    }

    /**
     * Also true while the image still gets loaded. Images without an animation count as played once as soon as they got rendered for the first time.
     */
    @Override
    public boolean isPlaying() {
        State state = this.state;
        return ((state == State.LOADING) || (state == State.READY)) && this.playback.isPlaying();
    }

    @Override
    public void pause() {
        this.playback.pause();
    }

    @Override
    public boolean isPaused() {
        return this.playback.isPaused();
    }

    /**
     * Shows the first frame and waits there until {@link #play()} gets called.
     */
    @Override
    public void stop() {
        this.playback.stop();
    }

    /**
     * Starts playing from the beginning, no matter if the animation plays, is paused or is over.
     */
    public void restart() {
        this.playback.restart();
    }

    /**
     * If the animation played as often as it should.
     */
    public boolean isFinished() {
        return this.playback.isFinished();
    }

    @Override
    public int getCompletedPlayCycles() {
        return this.playback.getCompletedPlays();
    }

    /**
     * Stops loading, closes the file of the image, and frees the texture at the start of the next frame. Closing it again does nothing.
     */
    @Override
    public void close() {
        BackgroundTask<?> loadingTask;
        ImageSource loadingSource;
        AnimatedFrameStream stream;
        synchronized (this.lock) {
            if (this.state == State.CLOSED) return;
            this.state = State.CLOSED;
            loadingTask = this.loadingTask;
            loadingSource = this.loadingSource;
            stream = this.stream;
        }
        if (loadingTask != null) loadingTask.cancel(true);
        if (loadingSource != null) loadingSource.close();
        if (stream != null) stream.closeSource();
        TextureReleaser.run(this::freeFrames);
        this.loaded.cancel(false);
    }

    public enum State {

        LOADING,
        /** The size is known. The first frame can still take a moment. */
        READY,
        FAILED,
        CLOSED

    }

    private final class PlaybackOutput implements ImagePlayback.Output {

        @Override
        public void showFrame(@NotNull AnimatedFrameUpdate update) {
            ImageTexture texture = ImageTexture.this;
            ImageTarget target = texture.target;
            if (target == null) {
                target = texture.targetFactory.create(texture.width, texture.height);
                texture.target = target;
            }
            ByteBuffer pixels = Objects.requireNonNull(update.getPixels());
            int offset = 0;
            for (int i = 0; i < update.getRectangleCount(); i++) {
                int width = update.getRectangleWidth(i);
                int height = update.getRectangleHeight(i);
                int bytes = width * height * 4;
                target.write(pixels.slice(offset, bytes), update.getRectangleX(i), update.getRectangleY(i), width, height);
                offset += bytes;
            }
        }

        @Override
        public void onPlayStarted(boolean playsAgain) {
            if ((ImageTexture.this.listener == null) || !ImageTexture.this.animated) return;
            this.notifyListener(() -> ImageTexture.this.listener.onPlayStarted(ImageTexture.this, playsAgain));
        }

        @Override
        public void onPlayFinished(boolean playsAgain) {
            if ((ImageTexture.this.listener == null) || !ImageTexture.this.animated) return;
            this.notifyListener(() -> ImageTexture.this.listener.onPlayFinished(ImageTexture.this, playsAgain));
        }

        private void notifyListener(@NotNull Runnable event) {
            try {
                event.run();
            } catch (RuntimeException ex) {
                LOGGER.error("[PERSEPHONE] The listener of an image failed: {}", ImageTexture.this.name, ex);
            }
        }

    }

    @FunctionalInterface
    private interface Opener {

        @NotNull ImageSource open(@NotNull ImageTexture texture) throws Exception;

    }

    @FunctionalInterface
    interface StreamFactory {

        @NotNull AnimatedFrameStream create(@NotNull AnimatedImage image, int plays, @NotNull String name);

    }

    public static final class Builder {

        private final String name;
        private final boolean opensQuickly;
        private final Opener opener;
        private boolean smooth = false;
        private boolean playing = true;
        @Nullable
        private Integer plays;
        @Nullable
        private ImageTextureListener listener;
        @Nullable
        private Path tempDirectory;
        private StreamFactory streamFactory = AnimatedFrameStream::new;
        @Nullable
        private ImageTarget.Factory targetFactory;
        private LongSupplier clockNanos = System::nanoTime;

        private Builder(@NotNull String name, boolean opensQuickly, @NotNull Opener opener) {
            this.name = Objects.requireNonNull(name);
            this.opensQuickly = opensQuickly;
            this.opener = opener;
        }

        /**
         * Blends the pixels when the image gets scaled, which is better for everything that isn't pixel art. Images that are not smooth can get repeated by rendering an area that is bigger than them.
         */
        @NotNull
        public Builder smooth() {
            this.smooth = true;
            return this;
        }

        /**
         * How often the animation plays, no matter what the image says. {@link AnimatedImage#INFINITE_PLAYS} for an animation that never ends.
         */
        @NotNull
        public Builder plays(int plays) {
            if (plays < 0) throw new IllegalArgumentException("An animation can't play less than 0 times");
            this.plays = plays;
            return this;
        }

        /**
         * Only shows the first frame until {@link ImageTexture#play()} gets called.
         */
        @NotNull
        public Builder stopped() {
            this.playing = false;
            return this;
        }

        @NotNull
        public Builder listener(@NotNull ImageTextureListener listener) {
            this.listener = Objects.requireNonNull(listener);
            return this;
        }

        /**
         * Where images that don't come from a file go if they are bigger than 1 MB. They get deleted when the texture gets closed, or when the game crashes. By default, this is a hidden directory in the game directory.
         *
         * @param directory Gets created if it doesn't exist.
         */
        @NotNull
        public Builder tempDirectory(@NotNull Path directory) {
            this.tempDirectory = Objects.requireNonNull(directory);
            return this;
        }

        /** For tests that don't have a GPU and need full control over the time. */
        @NotNull
        Builder runWith(@NotNull StreamFactory streamFactory, @NotNull ImageTarget.Factory targetFactory, @NotNull LongSupplier clockNanos) {
            this.streamFactory = streamFactory;
            this.targetFactory = targetFactory;
            this.clockNanos = clockNanos;
            return this;
        }

        /**
         * Starts loading the image in the background. If that fails, the reason goes to the log and to {@link ImageTexture#getFailure()}.
         */
        @NotNull
        public ImageTexture load() {
            ImageTexture texture = new ImageTexture(this);
            texture.startLoading(this.opener, this.opensQuickly);
            return texture;
        }

    }

}
