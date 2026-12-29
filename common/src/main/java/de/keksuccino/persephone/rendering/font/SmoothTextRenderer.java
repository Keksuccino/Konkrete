package de.keksuccino.persephone.rendering.font;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Draws and measures text with a {@link SmoothFont} in a single call, like {@code graphics.text} does it for Minecraft's font. This is the easiest way for labels and everything else that only gets
 * drawn. Use {@link SmoothText} for text that people can click on or edit, and for long texts.
 *
 * <pre>{@code
 * SmoothTextRenderer.render(graphics, SmoothFonts.NOTO_SANS, "Hello!", x, y, 0xFFFFFFFF, 10.0F, true);
 * float width = SmoothTextRenderer.getWidth(SmoothFonts.NOTO_SANS, "Hello!", 10.0F);
 * }</pre>
 *
 * <p>Fonts remember the layouts of recently used texts, so drawing and measuring the same text in every frame is fast. Don't keep widths and heights for longer, or calculate them again when
 * {@link SmoothFont#getRevision()} changes. Some characters load in the background and have another width until then.</p>
 *
 * <p>Strings and components work in all languages, also in the ones that get read from right to left, like Arabic. A {@link FormattedCharSequence} already has to be in the order it gets drawn in,
 * like the ones from {@link Component#getVisualOrderText()}. Wrapping and shortening one with such a language would cut off the wrong end, because nobody knows anymore how it gets read. So always use
 * the component if you have it.</p>
 *
 * <p>{@link SmoothFonts#NOTO_SANS} comes with Persephone and has most languages and emojis. Own fonts can use it for the characters they don't have, see
 * {@link SmoothFont.Builder#fallbackToNotoSans()}.</p>
 *
 * <p>Line breaks start new lines and strings can contain formatting codes, except if the {@link TextSettings} say something else. All sizes and positions are in GUI units, and colors are in the ARGB
 * format. Only works in the main thread.</p>
 */
public final class SmoothTextRenderer {

    private SmoothTextRenderer() {
    }

    // ---------------------------------------- Drawing ----------------------------------------

    /**
     * Draws text without wrapping it. Line breaks start new lines.
     *
     * @param text can contain formatting codes like {@code §a}
     * @param x the left side of the text
     * @param y The top of the first line. {@link SmoothFont#getCenteredLineY(float, float)} finds the right one for a centered label.
     * @param color ARGB, for all characters that have no color in their style. Its alpha counts for the whole text, so {@code 0xFFFFFF} is invisible.
     * @param size In GUI units. {@value TextSettings#DEFAULT_SIZE} is about as big as Minecraft's font.
     * @param shadow draws a shadow like the one of normal Minecraft text
     */
    public static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull String text, float x, float y, int color, float size, boolean shadow) {
        render(graphics, font, font.layouts().get(text, LayoutOptions.MULTILINE, true), x, y, color, size, shadow);
    }

    /**
     * Draws text without wrapping it. Line breaks start new lines.
     *
     * @param x the left side of the text
     * @param y The top of the first line. {@link SmoothFont#getCenteredLineY(float, float)} finds the right one for a centered label.
     * @param color ARGB, for all characters that have no color in their style. Its alpha counts for the whole text, so {@code 0xFFFFFF} is invisible.
     * @param size In GUI units. {@value TextSettings#DEFAULT_SIZE} is about as big as Minecraft's font.
     * @param shadow draws a shadow like the one of normal Minecraft text
     */
    public static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull Component text, float x, float y, int color, float size, boolean shadow) {
        render(graphics, font, font.layouts().get(text, LayoutOptions.MULTILINE), x, y, color, size, shadow);
    }

    /**
     * Draws text without wrapping it. Line breaks start new lines.
     *
     * @param text in the order it gets drawn in, for example from {@link Component#getVisualOrderText()}
     * @param x the left side of the text
     * @param y The top of the first line. {@link SmoothFont#getCenteredLineY(float, float)} finds the right one for a centered label.
     * @param color ARGB, for all characters that have no color in their style. Its alpha counts for the whole text, so {@code 0xFFFFFF} is invisible.
     * @param size In GUI units. {@value TextSettings#DEFAULT_SIZE} is about as big as Minecraft's font.
     * @param shadow draws a shadow like the one of normal Minecraft text
     */
    public static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull FormattedCharSequence text, float x, float y, int color, float size, boolean shadow) {
        render(graphics, font, font.layouts().get(text, LayoutOptions.MULTILINE), x, y, color, size, shadow);
    }

    private static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull GlyphLayout layout, float x, float y, int color, float size, boolean shadow) {
        TextPainter.drawText(graphics, font, layout, x, y, color, size, 0.0F, TextAlignment.LEFT, shadow, 0.0F, 0);
    }

    /**
     * Draws text with everything from the settings, like wrapping, alignment and outlines.
     *
     * @param text can contain formatting codes like {@code §a}, except if the settings turn them off
     * @param x the left side of the text, its center or its right side, depending on {@link TextSettings.Builder#alignment}
     * @param y The top of the first line. {@link SmoothFont#getCenteredLineY(float, float)} finds the right one for a centered label.
     * @param color ARGB, for all characters that have no color in their style. Its alpha counts for the whole text, so {@code 0xFFFFFF} is invisible.
     */
    public static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull String text, float x, float y, int color, @NotNull TextSettings settings) {
        render(graphics, font, font.layouts().get(text, settings.layoutOptions(), settings.hasFormattingCodes()), x, y, color, settings);
    }

    /**
     * Draws text with everything from the settings, like wrapping, alignment and outlines.
     *
     * @param x the left side of the text, its center or its right side, depending on {@link TextSettings.Builder#alignment}
     * @param y The top of the first line. {@link SmoothFont#getCenteredLineY(float, float)} finds the right one for a centered label.
     * @param color ARGB, for all characters that have no color in their style. Its alpha counts for the whole text, so {@code 0xFFFFFF} is invisible.
     */
    public static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull Component text, float x, float y, int color, @NotNull TextSettings settings) {
        render(graphics, font, font.layouts().get(text, settings.layoutOptions()), x, y, color, settings);
    }

    /**
     * Draws text with everything from the settings, like wrapping, alignment and outlines. Use the component itself if you have it, because wrapping or shortening this text cuts off the wrong end in
     * languages like Arabic.
     *
     * @param text in the order it gets drawn in, for example from {@link Component#getVisualOrderText()}
     * @param x the left side of the text, its center or its right side, depending on {@link TextSettings.Builder#alignment}
     * @param y The top of the first line. {@link SmoothFont#getCenteredLineY(float, float)} finds the right one for a centered label.
     * @param color ARGB, for all characters that have no color in their style. Its alpha counts for the whole text, so {@code 0xFFFFFF} is invisible.
     */
    public static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull FormattedCharSequence text, float x, float y, int color, @NotNull TextSettings settings) {
        render(graphics, font, font.layouts().get(text, settings.layoutOptions()), x, y, color, settings);
    }

    private static void render(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull GlyphLayout layout, float x, float y, int color, @NotNull TextSettings settings) {
        TextPainter.drawText(graphics, font, layout, x, y, color, settings.getSize(), settings.getLineSpacing(), settings.getAlignment(), settings.hasShadow(), settings.getOutlineWidth(), settings.getOutlineColor());
    }

    /**
     * Draws a single character of any font, centered in an area and as big as possible without changing its aspect ratio. Only the visible part of the character counts, not the space around it. For
     * icon fonts, {@link de.keksuccino.persephone.rendering.icon.Icon} is easier, which uses this and also has rotation and animations.
     *
     * <p>Nothing gets drawn if none of the files has the character, while its file still loads in the background, and if Minecraft's font {@linkplain SmoothFont#isMinecraftFont() replaces} the
     * font.</p>
     *
     * @param codepoint the character
     * @param x the left side of the area
     * @param y the top of the area
     * @param color ARGB, for the whole character. Emojis don't get their own colors here.
     * @param shadow draws a shadow like the one of text behind the character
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

    /**
     * The height of all lines, without wrapping them. 0 if the text is empty. Use {@link SmoothText#getHeight()} for text with {@link TextSettings}, for example with a maximum width, and
     * {@link SmoothFont#getLineHeight(float)} for the height of a single line.
     */
    public static float getHeight(@NotNull SmoothFont font, @NotNull String text, float size) {
        return font.layouts().get(text, LayoutOptions.MULTILINE, true).lineCount * font.getLineHeight(size);
    }

    /**
     * The height of all lines, without wrapping them. 0 if the text is empty. Use {@link SmoothText#getHeight()} for text with {@link TextSettings}, for example with a maximum width, and
     * {@link SmoothFont#getLineHeight(float)} for the height of a single line.
     */
    public static float getHeight(@NotNull SmoothFont font, @NotNull Component text, float size) {
        return font.layouts().get(text, LayoutOptions.MULTILINE).lineCount * font.getLineHeight(size);
    }

    // ---------------------------------------- Wrapping ----------------------------------------

    /**
     * Wraps a component into lines that fit into a width, with a separate component for every line. {@link #wrap(SmoothFont, List, float, float)} does the same for multiple ones, and explains when to
     * use it.
     *
     * <p>Calculates everything again in every call, so keep the result, and only wrap the text again when {@link SmoothFont#getRevision()} changes.</p>
     *
     * @param maxWidth In GUI units. 0 and negative values mean that there is no limit, so calculated widths have to stay above 0. Every line has at least one character, even if that is wider.
     * @return at least one line. Blank lines are empty components.
     */
    @NotNull
    public static List<Component> wrap(@NotNull SmoothFont font, @NotNull Component text, float size, float maxWidth) {
        return LogicalText.of(text, new LayoutOptions(true, 0.0F, Math.max(0.0F, maxWidth) / size, 0)).split(font);
    }

    /**
     * Wraps components into lines that fit into a width, for everything that needs a separate component for every line. {@link TextSettings.Builder#maxWidth(float)} is faster if the text only gets
     * drawn. Lines break at spaces if possible, which are gone then, and never inside of emojis. Everything in the styles stays, like click events.
     *
     * <p>Calculates everything again in every call, unlike all other methods here. So keep the lines instead of calling this in every frame, and only wrap the text again when
     * {@link SmoothFont#getRevision()} changes, because some characters could have another width then.</p>
     *
     * <p>Every line is a text of its own then, like the ones Minecraft wraps. In languages like Arabic, a line that starts with a word of another language can have another order than in the whole
     * text, and letters aren't connected anymore where a word had to break. The maximum width of the settings knows the whole text, so it doesn't have these limits.</p>
     *
     * @param maxWidth In GUI units. 0 and negative values mean that there is no limit, so calculated widths have to stay above 0. Every line has at least one character, even if that is wider.
     * {@link de.keksuccino.persephone.text.LineWrapper#wrap(List, float, SmoothFont, float)} does the same without this special case.
     * @return At least one line for every component. Blank lines are empty components, and {@link #getHeight(SmoothFont, Component, float)} returns 0 for them. So the height of all lines is their
     * number times {@link SmoothFont#getLineHeight(float)}.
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
