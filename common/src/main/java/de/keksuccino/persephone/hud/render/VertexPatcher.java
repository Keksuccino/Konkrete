package de.keksuccino.persephone.hud.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinBufferBuilder;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinByteBufferBuilder;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.system.MemoryUtil;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Applies a {@link PartTransform} to vertices that are already in the memory of a {@link BufferBuilder}.
 *
 * <p>That's faster than changing them on their way into the builder, and some mods write their vertices directly into its memory, so there is no other way for these.</p>
 */
final class VertexPatcher {

    private static final int MISSING = -1;

    private static final Map<VertexFormat, Layout> LAYOUTS = new IdentityHashMap<>();
    /** Space for one vertex while two of them change places. Only the render thread builds meshes, so one is enough. */
    private static long swapSpace;
    private static int swapSpaceSize;

    private VertexPatcher() {
    }

    /**
     * Changes all vertices that the builder got after it had the given number of vertices.
     *
     * @param move false if they already are at the right place
     */
    static void patch(@NotNull BufferBuilder builder, int firstVertex, @NotNull PartTransform transform, @NotNull FadeMode fadeMode, boolean move) {
        AccessorMixinBufferBuilder access = (AccessorMixinBufferBuilder)builder;
        int count = access.get_vertices_Persephone() - firstVertex;
        if (count <= 0) return;
        Layout layout = LAYOUTS.computeIfAbsent(access.get_format_Persephone(), Layout::of);
        int size = access.get_vertexSize_Persephone();
        AccessorMixinByteBufferBuilder buffer = (AccessorMixinByteBufferBuilder)access.get_buffer_Persephone();
        long end = buffer.get_pointer_Persephone() + buffer.get_writeOffset_Persephone();
        long start = end - ((long)count * size);
        if (move && transform.hasMovement() && (layout.position != MISSING)) {
            for (long vertex = start + layout.position; vertex < end; vertex += size) {
                float x = MemoryUtil.memGetFloat(vertex);
                float y = MemoryUtil.memGetFloat(vertex + Float.BYTES);
                MemoryUtil.memPutFloat(vertex, transform.transformX(x, y));
                MemoryUtil.memPutFloat(vertex + Float.BYTES, transform.transformY(x, y));
            }
        }
        if (transform.hasColor()) {
            for (int color : layout.colors) {
                for (long vertex = start + color; vertex < end; vertex += size) MemoryUtil.memPutInt(vertex, transform.transformColor(MemoryUtil.memGetInt(vertex), layout.hasOwnColors ? FadeMode.ALPHA : fadeMode));
            }
        }
        if (transform.isMirrored()) reverseFaces(start, count, size, access.get_primitiveTopology_Persephone());
    }

    /**
     * Brings the corners of mirrored faces back into the order that the GPU needs to see their front.
     */
    private static void reverseFaces(long start, int count, int size, @NotNull PrimitiveTopology topology) {
        int corners = switch (topology) {
            case QUADS -> 4;
            case TRIANGLES -> 3;
            default -> 0;
        };
        if (corners == 0) return;
        if (swapSpaceSize < size) {
            if (swapSpace != MemoryUtil.NULL) MemoryUtil.nmemFree(swapSpace);
            swapSpace = MemoryUtil.nmemAllocChecked(size);
            swapSpaceSize = size;
        }
        for (int i = 0; (i + corners) <= count; i += corners) {
            long second = start + ((long)(i + 1) * size);
            long last = start + ((long)((i + corners) - 1) * size);
            MemoryUtil.memCopy(second, swapSpace, size);
            MemoryUtil.memCopy(last, second, size);
            MemoryUtil.memCopy(swapSpace, last, size);
        }
    }

    /**
     * Where the values that have to get changed are in every vertex.
     *
     * @param position {@link #MISSING} if there is none that can get changed
     * @param hasOwnColors true if it's the format of a mod, like the one for the shapes of Persephone, which can have many colors. The shaders for these multiply the colors with their alpha on their own.
     */
    private record Layout(int position, @NotNull int[] colors, boolean hasOwnColors) {

        @NotNull
        private static Layout of(@NotNull VertexFormat format) {
            int position = MISSING;
            boolean vanillaColor = false;
            IntList colors = new IntArrayList();
            for (VertexFormatElement element : format.getElements()) {
                if (DefaultVertexFormat.POSITION_SEMANTIC_NAME.equals(element.name()) && (element.format() == GpuFormat.RGB32_FLOAT)) position = element.offset();
                // Nothing else than colors uses this format
                if (element.format() != GpuFormat.RGBA8_UNORM) continue;
                colors.add(element.offset());
                vanillaColor |= DefaultVertexFormat.COLOR_SEMANTIC_NAME.equals(element.name());
            }
            return new Layout(position, colors.toIntArray(), !vanillaColor);
        }

    }

}
