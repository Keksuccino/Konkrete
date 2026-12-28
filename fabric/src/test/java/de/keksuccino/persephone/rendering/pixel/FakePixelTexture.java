package de.keksuccino.persephone.rendering.pixel;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Keeps its pixels in an array instead of on the GPU and remembers every upload.
 */
final class FakePixelTexture implements PixelTexture {

    final int width;
    final int height;
    final List<Upload> uploads = new ArrayList<>();
    private final int[] pixels;
    private boolean closed;

    private FakePixelTexture(int width, int height) {
        this.width = width;
        this.height = height;
        this.pixels = new int[width * height];
    }

    int getPixel(int x, int y) {
        return this.pixels[(y * this.width) + x];
    }

    @Override
    public void upload(int @NotNull [] source, int sourceStart, int sourceWidth, int x, int y, int width, int height) {
        this.uploads.add(new Upload(x, y, width, height));
        for (int row = 0; row < height; row++) {
            System.arraycopy(source, sourceStart + (row * sourceWidth), this.pixels, ((y + row) * this.width) + x, width);
        }
    }

    @Override
    public void draw(@NotNull GuiGraphicsExtractor graphics, int x, int y, int width, int height, int u, int v, int regionWidth, int regionHeight, boolean flipX, boolean flipY, int tint) {
        throw new UnsupportedOperationException();
    }

    @Override
    public boolean isClosed() {
        return this.closed;
    }

    @Override
    public void close() {
        this.closed = true;
    }

    record Upload(int x, int y, int width, int height) {
    }

    static final class Factory implements PixelTexture.Factory {

        final List<FakePixelTexture> textures = new ArrayList<>();

        @Override
        @NotNull
        public PixelTexture create(@NotNull String name, int width, int height) {
            FakePixelTexture texture = new FakePixelTexture(width, height);
            this.textures.add(texture);
            return texture;
        }

    }

}
