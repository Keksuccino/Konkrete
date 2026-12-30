package de.keksuccino.persephone.media.video.player;

import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.grain.FilmGrainSynthesizer;
import de.keksuccino.persephone.rendering.texture.TextureReleaser;
import de.keksuccino.persephone.threading.DaemonThreads;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Shows the pictures of a video as a normal texture, which everything in the game can draw through {@link #getLocation()}.<br><br>
 *
 * Normally, the thread of the video player hands over every picture early enough with {@link #stage(DecodedPicture)}, which copies the pixels straight into memory that the GPU can read.
 * The render thread calls {@link #uploadStaged(DecodedPicture)} right before the game renders a frame with the video. It tells the GPU to copy and convert the latest picture, and never waits for the GPU.<br><br>
 *
 * Sometimes there is no free memory for the pixels before that, like for the first picture. Then the render thread has to copy them on its own, which only takes a moment. But if there is more to do than copying,
 * another thread does it, and the picture comes a frame later, see {@link #isExpensive}.<br><br>
 *
 * If something goes wrong with the GPU, the picture before stays on the screen, and {@link UploadRecovery} decides how to go on. The new picture never gets lost, so this also works for paused videos.
 */
final class VideoTexture implements AutoCloseable {

    private static final Logger LOGGER = LogManager.getLogger();
    /** One buffer to write the next picture into while the GPU still works on the last two frames. */
    private static final int MAX_BUFFERS = 3;
    /** How long a video goes on with fewer buffers if there is no memory for another one. */
    private static final long BUFFER_RETRY_NANOS = 5_000_000_000L;
    /** No buffer has this size, see {@link #closeFreeBuffersOfOtherSizes}. */
    private static final int NO_SIZE = 0;
    private static final AtomicInteger NEXT_ID = new AtomicInteger();
    /** All textures that aren't freed yet, also the ones whose player got closed or forgotten already. */
    private static final Set<VideoTexture> OPEN_TEXTURES = ConcurrentHashMap.newKeySet();
    /** Writes expensive pictures that the render thread found without their pixels being ready. */
    private static final Executor PICTURE_WRITER = DaemonThreads.newPool("Persephone-VideoPictureWriter", 1);

    @NotNull
    private final String label;
    @NotNull
    private final Identifier location;
    @NotNull
    private final VideoGpuTexture gpuTexture;
    /** All existing buffers. Only used by the render thread. */
    private final List<VideoStagingBuffer> buffers = new ArrayList<>(MAX_BUFFERS);
    /** Only used by the render thread. */
    private boolean freed;
    /** Set after there was no memory for another buffer. Only used by the render thread. */
    private boolean missingBuffers;
    /** When the next try to create another buffer is allowed. Means nothing without {@link #missingBuffers}. */
    private long nextBufferTry;
    private final UploadRecovery recovery;
    private final CpuPictureConverter cpuConverter = new CpuPictureConverter();
    /** Only used while {@link #stageLock} is held. */
    private final FilmGrainSynthesizer synthesizer = new FilmGrainSynthesizer();

    /** Held while a picture gets copied into a buffer. The render thread only takes it to close the texture. Always gets taken before {@link #lock}. */
    private final Object stageLock = new Object();
    /** Guards the next three fields. Never held for long, because the render thread needs it. */
    private final Object lock = new Object();
    /** All free buffers in it are mapped. Guarded by {@link #lock}. */
    private final PictureStage<VideoStagingBuffer> stage = new PictureStage<>(VideoStagingBuffer::getSize);
    /** What went wrong in the {@link #PICTURE_WRITER}, for the next call of {@link #uploadStaged(DecodedPicture)}. */
    @Nullable
    private Throwable writingProblem;
    private boolean closed;
    /** If the texture is in the texture manager. Only gets written by the render thread. */
    private volatile boolean registered;

    /**
     * Can get created on any thread. The GPU textures get created once the first picture gets uploaded.
     */
    VideoTexture() {
        TextureReleaser.prepare();
        this.location = Identifier.fromNamespaceAndPath(Persephone.MOD_ID, "dynamic/video_" + NEXT_ID.incrementAndGet());
        this.label = this.location.toString();
        this.gpuTexture = new VideoGpuTexture(this.label);
        this.recovery = new UploadRecovery(this.label);
        OPEN_TEXTURES.add(this);
    }

    /**
     * Makes a picture the next one to get uploaded, instead of an older one that didn't get uploaded yet. Only if preparing it takes too long, an older one that is ready still comes first. Works on any thread.
     * The picture can get released right after the call.
     */
    void stage(@NotNull DecodedPicture picture) {
        if (RenderSystem.isOnRenderThread() && this.isExpensive(picture)) {
            synchronized (this.lock) {
                if (!this.closed) this.stage.add(picture);
            }
            return;
        }
        synchronized (this.stageLock) {
            VideoStagingBuffer buffer;
            boolean converted = this.recovery.isConvertingOnCpu();
            synchronized (this.lock) {
                if (this.closed) return;
                buffer = this.stage.takeBufferForNewerPicture(VideoStagingBuffer.getRequiredSize(picture, converted));
                if (buffer == null) {
                    this.stage.add(picture);
                    return;
                }
            }
            this.write(picture, buffer, converted);
            synchronized (this.lock) {
                if (!this.closed) this.stage.add(buffer);
            }
        }
    }

    /**
     * Uploads the latest staged picture. Must get called on the render thread right before the game renders a frame, at {@link de.keksuccino.persephone.lifecycle.ClientHooks#RENDER_START}. That's
     * after the GUI got collected, but before the level and the GUI get rendered. This opens a render pass, so no other one may be open, and Iris changes how render passes work while the level gets
     * rendered.
     *
     * @param source The staged picture. Only the first call after {@link #stage(DecodedPicture)} needs it, all others can pass NULL.
     * @return {@link UploadResult#NOTHING} if there is no new picture, if its pixels aren't ready yet, or if the GPU can't show it right now.
     * @throws RuntimeException If the GPU can't show pictures anymore, or if preparing them failed.
     */
    @NotNull
    UploadResult uploadStaged(@Nullable DecodedPicture source) {
        RenderSystem.assertOnRenderThread();
        long now = System.nanoTime();
        VideoStagingBuffer buffer;
        DecodedPicture picture;
        boolean converted = this.recovery.isConvertingOnCpu();
        boolean written;
        int size;
        synchronized (this.lock) {
            if (this.writingProblem != null) throw new IllegalStateException("Preparing a video picture failed", this.writingProblem);
            if (source != null) this.stage.identify(source);
            picture = this.stage.getPicture();
            if ((picture == null) || this.recovery.isWaiting(now)) return UploadResult.NOTHING;
            buffer = this.stage.getBuffer();
            if ((buffer != null) && (buffer.isConverted() != converted)) {
                // The CPU took over after somebody started to copy the picture
                this.stage.dropBuffer();
                buffer = null;
            }
            written = buffer != null;
            size = written ? buffer.getSize() : VideoStagingBuffer.getRequiredSize(picture, converted);
            this.closeFreeBuffersOfOtherSizes(size);
            if (!written) {
                buffer = this.stage.takeFreeBuffer(size);
                // The GPU still reads all buffers, so the picture has to wait for the next frame
                if ((buffer == null) && !this.canCreateBuffer(now)) return UploadResult.NOTHING;
            }
            this.stage.take();
        }
        try {
            if (buffer == null) buffer = this.createBuffer(size);
            if (!written && this.isExpensive(picture)) {
                this.writeLater(picture, buffer, converted);
                return UploadResult.NOTHING;
            }
            if (!written) this.write(picture, buffer, converted);
            this.gpuTexture.update(buffer);
        } catch (RuntimeException ex) {
            this.handleFailure(ex, picture, buffer, converted, now);
            return UploadResult.NOTHING;
        } finally {
            picture.frame.release();
        }
        this.recovery.onSuccess();
        this.register();
        VideoStagingBuffer uploadedBuffer = buffer;
        RenderSystem.queueFencedTask(() -> this.recycleBuffer(uploadedBuffer));
        this.createSpareBuffer(size, now);
        synchronized (this.lock) {
            return this.stage.finish() ? UploadResult.OLDER : UploadResult.LATEST;
        }
    }

    /**
     * Stages the picture again after the GPU couldn't show it, so the next call of {@link #uploadStaged} can try it in another way.
     *
     * @param buffer NULL if creating it was the problem.
     * @param converted If the CPU converted the picture, or would have done it.
     */
    private void handleFailure(@NotNull RuntimeException problem, @NotNull DecodedPicture picture, @Nullable VideoStagingBuffer buffer, boolean converted, long now) {
        if (buffer != null) this.closeBuffer(buffer);
        if ((buffer == null) && !this.buffers.isEmpty()) {
            // The GPU still reads the other ones, and the video can go on with them
            this.delayNextBuffer(problem, now);
        } else {
            this.recovery.onFailure(problem, converted, now);
        }
        synchronized (this.lock) {
            // If there is no memory, everything that nobody needs right now can help
            this.closeFreeBuffersOfOtherSizes(NO_SIZE);
            if (!this.closed) this.stage.retry(picture);
        }
    }

    /**
     * If writing the picture into a buffer takes several milliseconds, because there is more to do than copying its pixels. The render thread must never do that.
     */
    private boolean isExpensive(@NotNull DecodedPicture picture) {
        return this.recovery.isConvertingOnCpu() || (picture.grain != null);
    }

    /**
     * Writes a picture in the background, and makes it the staged one afterwards. If a newer one is ready before that, this one never gets shown.
     *
     * @param buffer Has to be mapped, and nobody else may use it.
     */
    private void writeLater(@NotNull DecodedPicture picture, @NotNull VideoStagingBuffer buffer, boolean converted) {
        synchronized (this.lock) {
            this.stage.startWriting(picture);
        }
        picture.frame.retain();
        PICTURE_WRITER.execute(() -> {
            try {
                synchronized (this.stageLock) {
                    synchronized (this.lock) {
                        // The memory of the buffer doesn't exist anymore after closing the texture
                        if (this.closed) return;
                    }
                    this.write(picture, buffer, converted);
                }
                synchronized (this.lock) {
                    if (!this.closed) this.stage.finishWriting(picture, buffer);
                }
            } catch (Throwable ex) {
                synchronized (this.lock) {
                    this.writingProblem = ex;
                }
            } finally {
                picture.frame.release();
            }
        });
    }

    /** Needs {@link #stageLock}, except for pictures that aren't {@link #isExpensive expensive}. */
    private void write(@NotNull DecodedPicture picture, @NotNull VideoStagingBuffer buffer, boolean converted) {
        if (converted) {
            this.cpuConverter.write(picture, buffer);
        } else {
            buffer.write(picture, this.synthesizer);
        }
    }

    /**
     * Draws subtitles into the picture. Has to get called after every {@link #uploadStaged(DecodedPicture)}, because a new picture doesn't have the subtitles yet. This also opens a render pass, so the same rules
     * count. Does nothing if there is no picture yet or if nothing changed.
     *
     * @param subtitles NULL for none.
     * @param changed If the subtitles look different than in the last call.
     */
    void drawSubtitles(@Nullable SubtitleTexture subtitles, boolean changed) {
        if (this.registered) this.gpuTexture.drawSubtitles(subtitles, changed);
    }

    private void register() {
        if (this.registered) return;
        // Texture dumps skip it, because it can't get copied from the GPU
        Minecraft.getInstance().getTextureManager().registerProvider(this.location, new ExternalTextureProvider(this.gpuTexture, (location, directory) -> {}));
        this.registered = true;
    }

    /**
     * Where the texture is in Minecraft's texture manager until it gets closed, or NULL as long as no picture got uploaded.
     */
    @Nullable
    Identifier getLocation() {
        return this.registered ? this.location : null;
    }

    /**
     * Name of the texture for debugging.
     */
    @NotNull
    String getLabel() {
        return this.label;
    }

    /**
     * Frees everything at the start of the next frame. Works on any thread. Closing it again does nothing.
     */
    @Override
    public void close() {
        // Never frees right away, because the GUI of the current frame may have picked up the texture already and draws it later
        if (this.markClosed()) TextureReleaser.run(this::free);
    }

    /**
     * Frees all textures before it returns, also the ones that got closed already but still wait for the next frame. Only for the render thread, and only when nothing gets drawn anymore.<br><br>
     *
     * Has to get called before the game destroys its window. {@link #stage(DecodedPicture)} writes into memory that belongs to the graphics driver and is gone afterwards, so a player that still
     * runs would crash the whole JVM. This method waits for running calls and stops all later ones.
     */
    static void closeAllNow() {
        for (VideoTexture texture : OPEN_TEXTURES) {
            texture.markClosed();
            texture.free();
        }
    }

    /**
     * @return If it wasn't closed before.
     */
    private boolean markClosed() {
        synchronized (this.lock) {
            if (this.closed) return false;
            this.closed = true;
            this.stage.clear();
            return true;
        }
    }

    private void free() {
        if (this.freed) return;
        this.freed = true;
        OPEN_TEXTURES.remove(this);
        if (this.registered) Minecraft.getInstance().getTextureManager().release(this.location);
        this.gpuTexture.close();
        synchronized (this.stageLock) {
            // The stage still has some of them, but nobody asks it anymore
            this.buffers.forEach(VideoStagingBuffer::close);
            this.buffers.clear();
        }
    }

    /** Needs {@link #lock}, render thread only. */
    private void closeFreeBuffersOfOtherSizes(int size) {
        VideoStagingBuffer buffer;
        while ((buffer = this.stage.takeUselessBuffer(size)) != null) this.closeBuffer(buffer);
    }

    @NotNull
    private VideoStagingBuffer createBuffer(int size) {
        VideoStagingBuffer buffer = new VideoStagingBuffer(this.label, size);
        this.buffers.add(buffer);
        return buffer;
    }

    private void closeBuffer(@NotNull VideoStagingBuffer buffer) {
        this.buffers.remove(buffer);
        buffer.close();
    }

    /**
     * If another buffer is allowed. The first one always is, because the video can't go on without it.
     */
    private boolean canCreateBuffer(long now) {
        if (this.buffers.isEmpty()) return true;
        if (this.missingBuffers && ((now - this.nextBufferTry) < 0L)) return false;
        return this.buffers.size() < MAX_BUFFERS;
    }

    /**
     * Has to get called if there was no memory for another buffer. With fewer of them, the video only has to wait for the GPU more often.
     */
    private void delayNextBuffer(@NotNull RuntimeException problem, long now) {
        if (!this.missingBuffers) LOGGER.warn("[PERSEPHONE] The GPU has no memory for another buffer of {}, so the video may stutter.", this.label, problem);
        this.missingBuffers = true;
        this.nextBufferTry = now + BUFFER_RETRY_NANOS;
    }

    /**
     * Makes sure that the next picture has a buffer to get copied into, so the render thread doesn't have to do that.
     */
    private void createSpareBuffer(int size, long now) {
        if (!this.canCreateBuffer(now)) return;
        synchronized (this.lock) {
            if (this.closed || this.stage.hasFreeBuffer()) return;
        }
        VideoStagingBuffer buffer;
        try {
            buffer = this.createBuffer(size);
        } catch (RuntimeException ex) {
            // The picture is on the screen already, so that's no reason to stop the video
            this.delayNextBuffer(ex, now);
            return;
        }
        synchronized (this.lock) {
            this.stage.addFreeBuffer(buffer);
        }
    }

    /**
     * Gets called on the render thread when the GPU doesn't need the buffer anymore.
     */
    private void recycleBuffer(@NotNull VideoStagingBuffer buffer) {
        if (buffer.isClosed()) return;
        try {
            buffer.map();
        } catch (RuntimeException ex) {
            // Nobody catches it here, so it would crash the game. The next picture gets a new buffer, or finds out that there is a bigger problem
            this.closeBuffer(buffer);
            return;
        }
        synchronized (this.lock) {
            this.stage.addFreeBuffer(buffer);
        }
    }

}
