package de.keksuccino.persephone.media.video.player;

import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.persephone.Persephone;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.rendering.texture.TextureReleaser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Shows the pictures of a video as a normal texture, which everything in the game can draw through {@link #getLocation()}.<br><br>
 *
 * Normally, the thread of the video player hands over every picture early enough with {@link #stage(DecodedPicture)}, which copies the pixels straight into memory that the GPU can read.
 * The render thread calls {@link #uploadStaged()} right before the game renders a frame with the video. It tells the GPU to copy and convert the latest picture, and never waits for the GPU. It only has
 * to copy the pixels on its own if there was no free memory for them before, like for the first picture.
 */
final class VideoTexture implements AutoCloseable {

    /** One buffer to write the next picture into while the GPU still works on the last two frames. */
    private static final int MAX_BUFFERS = 3;
    private static final AtomicInteger NEXT_ID = new AtomicInteger();
    /** All textures that aren't freed yet, also the ones whose player got closed or forgotten already. */
    private static final Set<VideoTexture> OPEN_TEXTURES = ConcurrentHashMap.newKeySet();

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

    /** Held while a picture gets copied into a buffer. The render thread only takes it to close the texture. Always gets taken before {@link #lock}. */
    private final Object stageLock = new Object();
    /** Guards the fields below. Never held for long, because the render thread needs it. */
    private final Object lock = new Object();
    /** Mapped buffers without a picture that still matters. */
    private final List<VideoStagingBuffer> freeBuffers = new ArrayList<>(MAX_BUFFERS);
    @Nullable
    private VideoStagingBuffer stagedBuffer;
    /**
     * The latest picture, if there was no buffer to copy it into. That's the case for the first picture of every size, or when the GPU is far behind.
     * The render thread copies it then. Its frame is retained.
     */
    @Nullable
    private DecodedPicture stagedPicture;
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
        OPEN_TEXTURES.add(this);
    }

    /**
     * Makes a picture the next one to get uploaded, instead of an older one that didn't get uploaded yet. Works on any thread.
     * The picture can get released right after the call.
     */
    void stage(@NotNull DecodedPicture picture) {
        synchronized (this.stageLock) {
            VideoStagingBuffer buffer;
            synchronized (this.lock) {
                if (this.closed) return;
                int size = VideoStagingBuffer.getRequiredSize(picture);
                buffer = this.takeFreeBuffer(size);
                if ((buffer == null) && (this.stagedBuffer != null) && (this.stagedBuffer.getSize() == size)) {
                    // Overwrites the staged picture
                    buffer = this.stagedBuffer;
                    this.stagedBuffer = null;
                }
                if (buffer == null) {
                    picture.frame.retain();
                    this.replaceStaged(null, picture);
                    return;
                }
            }
            buffer.write(picture);
            synchronized (this.lock) {
                if (!this.closed) this.replaceStaged(buffer, null);
            }
        }
    }

    /**
     * Uploads the latest staged picture. Must get called on the render thread right before the game renders a frame, at {@link de.keksuccino.persephone.lifecycle.ClientHooks#RENDER_START}. That's
     * after the GUI got collected, but before the level and the GUI get rendered. This opens a render pass, so no other one may be open, and Iris changes how render passes work while the level gets
     * rendered.
     *
     * @return False if there is no new picture, or if the GPU still needs all buffers. The picture stays staged then, so it can get tried again in the next frame.
     */
    boolean uploadStaged() {
        RenderSystem.assertOnRenderThread();
        VideoStagingBuffer buffer;
        DecodedPicture picture;
        int size;
        synchronized (this.lock) {
            buffer = this.stagedBuffer;
            picture = this.stagedPicture;
            if ((buffer == null) && (picture == null)) return false;
            size = (buffer != null) ? buffer.getSize() : VideoStagingBuffer.getRequiredSize(picture);
            this.closeFreeBuffersOfOtherSizes(size);
            if (buffer == null) {
                buffer = this.takeFreeBuffer(size);
                // The GPU still reads all buffers, so the picture has to wait for the next frame
                if ((buffer == null) && (this.buffers.size() >= MAX_BUFFERS)) return false;
            }
            this.stagedBuffer = null;
            this.stagedPicture = null;
        }
        if (picture != null) {
            try {
                if (buffer == null) buffer = this.createBuffer(size);
                buffer.write(picture);
            } finally {
                picture.frame.release();
            }
        }
        this.gpuTexture.update(buffer);
        this.register();
        VideoStagingBuffer uploadedBuffer = buffer;
        RenderSystem.queueFencedTask(() -> this.recycleBuffer(uploadedBuffer));
        this.createSpareBuffer(size);
        return true;
    }

    /**
     * Draws subtitles into the picture. Has to get called after every {@link #uploadStaged()}, because a new picture doesn't have the subtitles yet. This also opens a render pass, so the same rules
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
            this.replaceStaged(null, null);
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
            this.buffers.forEach(VideoStagingBuffer::close);
            this.buffers.clear();
            synchronized (this.lock) {
                this.freeBuffers.clear();
            }
        }
    }

    /** Needs {@link #lock}. */
    private void replaceStaged(@Nullable VideoStagingBuffer buffer, @Nullable DecodedPicture picture) {
        if (this.stagedBuffer != null) this.freeBuffers.add(this.stagedBuffer);
        if (this.stagedPicture != null) this.stagedPicture.frame.release();
        this.stagedBuffer = buffer;
        this.stagedPicture = picture;
    }

    /** Needs {@link #lock}. */
    @Nullable
    private VideoStagingBuffer takeFreeBuffer(int size) {
        for (int i = this.freeBuffers.size() - 1; i >= 0; i--) {
            if (this.freeBuffers.get(i).getSize() == size) return this.freeBuffers.remove(i);
        }
        return null;
    }

    /** Needs {@link #lock}, render thread only. */
    private void closeFreeBuffersOfOtherSizes(int size) {
        for (int i = this.freeBuffers.size() - 1; i >= 0; i--) {
            if (this.freeBuffers.get(i).getSize() != size) this.closeBuffer(this.freeBuffers.remove(i));
        }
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
     * Makes sure that the next picture has a buffer to get copied into, so the render thread doesn't have to do that.
     */
    private void createSpareBuffer(int size) {
        if (this.buffers.size() >= MAX_BUFFERS) return;
        synchronized (this.lock) {
            if (this.closed || !this.freeBuffers.isEmpty() || (this.stagedBuffer != null)) return;
        }
        VideoStagingBuffer buffer = this.createBuffer(size);
        synchronized (this.lock) {
            this.freeBuffers.add(buffer);
        }
    }

    /**
     * Gets called on the render thread when the GPU doesn't need the buffer anymore.
     */
    private void recycleBuffer(@NotNull VideoStagingBuffer buffer) {
        if (buffer.isClosed()) return;
        buffer.map();
        synchronized (this.lock) {
            this.freeBuffers.add(buffer);
        }
    }

}
