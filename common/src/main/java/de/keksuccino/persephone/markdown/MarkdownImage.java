package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.rendering.texture.RenderableTexture;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * An image of the text, and the sizes {@link MarkdownImagePainter} measured for it.
 */
final class MarkdownImage {

    final String source;
    /** Empty if the image has no alternative text. */
    final String altText;
    /** What the loader returned the last time it got asked. */
    @Nullable
    RenderableTexture texture = null;
    /** The size of the texture the lines got measured with. Both are 0 until the image is loaded. */
    int textureWidth = 0;
    int textureHeight = 0;
    /** The size the image gets drawn with, without its frame. */
    float width = 0.0F;
    float height = 0.0F;
    /** The alternative text, wrapped into the lines it shows as below the image. NULL if nothing shows below it. */
    @Nullable
    Caption caption = null;

    MarkdownImage(@NotNull String source, @NotNull String altText) {
        this.source = source;
        this.altText = altText;
    }

    /**
     * Asks the loader for the texture. Textures load in other threads, so the size can change at any moment. The lines only get measured with the size that got remembered here, so they always notice it when it changes.
     *
     * @return If the texture has another size now, which makes the line of the image outdated.
     */
    boolean update(@NotNull MarkdownImageLoader loader) {
        this.texture = loader.getImage(this.source);
        int width = (this.texture != null) ? this.texture.getWidth() : 0;
        int height = (this.texture != null) ? this.texture.getHeight() : 0;
        if ((width <= 0) || (height <= 0)) {
            width = 0;
            height = 0;
        }
        if ((width == this.textureWidth) && (height == this.textureHeight)) return false;
        this.textureWidth = width;
        this.textureHeight = height;
        return true;
    }

    boolean isLoaded() {
        return this.textureWidth > 0;
    }

    /**
     * @param lines The lines of the caption.
     * @param widths The width of every line, in pixels of text at its normal size.
     */
    record Caption(@NotNull Component[] lines, float[] widths) {
    }

}
