package de.keksuccino.persephone.rendering.pixel;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.rendering.GuiTextures;
import de.keksuccino.persephone.rendering.texture.DynamicGpuTexture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.system.MemoryUtil;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Creates the textures for pixel art and closes the ones that nobody draws anymore, for example because their owner is gone without closing them.
 */
final class PixelTextures {

    private static final long CHECK_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(2L);
    /** About 20 seconds */
    private static final int MAX_UNUSED_CHECKS = 10;

    private static final List<GameTexture> TEXTURES = new ArrayList<>();
    private static int nextId;
    private static long lastCheckNanos = System.nanoTime();

    static {
        ClientHooks.TICK_END.register(PixelTextures::closeUnused);
    }

    private PixelTextures() {
    }

    /**
     * @param name Only for debugging.
     */
    @NotNull
    static PixelTexture create(@NotNull String name, int width, int height) {
        Identifier location = Identifier.fromNamespaceAndPath("persephone", "pixel/" + name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_") + "_" + (nextId++));
        GameTexture texture = new GameTexture(new DynamicGpuTexture(location, new NativeImage(width, height, true), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST)));
        TEXTURES.add(texture);
        return texture;
    }

    private static void closeUnused() {
        long nanos = System.nanoTime();
        if ((nanos - lastCheckNanos) < CHECK_INTERVAL_NANOS) return;
        lastCheckNanos = nanos;
        PixelAtlas.get().removeUnused();
        TEXTURES.removeIf(texture -> {
            if (++texture.unusedChecks > MAX_UNUSED_CHECKS) texture.close();
            return texture.isClosed();
        });
    }

    private static final class GameTexture implements PixelTexture {

        private final DynamicGpuTexture texture;
        private int unusedChecks;

        private GameTexture(@NotNull DynamicGpuTexture texture) {
            this.texture = texture;
        }

        @Override
        public void upload(int @NotNull [] source, int sourceStart, int sourceWidth, int x, int y, int width, int height) {
            if (this.isClosed()) return;
            NativeImage pixels = this.texture.getPixels();
            // This writes directly into the memory of the image, so wrong positions would destroy something else instead of failing
            if ((x < 0) || (y < 0) || (width < 0) || (height < 0) || (width > (pixels.getWidth() - x)) || (height > (pixels.getHeight() - y))) {
                throw new IllegalArgumentException("The area " + x + ", " + y + ", " + width + "x" + height + " is outside of the texture");
            }
            for (int row = 0; row < height; row++) {
                int sourceIndex = sourceStart + (row * sourceWidth);
                long target = pixels.getPointer() + ((((long)(y + row) * pixels.getWidth()) + x) * 4L);
                for (int column = 0; column < width; column++) {
                    MemoryUtil.memPutInt(target + (column * 4L), ARGB.toABGR(source[sourceIndex + column]));
                }
            }
            this.texture.upload(x, y, width, height);
        }

        @Override
        public void draw(@NotNull GuiGraphicsExtractor graphics, int x, int y, int width, int height, int u, int v, int regionWidth, int regionHeight, boolean flipX, boolean flipY, int tint) {
            if (this.isClosed()) return;
            this.unusedChecks = 0;
            float textureWidth = this.texture.getWidth();
            float textureHeight = this.texture.getHeight();
            float left = u / textureWidth;
            float right = (u + regionWidth) / textureWidth;
            float top = v / textureHeight;
            float bottom = (v + regionHeight) / textureHeight;
            TextureResources resources = this.texture.getResources();
            GuiTextures.blit(graphics, GuiPipeline.TEXTURED, resources.textureView(), resources.sampler(), x, y, x + width, y + height, flipX ? right : left, flipX ? left : right, flipY ? bottom : top, flipY ? top : bottom, tint);
        }

        @Override
        public boolean isClosed() {
            return this.texture.isClosed();
        }

        @Override
        public void close() {
            this.texture.close();
        }

    }

}
