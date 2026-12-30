package de.keksuccino.persephone.media.video.player;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import de.keksuccino.persephone.util.CloseableUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.ByteBuffer;

/**
 * Memory that the CPU writes and the GPU reads. While it's mapped, any thread can write into it, so the render thread only has to tell the GPU to fetch the pixels. Everything else has to happen on the render thread.
 */
abstract class StagingBuffer {

    private static final int USAGE = GpuBuffer.USAGE_MAP_WRITE | GpuBuffer.USAGE_HINT_CLIENT_STORAGE | GpuBuffer.USAGE_COPY_SRC;

    private final int size;
    private final GpuBuffer buffer;
    /** NULL while the GPU reads the buffer. */
    @Nullable
    private GpuBufferSlice.MappedView mapping;

    /**
     * Creates a mapped buffer.
     *
     * @param size In bytes.
     */
    protected StagingBuffer(@NotNull String label, int size) {
        this.size = size;
        this.buffer = RenderSystem.getDevice().createBuffer(() -> label + " staging", USAGE, size);
        try {
            this.map();
        } catch (RuntimeException ex) {
            CloseableUtils.closeAfterProblem(this.buffer, ex);
            throw ex;
        }
    }

    /**
     * Only while the buffer is mapped.
     */
    @NotNull
    protected ByteBuffer getMemory() {
        return this.mapping.data();
    }

    @NotNull
    protected GpuBufferSlice slice(long offset, long length) {
        return this.buffer.slice(offset, length);
    }

    /**
     * In bytes.
     */
    int getSize() {
        return this.size;
    }

    /**
     * Makes the memory writable. The GPU must have finished everything that reads the buffer.
     */
    void map() {
        this.mapping = this.buffer.map(false, true);
    }

    void unmap() {
        if (this.mapping != null) this.mapping.close();
        this.mapping = null;
    }

    boolean isClosed() {
        return this.buffer.isClosed();
    }

    void close() {
        this.unmap();
        this.buffer.close();
    }

}
