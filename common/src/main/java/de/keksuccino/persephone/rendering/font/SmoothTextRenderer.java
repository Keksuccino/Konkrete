package de.keksuccino.persephone.rendering.font;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Draws and measures text with a {@link SmoothFont} in a single call, like {@code graphics.text} does it for Minecraft's font:
 *
 * <pre>{@code
 * SmoothTextRenderer.render(graphics, SmoothFonts.NOTO_SANS, "Hello!", x, y, 0xFFFFFFFF, 10.0F, true);
 * float width = SmoothTextRenderer.getWidth(SmoothFonts.NOTO_SANS, "Hello!", 10.0F);
 * }</pre>
 *
 * <p>Fonts remember the layouts of recently used texts, so calling this for the same text in every frame is fast. Use {@link SmoothText} for text that people can click on or edit, and for long texts.</p>
 *
 * <p>Languages like Arabic get put into the right order here, so strings and components always work. A {@link FormattedCharSequence} already has to be in the order it gets drawn in, like the ones from {@link Component#getVisualOrderText()}.
 * Wrapping and shortening one with such a language would cut off the wrong end, because nobody knows anymore how it gets read.</p>
 *
 * <p>{@link SmoothFonts#NOTO_SANS} comes with Persephone and has nearly all languages and emojis. Own fonts can use it for the characters they don't have, see {@link SmoothFont.Builder#fallbackToNotoSans()}.</p>
 *
 * <p>Line breaks start new lines and strings can contain formatting codes, except if the {@link TextSettings} say something else. Colors are in the ARGB format, so {@code 0xFFFFFF} is invisible.
 * The Y position is the top of the first line, and {@link SmoothFont#getCenteredLineY(float, float)} finds the right one for centered labels. All sizes are in GUI units. Only works in the main thread.</p>
 */
public final class SmoothTextRenderer {

    private SmoothTextRenderer() {
    }

    // ---------------------------------------- Drawing ----------------------------------------

    public static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull String text, float x, float y, int color, float size, boolean shadow) {
        render(graphics, font, font.layouts().get(text, LayoutOptions.MULTILINE, true), x, y, color, size, shadow);
    }

    public static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull Component text, float x, float y, int color, float size, boolean shadow) {
        render(graphics, font, font.layouts().get(text, LayoutOptions.MULTILINE), x, y, color, size, shadow);
    }

    public static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull FormattedCharSequence text, float x, float y, int color, float size, boolean shadow) {
        render(graphics, font, font.layouts().get(text, LayoutOptions.MULTILINE), x, y, color, size, shadow);
    }

    private static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull GlyphLayout layout, float x, float y, int color, float size, boolean shadow) {
        TextPainter.drawText(graphics, font, layout, x, y, color, size, 0.0F, TextAlignment.LEFT, shadow, 0.0F, 0);
    }

    public static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull String text, float x, float y, int color, @NotNull TextSettings settings) {
        render(graphics, font, font.layouts().get(text, settings.layoutOptions(), settings.hasFormattingCodes()), x, y, color, settings);
    }

    public static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull Component text, float x, float y, int color, @NotNull TextSettings settings) {
        render(graphics, font, font.layouts().get(text, settings.layoutOptions()), x, y, color, settings);
    }

    public static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull FormattedCharSequence text, float x, float y, int color, @NotNull TextSettings settings) {
        render(graphics, font, font.layouts().get(text, settings.layoutOptions()), x, y, color, settings);
    }

    private static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull GlyphLayout layout, float x, float y, int color, @NotNull TextSettings settings) {
        TextPainter.drawText(graphics, font, layout, x, y, color, settings.getSize(), settings.getLineSpacing(), settings.getAlignment(), settings.hasShadow(), settings.getOutlineWidth(), settings.getOutlineColor());
    }

    /**
     * Draws a single character, centered in an area and as big as possible without changing its aspect ratio. Only the visible part of the character counts, which makes this the right way to draw icons.
     */
    public static void renderIcon(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, int codepoint, float x, float y, float width, float height, int color, boolean shadow) {
        FontFamily family = font.family();
        IconGlyph icon = (family != null) ? family.findIcon(codepoint) : null;
        if (icon != null) TextPainter.drawIcon(graphics, family, icon, x, y, width, height, color, shadow);
    }

    // ---------------------------------------- Measuring ----------------------------------------

    /** The width of the widest line. */
    public static float getWidth(@NotNull SmoothFont font, @NotNull String text, float size) {
        return font.layouts().get(text, LayoutOptions.MULTILINE, true).width * size;
    }

    /** The width of the widest line. */
    public static float getWidth(@NotNull SmoothFont font, @NotNull Component text, float size) {
        return font.layouts().get(text, LayoutOptions.MULTILINE).width * size;
    }

    /** The width of the widest line. */
    public static float getWidth(@NotNull SmoothFont font, @NotNull FormattedCharSequence text, float size) {
        return font.layouts().get(text, LayoutOptions.MULTILINE).width * size;
    }

    /** The width of the widest line. */
    public static float getWidth(@NotNull SmoothFont font, @NotNull String text, @NotNull TextSettings settings) {
        return font.layouts().get(text, settings.layoutOptions(), settings.hasFormattingCodes()).width * settings.getSize();
    }

    /** The width of the widest line. */
    public static float getWidth(@NotNull SmoothFont font, @NotNull Component text, @NotNull TextSettings settings) {
        return font.layouts().get(text, settings.layoutOptions()).width * settings.getSize();
    }

    /** The width of the widest line. */
    public static float getWidth(@NotNull SmoothFont font, @NotNull FormattedCharSequence text, @NotNull TextSettings settings) {
        return font.layouts().get(text, settings.layoutOptions()).width * settings.getSize();
    }

    /** 0 if the text is empty. Use {@link SmoothFont#getLineHeight(float)} for the height of a single line. */
    public static float getHeight(@NotNull SmoothFont font, @NotNull String text, float size) {
        return font.layouts().get(text, LayoutOptions.MULTILINE, true).lineCount * font.getLineHeight(size);
    }

    /** 0 if the text is empty. Use {@link SmoothFont#getLineHeight(float)} for the height of a single line. */
    public static float getHeight(@NotNull SmoothFont font, @NotNull Component text, float size) {
        return font.layouts().get(text, LayoutOptions.MULTILINE).lineCount * font.getLineHeight(size);
    }

    // ---------------------------------------- Wrapping ----------------------------------------

    /**
     * Same as {@link #wrap(SmoothFont, List, float, float)}, for a single component.
     */
    @NotNull
    public static List<Component> wrap(@NotNull SmoothFont font, @NotNull Component text, float size, float maxWidth) {
        return LogicalText.of(text, new LayoutOptions(true, 0.0F, Math.max(0.0F, maxWidth) / size, 0)).split(font);
    }

    /**
     * Wraps components into lines that fit into a width, for everything that needs a separate component for every line. {@link TextSettings.Builder#maxWidth(float)} is faster if the text only gets drawn.
     * Lines break at spaces if possible, which are gone then, and never inside of emojis. Everything in the styles stays, like click events.
     *
     * <p>Every line is a text of its own then, like the ones Minecraft wraps. In languages like Arabic, a line that starts with a word of another language can have another order than in the whole text, and letters aren't connected
     * anymore where a word had to break. {@link TextSettings.Builder#maxWidth(float)} knows the whole text, so it doesn't have these limits.</p>
     *
     * @param maxWidth 0 for no limit
     * @return at least one line for every component. Empty lines are empty components, so they have a height of 0.
     */
    @NotNull
    public static List<Component> wrap(@NotNull SmoothFont font, @NotNull List<? extends Component> texts, float size, float maxWidth) {
        List<Component> lines = new ArrayList<>(texts.size());
        for (Component text : texts) {
            lines.addAll(wrap(font, text, size, maxWidth));
        }
        return lines;
    }

}
