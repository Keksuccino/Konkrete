package de.keksuccino.persephone.rendering.font;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.FilterMode;
import de.keksuccino.persephone.rendering.texture.WritableGpuTexture;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.system.MemoryUtil;
import java.nio.ByteBuffer;
import java.util.Locale;

final class GpuGlyphTexture implements GlyphTexture {

    private static final int CLEARED_ROWS_AT_ONCE = 64;
    private static int nextId;

    private final WritableGpuTexture texture;
    private final TextureSetup setup;

    GpuGlyphTexture(@NotNull String fontName, int size) {
        Identifier location = Identifier.fromNamespaceAndPath("persephone", "font_atlas/" + fontName.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_.-]", "_") + "_" + nextId++);
        this.texture = new WritableGpuTexture(location, size, size, GpuFormat.RGBA8_UNORM, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        this.clear(size);
        TextureResources resources = this.texture.getResources();
        this.setup = TextureSetup.singleTexture(resources.textureView(), resources.sampler());
    }

    /**
     * The content of a new texture is undefined, but rotated text also blends in the pixels right next to a glyph. They have to be a transparent white, because any other color would be visible at the edges.
     */
    private void clear(int size) {
        ByteBuffer pixels = MemoryUtil.memAlloc(size * CLEARED_ROWS_AT_ONCE * 4);
        try {
            for (int i = 0; i < pixels.capacity(); i += 4) {
                pixels.put(i, (byte)0xFF).put(i + 1, (byte)0xFF).put(i + 2, (byte)0xFF).put(i + 3, (byte)0);
            }
            for (int y = 0; y < size; y += CLEARED_ROWS_AT_ONCE) {
                int rows = Math.min(CLEARED_ROWS_AT_ONCE, size - y);
                this.texture.write(pixels.slice(0, size * rows * 4), 0, y, size, rows);
            }
        } finally {
            MemoryUtil.memFree(pixels);
        }
    }

    @Override
    public void write(@NotNull ByteBuffer rgba, int x, int y, int width, int height) {
        this.texture.write(rgba, x, y, width, height);
    }

    @Override
    @NotNull
    public TextureSetup setup() {
        return this.setup;
    }

    @Override
    public void close() {
        this.texture.close();
    }

}
