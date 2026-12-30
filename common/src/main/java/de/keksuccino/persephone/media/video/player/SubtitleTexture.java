package de.keksuccino.persephone.media.video.player;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import de.keksuccino.persephone.media.video.player.SubtitleUpdate.Region;
import de.keksuccino.persephone.rendering.GuiTextures;
import de.keksuccino.persephone.rendering.texture.TextureReleaser;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector4f;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Shows the subtitles of a player. The texture is as large as the {@link SubtitleCanvas}, mostly transparent, and its colors are multiplied with their alpha already. It gets created for the first visible subtitles and
 * stays until {@link #clear()}.<br><br>
 *
 * The thread of the {@link SubtitleWorker} writes the pixels directly into the memory of {@link Buffer}s. At the right moment, the render thread tells the GPU to copy them into the texture.
 * Everything that isn't part of {@link SubtitleSink} belongs to the render thread.
 */
final class SubtitleTexture implements SubtitleSink {

    /** Enough for the next few pictures, and the ones that the GPU still reads. */
    private static final int MAX_BUFFERS = 8;
    /** Sizes get rounded up to a multiple of this, so a line of text that is a bit longer doesn't need a new buffer. */
    private static final int BUFFER_STEP = 256 * 1024;
    private static final int TEXTURE_USAGE = GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT;
    private static final long MAX_UNUSED_NANOS = 10_000_000_000L;
    private static final Vector4f TRANSPARENT = new Vector4f(0.0F);
    private static final Set<SubtitleTexture> OPEN_TEXTURES = ConcurrentHashMap.newKeySet();

    private final String label;

    /** Held while pixels get copied. Always gets locked before {@link #lock}. */
    private final Object stageLock = new Object();
    private final Object lock = new Object();
    // Guarded by the lock
    private final SubtitleQueue<Buffer> queue = new SubtitleQueue<>();
    private final List<Buffer> freeBuffers = new ArrayList<>();
    /** How many bytes somebody needs, 0 if there are enough buffers. */
    private int missingSize;
    private boolean cleared;
    private boolean closed;

    // Only for the render thread
    private final List<Buffer> buffers = new ArrayList<>();
    private boolean freed;
    @Nullable
    private GpuTexture texture;
    @Nullable
    private GpuTextureView textureView;
    private List<Region> images = List.of();

    SubtitleTexture(@NotNull String label) {
        TextureReleaser.prepare();
        this.label = label;
        OPEN_TEXTURES.add(this);
    }

    // -------- For the thread that draws the subtitles --------

    @Override
    public boolean stage(@NotNull SubtitleMoment moment, @NotNull SubtitleUpdate update, @NotNull List<SubtitleImage> images) {
        int size = update.getSize() * Integer.BYTES;
        synchronized (this.stageLock) {
            Buffer buffer = null;
            synchronized (this.lock) {
                // Nobody sees it anymore, so it doesn't have to wait for memory either
                if (this.closed) return true;
                if (size > 0) {
                    buffer = this.takeFreeBuffer(size);
                    if (buffer == null) {
                        this.missingSize = size;
                        return false;
                    }
                }
            }
            if (buffer != null) buffer.write(update, images);
            synchronized (this.lock) {
                if (!this.closed) this.queue.add(moment, update, buffer);
            }
            return true;
        }
    }

    /** Needs the lock. */
    @Nullable
    private Buffer takeFreeBuffer(int size) {
        Buffer best = null;
        for (Buffer buffer : this.freeBuffers) {
            if ((buffer.getSize() >= size) && ((best == null) || (buffer.getSize() < best.getSize()))) best = buffer;
        }
        if (best != null) this.freeBuffers.remove(best);
        return best;
    }

    @Override
    public void clear() {
        synchronized (this.lock) {
            this.queue.clear(this.freeBuffers::add);
            this.missingSize = 0;
            this.cleared = true;
        }
        // Normally the next update does it, but there is none while nobody looks at the video
        TextureReleaser.run(this::freeCleared);
    }

    // -------- For the render thread --------

    /**
     * Shows what belongs to the moment. Has to get called right before the game renders a frame, at {@link de.keksuccino.persephone.lifecycle.ClientHooks#RENDER_START}. That's after the GUI got
     * collected, but before anything gets drawn. No render pass may be open.
     *
     * @return If something changed.
     */
    boolean update(@NotNull SubtitleMoment current) {
        RenderSystem.assertOnRenderThread();
        List<SubtitleQueue.Entry<Buffer>> due;
        boolean changed;
        synchronized (this.lock) {
            if (this.closed) return false;
            // Comes first, because everything that is in the queue got staged after it
            changed = this.freeCleared();
            boolean full = (this.missingSize > 0) && this.freeBuffers.isEmpty() && (this.buffers.size() >= MAX_BUFFERS);
            due = this.queue.takeDue(current, full, this.freeBuffers::add);
            this.closeUnusedBuffers();
            this.createMissingBuffer();
        }
        for (SubtitleQueue.Entry<Buffer> entry : due) this.apply(entry.update(), entry.memory());
        return changed || !due.isEmpty();
    }

    /**
     * After a large sign, there are often only small lines of text again. Needs the lock.
     */
    private void closeUnusedBuffers() {
        long now = System.nanoTime();
        for (int i = this.freeBuffers.size() - 1; i >= 0; i--) {
            if ((now - this.freeBuffers.get(i).lastUseNanos) >= MAX_UNUSED_NANOS) this.closeBuffer(this.freeBuffers.remove(i));
        }
    }

    private void closeBuffer(@NotNull Buffer buffer) {
        this.buffers.remove(buffer);
        buffer.close();
    }

    /** Needs the lock. */
    private void createMissingBuffer() {
        if (this.missingSize <= 0) return;
        if (this.buffers.size() >= MAX_BUFFERS) {
            // All free ones are too small. If there is none, the GPU gives one back soon
            if (this.freeBuffers.isEmpty()) return;
            this.closeBuffer(this.freeBuffers.remove(0));
        }
        int size = ((this.missingSize + BUFFER_STEP - 1) / BUFFER_STEP) * BUFFER_STEP;
        // Comes first, so it doesn't fail again in every frame if there is no memory
        this.missingSize = 0;
        Buffer buffer = new Buffer(this.label, size);
        this.buffers.add(buffer);
        this.freeBuffers.add(buffer);
    }

    private void apply(@NotNull SubtitleUpdate update, @Nullable Buffer buffer) {
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        SubtitleCanvas canvas = update.canvas();
        if ((this.texture != null) && ((this.texture.getWidth(0) != canvas.width()) || (this.texture.getHeight(0) != canvas.height()))) this.freeTexture();
        boolean empty = update.complete();
        // It can take minutes until the first subtitles come, so there is no texture before that
        if ((this.texture == null) && (buffer != null)) {
            this.texture = RenderSystem.getDevice().createTexture(this.label, TEXTURE_USAGE, GpuFormat.RGBA8_UNORM, canvas.width(), canvas.height(), 1, 1);
            this.textureView = RenderSystem.getDevice().createTextureView(this.texture);
            empty = true;
        }
        if (empty && (this.texture != null)) encoder.clearColorTexture(this.texture, TRANSPARENT);
        if (buffer != null) {
            buffer.unmap();
            buffer.copyRegions(encoder, update.regions(), this.texture);
            RenderSystem.queueFencedTask(() -> this.recycle(buffer));
        }
        this.images = update.images();
    }

    /**
     * Gets called on the render thread when the GPU doesn't need the buffer anymore.
     */
    private void recycle(@NotNull Buffer buffer) {
        if (buffer.isClosed()) return;
        try {
            buffer.map();
        } catch (RuntimeException ex) {
            // Nobody catches it here, so it would crash the game. The next subtitles get a new buffer
            synchronized (this.lock) {
                this.closeBuffer(buffer);
            }
            return;
        }
        synchronized (this.lock) {
            this.freeBuffers.add(buffer);
        }
    }

    /**
     * Draws the subtitles into the GUI. If they got made for another size, which can happen for a moment after a change, they get scaled.
     *
     * @param color Gets multiplied with the subtitles, ARGB.
     */
    void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, float width, float height, int color) {
        if (this.images.isEmpty() || (this.textureView == null)) return;
        float textureWidth = this.textureView.getWidth(0);
        float textureHeight = this.textureView.getHeight(0);
        int multipliedColor = multiplyAlpha(color);
        for (Region image : this.images) {
            float minU = image.x() / textureWidth;
            float maxU = (image.x() + image.width()) / textureWidth;
            float minV = image.y() / textureHeight;
            float maxV = (image.y() + image.height()) / textureHeight;
            GuiTextures.blit(graphics, GuiPipeline.TEXTURED_PREMULTIPLIED_ALPHA, this.textureView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR), x + (minU * width), y + (minV * height), x + (maxU * width), y + (maxV * height), minU, maxU, minV, maxV, multipliedColor);
        }
    }

    private static int multiplyAlpha(int color) {
        int alpha = color >>> 24;
        int red = (((color >> 16) & 0xFF) * alpha) / 255;
        int green = (((color >> 8) & 0xFF) * alpha) / 255;
        int blue = ((color & 0xFF) * alpha) / 255;
        return (alpha << 24) | (red << 16) | (green << 8) | blue;
    }

    /**
     * Where there is something visible in the texture.
     */
    @NotNull
    List<Region> getImages() {
        return this.images;
    }

    /**
     * Returns NULL if there is nothing to show.
     */
    @Nullable
    GpuTextureView getTextureView() {
        return this.images.isEmpty() ? null : this.textureView;
    }

    // -------- Closing --------

    /**
     * Frees everything at the start of the next frame. Works on any thread. Closing it again does nothing.
     */
    void close() {
        // Never frees right away, because the GUI of the current frame may have picked up the texture already and draws it later
        if (this.markClosed()) TextureReleaser.run(this::free);
    }

    /**
     * Frees all textures before it returns. Only for the render thread, and only when nothing gets drawn anymore. The threads of the players write into memory that belongs to the graphics driver, so this waits for running calls and
     * stops all later ones, see {@link VideoTexture#closeAllNow()}.
     */
    static void closeAllNow() {
        for (SubtitleTexture texture : OPEN_TEXTURES) {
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
            this.queue.clear(buffer -> {});
            return true;
        }
    }

    private void free() {
        if (this.freed) return;
        this.freed = true;
        OPEN_TEXTURES.remove(this);
        this.images = List.of();
        if (this.textureView != null) this.textureView.close();
        if (this.texture != null) this.texture.close();
        this.textureView = null;
        this.texture = null;
        synchronized (this.stageLock) {
            this.buffers.forEach(Buffer::close);
            this.buffers.clear();
            synchronized (this.lock) {
                this.freeBuffers.clear();
            }
        }
    }

    /**
     * Frees everything from before the last {@link #clear()}. What got staged since then stays.
     *
     * @return If something visible is gone.
     */
    private boolean freeCleared() {
        synchronized (this.lock) {
            if (!this.cleared || this.closed) return false;
            this.cleared = false;
            this.freeBuffers.forEach(this::closeBuffer);
            this.freeBuffers.clear();
            boolean visible = !this.images.isEmpty();
            this.images = List.of();
            this.freeTexture();
            return visible;
        }
    }

    private void freeTexture() {
        GpuTexture oldTexture = this.texture;
        GpuTextureView oldView = this.textureView;
        this.texture = null;
        this.textureView = null;
        if (oldTexture == null) return;
        // The GUI of the current frame may have picked up the old texture already and draws it later
        TextureReleaser.run(() -> {
            oldView.close();
            oldTexture.close();
        });
    }

    /**
     * Memory for the pixels of one update.
     */
    private static final class Buffer extends StagingBuffer {

        private long lastUseNanos = System.nanoTime();

        private Buffer(@NotNull String label, int size) {
            super(label, size);
        }

        private void write(@NotNull SubtitleUpdate update, @NotNull List<SubtitleImage> images) {
            this.lastUseNanos = System.nanoTime();
            // The lowest byte is red, and has to be the first one in the memory
            update.write(images, this.getMemory().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer());
        }

        /**
         * Tells the GPU to copy the regions of the update into the texture. The buffer must not be mapped.
         */
        private void copyRegions(@NotNull CommandEncoder encoder, @NotNull List<Region> regions, @NotNull GpuTexture texture) {
            long offset = 0L;
            for (Region region : regions) {
                long length = (long) region.width() * region.height() * Integer.BYTES;
                encoder.copyBufferToTexture(this.slice(offset, length), 0, 0, region.width(), region.height(), texture, region.x(), region.y(), region.width(), region.height(), 0, 0);
                offset += length;
            }
        }

    }

}
