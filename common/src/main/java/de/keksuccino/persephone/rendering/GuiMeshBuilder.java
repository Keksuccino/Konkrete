package de.keksuccino.persephone.rendering;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexConsumer;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinBufferBuilder;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Knows the buffer that the GUI writes its vertices into right now.
 *
 * <p>Elements of the GUI only get a {@link VertexConsumer}. Normally, that is the buffer, but other mods can put their own consumer in front of it, for example to find out where something gets drawn. An element
 * that writes directly into the memory needs the real buffer then.</p>
 */
@ApiStatus.Internal
public final class GuiMeshBuilder {

    /** Only the render thread builds the GUI. */
    @Nullable
    private static BufferBuilder current;

    private GuiMeshBuilder() {
    }

    /**
     * @param builder NULL as soon as the element is done
     */
    public static void setCurrent(@Nullable BufferBuilder builder) {
        current = builder;
    }

    /**
     * Returns the buffer that the vertices of a consumer end up in. Still add the vertices to the consumer, so the other mods notice them.
     */
    @NotNull
    public static AccessorMixinBufferBuilder getBuffer(@NotNull VertexConsumer consumer) {
        if (consumer instanceof AccessorMixinBufferBuilder buffer) return buffer;
        if (current == null) throw new IllegalStateException("[PERSEPHONE] " + consumer.getClass().getName() + " doesn't write into the buffer of the GUI!");
        return (AccessorMixinBufferBuilder)current;
    }

}
