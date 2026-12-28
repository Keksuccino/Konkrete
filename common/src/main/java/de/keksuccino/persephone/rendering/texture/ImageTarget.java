package de.keksuccino.persephone.rendering.texture;

import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;

/**
 * Where the pixels of an {@link ImageTexture} go. Only exists so tests don't need a GPU.
 */
interface ImageTarget extends AutoCloseable {

    @NotNull
    Identifier getLocation();

    void write(@NotNull ByteBuffer pixels, int x, int y, int width, int height);

    @Override
    void close();

    @FunctionalInterface
    interface Factory {

        @NotNull ImageTarget create(int width, int height);

    }

}
