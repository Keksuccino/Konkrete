package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.markdown.style.MarkdownImageScaling;
import de.keksuccino.persephone.markdown.style.MarkdownStyle;
import de.keksuccino.persephone.rendering.AspectRatio;
import de.keksuccino.persephone.rendering.GuiTextures;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Measures and draws images: the image itself, the frame around it and the caption below it.<br>
 * An image is never wider than the text area. That area is as wide as the renderer, or wider if a line doesn't fit into it, for example because of a table or a long word.
 * So the size of an image can depend on all other lines, and lines with images have to get measured last.
 */
final class MarkdownImagePainter {

    /** The width and height of an image that is not loaded. */
    private static final float PLACEHOLDER_SIZE = 10.0F;

    private MarkdownImagePainter() {
    }

    /**
     * Returns the thickness of the frame around an image, which is made of two lines.
     */
    private static float getFrameThickness(@NotNull MarkdownRenderer renderer) {
        return renderer.scaling.sized(renderer.style.imageFrameWidth.get()) * 2;
    }

    /**
     * Measures the image and its caption. Has to run before the line of the image gets measured, and after the width of all lines without images is known.
     */
    static void measure(@NotNull MarkdownRenderer renderer, @NotNull MarkdownImage image) {
        measure(renderer, image, renderer.getMeasuredWidth());
        image.caption = image.isLoaded() ? createCaption(renderer, image.altText) : null;
    }

    /**
     * Measures an image in the cell of a table, which has no caption. Tables can be wider than the text around them, so only the width of the renderer limits it.
     */
    static void measureInCell(@NotNull MarkdownRenderer renderer, @NotNull MarkdownImage image) {
        measure(renderer, image, renderer.wrapWidth);
    }

    private static void measure(@NotNull MarkdownRenderer renderer, @NotNull MarkdownImage image, float rendererWidth) {
        if (!image.isLoaded()) return;
        float available = Math.max(0.0F, rendererWidth - (renderer.scaling.padding() * 2) - (getFrameThickness(renderer) * 2));
        float width = image.textureWidth;
        if (renderer.style.imageScaling.get() == MarkdownImageScaling.WHOLE_MULTIPLE) width *= getWholeMultiple(image.textureWidth, available, renderer.style.imageMaxScale.get());
        image.width = Math.min(width, available);
        image.height = new AspectRatio(image.textureWidth, image.textureHeight).getHeightFor((int) image.width);
    }

    /**
     * Returns the biggest whole factor that keeps an image of the given width inside the available width, which is at least 1.
     */
    static int getWholeMultiple(float imageWidth, float availableWidth, float maxFactor) {
        return (int) Math.max(1.0F, Math.min((float) Math.floor(maxFactor), (float) Math.floor(availableWidth / imageWidth)));
    }

    /**
     * Returns the width of the image with its frame.
     */
    static float getWidth(@NotNull MarkdownRenderer renderer, @NotNull MarkdownImage image) {
        return image.isLoaded() ? (image.width + (getFrameThickness(renderer) * 2)) : PLACEHOLDER_SIZE;
    }

    /**
     * Returns the height of the image with its frame and its caption.
     */
    static float getHeight(@NotNull MarkdownRenderer renderer, @NotNull MarkdownImage image) {
        if (!image.isLoaded()) return PLACEHOLDER_SIZE;
        float height = image.height + (getFrameThickness(renderer) * 2);
        if (image.caption != null) {
            int lines = image.caption.lines().length;
            height += renderer.scaling.sized(renderer.style.imageCaptionGap.get()) + (lines * getCaptionLineHeight(renderer)) + ((lines - 1) * renderer.scaling.lineSpacing());
        }
        return height;
    }

    private static float getCaptionLineHeight(@NotNull MarkdownRenderer renderer) {
        return renderer.textFont.lineHeight() * renderer.scaling.bodyScale();
    }

    /**
     * Wraps the alternative text of an image into the lines that fit the text area.
     */
    @Nullable
    private static MarkdownImage.Caption createCaption(@NotNull MarkdownRenderer renderer, @NotNull String text) {
        float scale = renderer.scaling.bodyScale();
        if (!renderer.style.imageCaption.get() || text.trim().isEmpty() || (scale <= 0.0F)) return null;
        float available = (renderer.getMeasuredWidth() - (renderer.scaling.padding() * 2)) / scale;
        float spaceWidth = renderer.layout.getSpaceWidth();
        List<Component> lines = new ArrayList<>();
        List<Float> widths = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        float lineWidth = 0.0F;
        for (String word : text.trim().split(" +")) {
            float wordWidth = renderer.textFont.width(word);
            if (!line.isEmpty() && ((lineWidth + spaceWidth + wordWidth) > available)) {
                lines.add(Component.literal(line.toString()));
                widths.add(lineWidth);
                line.setLength(0);
                lineWidth = 0.0F;
            }
            if (!line.isEmpty()) {
                line.append(' ');
                lineWidth += spaceWidth;
            }
            line.append(word);
            lineWidth += wordWidth;
        }
        lines.add(Component.literal(line.toString()));
        widths.add(lineWidth);
        float[] widthArray = new float[widths.size()];
        for (int i = 0; i < widthArray.length; i++) widthArray[i] = widths.get(i);
        return new MarkdownImage.Caption(lines.toArray(new Component[0]), widthArray);
    }

    static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull MarkdownTextFragment fragment, @NotNull MarkdownImage image) {
        Identifier location = (image.isLoaded() && (image.texture != null)) ? image.texture.getTextureLocation() : null;
        if (location == null) return;
        MarkdownRenderer renderer = fragment.renderer;
        MarkdownStyle style = renderer.style;
        float lineThickness = renderer.scaling.sized(style.imageFrameWidth.get());
        float frame = lineThickness * 2;
        float width = image.width;
        float height = image.height;
        if (lineThickness > 0.0F) {
            MarkdownPaint.box(graphics, renderer, fragment.x, fragment.y, fragment.x + width + (frame * 2), fragment.y + height + (frame * 2), 0.0F, renderer.getRenderColor(style.imageFrameOuterColor));
            MarkdownPaint.box(graphics, renderer, fragment.x + lineThickness, fragment.y + lineThickness, fragment.x + width + frame + lineThickness, fragment.y + height + frame + lineThickness, 0.0F, renderer.getRenderColor(style.imageFrameInnerColor));
        }
        GuiTextures.blit(graphics, location, fragment.x + frame, fragment.y + frame, width, height, renderer.applyOpacity(0xFFFFFFFF));
        if (image.caption != null) renderCaption(graphics, fragment, image.caption, fragment.y + height + (frame * 2) + renderer.scaling.sized(style.imageCaptionGap.get()));
    }

    /**
     * Draws the lines of the caption. They share the text area with the image and are aligned the way the line of the image is.
     */
    private static void renderCaption(@NotNull GuiGraphicsExtractor graphics, @NotNull MarkdownTextFragment fragment, @NotNull MarkdownImage.Caption caption, float y) {
        MarkdownRenderer renderer = fragment.renderer;
        MarkdownScaling scaling = renderer.scaling;
        float scale = scaling.bodyScale();
        float textAreaX = renderer.x + scaling.padding();
        float textAreaWidth = renderer.getMeasuredWidth() - (scaling.padding() * 2);
        MarkdownAlignment alignment = (fragment.line != null) ? fragment.line.alignment : MarkdownAlignment.LEFT;
        int color = renderer.getRenderColor(renderer.style.imageCaptionColor);
        for (int i = 0; i < caption.lines().length; i++) {
            float free = Math.max(0.0F, textAreaWidth - (caption.widths()[i] * scale));
            float offset = (alignment == MarkdownAlignment.CENTERED) ? (free / 2) : (alignment == MarkdownAlignment.RIGHT) ? free : 0.0F;
            graphics.pose().pushMatrix();
            try {
                graphics.pose().translate(scaling.snapX(textAreaX + scaling.snapOffset(offset)), y);
                graphics.pose().scale(scale, scale);
                renderer.textFont.draw(graphics, caption.lines()[i], 0.0F, 0.0F, color, renderer.textFont.hasShadow());
            } finally {
                graphics.pose().popMatrix();
            }
            y += getCaptionLineHeight(renderer) + scaling.lineSpacing();
        }
    }

}
