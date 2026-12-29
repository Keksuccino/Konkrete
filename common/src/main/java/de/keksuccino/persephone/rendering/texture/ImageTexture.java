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
 * Loads an image and shows it as a texture: PNG, JPEG, BMP, and also GIF and APNG with their animations. Use it for all images that Minecraft can't show by itself, like files of the user, images
 * from the internet and animations. The image gets loaded in the background, and its content decides which format it has.
 *
 * <pre>{@code
 * // Once, for example in the constructor of a screen
 * ImageTexture texture = ImageTexture.ofUrl("https://example.com/cat.gif").smooth().load();
 *
 * // In every frame, also while the image is still loading
 * Identifier location = texture.getTextureLocation();
 * if (location != null) graphics.blit(GuiPipeline.TEXTURED, location, x, y, 0.0F, 0.0F, width, height, width, height);
 *
 * // When it's not needed anymore
 * texture.close();
 * }</pre>
 *
 * <p><b>Load an image once, keep the object, and always close it.</b> Every {@link Builder#load()} loads the image again and creates another texture. If nobody closes it, the memory on the GPU and
 * the file of an animation stay in use until the game exits.</p>
 *
 * <ul>
 *     <li>Nothing throws an exception if an image can't get loaded. {@link #getTextureLocation()} keeps returning NULL then, and {@link #getState()} and {@link #getFailure()} tell what happened.</li>
 *     <li>Animations play in real time, but only while something renders them by calling {@link #getTextureLocation()}. After a break, they go on with the frame that was visible.</li>
 *     <li>Only the next few frames of an animation are in the memory, so even long ones don't need much.</li>
 *     <li>Animations from files read them while they play. If the file changes, they stop at the visible frame. Closing the texture also closes the file right away.</li>
 *     <li>Only {@link #getTextureLocation()} needs the main thread, everything else works in every thread.</li>
 * </ul>
 *
 * <p>Other classes are better for some things:</p>
 * <ul>
 *     <li>Normal PNG textures of a mod or a resource pack need no class at all. Their location can get drawn directly, and they change together with the resource packs.</li>
 *     <li>{@link DynamicGpuTexture} is for images that code paints or changes.</li>
 *     <li>{@link ImageFormat} is for code that needs the pixels of an image and no texture.</li>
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

    /**
     * An image on the drive. Animations keep the file open and read it while they play, so they stop if its content changes. Renaming and deleting it is fine.
     */
    @NotNull
    public static Builder ofFile(@NotNull Path file) {
        Objects.requireNonNull(file);
        return new Builder(file.toString(), true, texture -> ImageSource.open(file));
    }

    /**
     * An image from a mod or a resource pack. Only needed for GIF, APNG, JPEG and BMP, or to control the playback. Normal PNG textures can get drawn directly with their location.
     *
     * <p>The image stays the same if the resource packs change, so load it again then, for example with {@link ClientHooks#RELOAD_FINISH}.</p>
     *
     * @param location With the complete path and the file extension, like {@code mymod:textures/gui/cat.gif}.
     */
    @NotNull
    public static Builder ofResource(@NotNull Identifier location) {
        Objects.requireNonNull(location);
        return new Builder(location.toString(), false, texture -> texture.copy(Minecraft.getInstance().getResourceManager().open(location)));
    }

    /**
     * An image from the internet. If the URL comes from another player or a server, use {@link #ofRequest(WebRequest)} with {@link WebRequest#blockLocalAddresses()} instead. Otherwise, it could
     * lead to the computer or the network of the user.
     */
    @NotNull
    public static Builder ofUrl(@NotNull String url) {
        return ofRequest(WebRequest.get(url));
    }

    /**
     * An image from the internet, for requests that need more than a URL, for example {@link WebRequest#blockLocalAddresses()} or a login.
     *
     * @param request Gets copied, so changing it later has no effect.
     */
    @NotNull
    public static Builder ofRequest(@NotNull WebRequest request) {
        WebRequest ownRequest = request.copy();
        return new Builder(ownRequest.toString(), false, texture -> ownRequest.fetch(response -> texture.copy(response.openStream())));
    }

    /**
     * Reads an image from a stream in the background, and closes the stream. {@link Builder#load()} only works once here, because the stream is empty after that. Without calling it, nobody closes
     * the stream.
     *
     * @param name Only for log messages.
     */
    @NotNull
    public static Builder ofStream(@NotNull InputStream in, @NotNull String name) {
        Objects.requireNonNull(in);
        return new Builder(name, false, texture -> texture.copy(in));
    }

    /**
     * An image from any other place. For an image that is in the memory already, that's {@code ImageTexture.ofSource("cat", () -> ImageSource.of(bytes))}.
     *
     * @param name Only for log messages.
     * @param opener Gets called in a background thread for every {@link Builder#load()}, and has to return a new source every time, because the texture closes it. The thread gets interrupted if
     * the texture gets closed before the image is loaded.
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
     * For code that has to wait until the size of the image is known. Rendering doesn't need this. The first frame can still take a moment then, so {@link #getTextureLocation()} can still return
     * NULL.
     *
     * <p>To continue in the main thread, use {@code whenLoaded().thenAcceptAsync(texture -> ..., ClientExecutor.INSTANCE)}. With {@code thenAccept}, the code normally runs in the background thread
     * that loaded the image.</p>
     *
     * @return Completes when the state changes to {@link State#READY}. Fails if the image can't get loaded, or if the texture gets closed before that.
     */
    @NotNull
    public CompletableFuture<ImageTexture> whenLoaded() {
        return this.loaded.copy();
    }

    /**
     * Why the image can't get shown, see {@link State#FAILED}. NULL if nothing failed. It already got logged.
     */
    @Nullable
    public Throwable getFailure() {
        return this.failure;
    }

    // ---------------------------------------- Rendering ----------------------------------------

    /**
     * Returns the location to draw the texture with, for example with {@code graphics.blit(...)}. Also shows the next frame of the animation if it's time for it. So call this in every frame that
     * shows the texture, also while it returns NULL. With a location from an earlier frame, the animation would stand still.
     *
     * <p><b>Only call this in the main thread, and never inside of a render pass.</b> It uploads pixels to the GPU, which fails there, and then the state is {@link State#FAILED} for good.
     * Everything that collects what should get rendered, like screens and the HUD, is fine.</p>
     *
     * @return NULL if there is nothing to draw: until the image is loaded and its first frame is decoded, if that failed, and after closing the texture.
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
     * Starts the animation or continues after a pause. Only needed after {@link #pause()}, {@link #stop()} or {@link Builder#stopped()}, because all other animations start by themselves.
     *
     * <p>Starts again from the beginning if the animation is over. So don't call this in every frame without checking {@link #isFinished()} first. Otherwise, an animation that should only play once
     * would never end.</p>
     */
    @Override
    public void play() {
        this.playback.play();
    }

    /**
     * If the animation plays, or will do so as soon as the image is loaded. False while it's paused or stopped, when it's over, and if the image can't get shown.
     *
     * <p>Images without an animation count as played once as soon as they got rendered for the first time, so this is false from then on.</p>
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
     * If the animation is over, because it played as often as it should, or because its file changed and it can't go on. Images without an animation are finished as soon as they got rendered for
     * the first time.
     *
     * <p>When waiting for this, also check {@link #getState()}. It stays false if the image can't get loaded, if the animation plays forever, and as long as nothing renders the texture.
     * {@link #play()}, {@link #restart()} and {@link #stop()} set it back to false.</p>
     */
    public boolean isFinished() {
        return this.playback.isFinished();
    }

    /**
     * How many times the animation played until the end. Every loop counts. Starts at 0 again after {@link #stop()}, {@link #restart()}, and {@link #play()} if the animation was over.
     *
     * <p>Images without an animation count as played once as soon as they got rendered for the first time.</p>
     */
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

    /**
     * If an {@link ImageTexture} is still loading, is ready for rendering, failed or got closed.
     */
    public enum State {

        /** The image gets loaded in the background. Its size is still 0. */
        LOADING,
        /** The image is loaded and its size is known. The first frame can still take a moment, and {@link #getTextureLocation()} returns NULL until then. */
        READY,
        /**
         * The image can't get shown, see {@link #getFailure()}. Can also happen after {@link #READY}, for example if the first frame turns out to be broken. Nothing tries it again, so close the
         * texture and load a new one for that.
         */
        FAILED,
        /** Someone called {@link #close()}. The texture can't get used again. */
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

    /**
     * How an image gets loaded and played. Nothing happens before {@link #load()}. By default, an image isn't {@link #smooth()}, and an animation starts by itself and plays as often as its file says.
     */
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
         * Blends the pixels when the image gets scaled, which is better for everything that isn't pixel art. Without this, all pixels stay sharp, and the image repeats if the drawn area of the
         * texture is bigger than the image.
         */
        @NotNull
        public Builder smooth() {
            this.smooth = true;
            return this;
        }

        /**
         * How often the animation plays, no matter what its file says.
         *
         * @param plays {@link AnimatedImage#INFINITE_PLAYS} for an animation that never ends.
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

        /**
         * Sets who gets told when the animation starts and ends. There is only one listener, so this replaces the one before.
         */
        @NotNull
        public Builder listener(@NotNull ImageTextureListener listener) {
            this.listener = Objects.requireNonNull(listener);
            return this;
        }

        /**
         * Where images from the internet, resources and streams go if they are bigger than 1 MB. Their files get deleted when the texture gets closed, on most systems also if the game crashes.
         * Normally, nobody has to change this. The default is {@link PersephoneDirectories#getTempDirectory()}.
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
         * Starts loading the image in the background and returns right away. Every call loads it again and creates a new texture, which has to get closed.
         *
         * <p>If loading fails, there is no exception. The state of the texture is {@link State#FAILED} then, and the reason goes to the log and to {@link ImageTexture#getFailure()}.</p>
         */
        @NotNull
        public ImageTexture load() {
            ImageTexture texture = new ImageTexture(this);
            texture.startLoading(this.opener, this.opensQuickly);
            return texture;
        }

    }

}
