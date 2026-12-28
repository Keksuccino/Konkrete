package de.keksuccino.persephone.rendering.font;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.NotNull;

/**
 * Minecraft's own font, for everything a smooth font can't draw.
 *
 * <p>Its characters are made of pixels. At the text size {@value #PIXEL_SIZE}, every pixel is exactly one GUI unit big, and its letters are about as big as the ones of most smooth fonts at the same size.</p>
 */
final class MinecraftFont {

    static final float PIXEL_SIZE = 10.0F;
    /** The distance from the top of the text to its baseline, in pixels of the font. */
    static final float BASELINE = 7.0F;
    /** Capital letters fill the upper 7 of 9 rows, letters like "x" 5 of them. The underline is in the last row, the strikethrough in the 4th one. */
    static final FontMetrics METRICS = new FontMetrics(PIXEL_SIZE, 9.0F, BASELINE, 7.0F, 2.0F, 1.0F, 1.0F, -3.5F, 1.0F, 0.7F, 0.5F);

    private MinecraftFont() {
    }

    static float advance(int codepoint, @NotNull Style style) {
        return Minecraft.getInstance().font.getSplitter().stringWidth(FormattedCharSequence.codepoint(codepoint, style)) / PIXEL_SIZE;
    }

    /**
     * @param y the top of the text
     */
    static void draw(@NotNull GuiGraphicsExtractor graphics, @NotNull FormattedCharSequence text, float x, float y, float size, int color, boolean shadow) {
        float scale = size / PIXEL_SIZE;
        graphics.pose().pushMatrix();
        graphics.pose().translate(x, y);
        if (scale != 1.0F) graphics.pose().scale(scale, scale);
        graphics.text(Minecraft.getInstance().font, text, 0, 0, color, shadow);
        graphics.pose().popMatrix();
    }

    /**
     * Draws the text 8 times around its position, like vanilla does it for glowing signs.
     */
    static void drawOutline(@NotNull GuiGraphicsExtractor graphics, @NotNull FormattedCharSequence text, float x, float y, float size, int color, float width) {
        FormattedCharSequence outline = sink -> text.accept((index, style, codepoint) -> sink.accept(index, style.withColor(color & 0xFFFFFF).withoutShadow(), codepoint));
        for (int offsetX = -1; offsetX <= 1; offsetX++) {
            for (int offsetY = -1; offsetY <= 1; offsetY++) {
                if ((offsetX != 0) || (offsetY != 0)) draw(graphics, outline, x + (offsetX * width), y + (offsetY * width), size, color, false);
            }
        }
    }

}
