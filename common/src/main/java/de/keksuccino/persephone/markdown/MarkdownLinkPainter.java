package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.markdown.style.MarkdownStyle;
import de.keksuccino.persephone.markdown.style.MarkdownStyleOption.ColorOption;
import de.keksuccino.persephone.markdown.style.MarkdownUnderlineMode;
import de.keksuccino.persephone.rendering.GuiFills;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Knows how the style underlines links and text events, and draws the underlines that have a color of their own.<br>
 * An underline in the color of its text is part of the text itself, because fonts draw those. The font can't draw
 * an underline in another color, so this draws it as a line below the text of every fragment of the link.
 */
final class MarkdownLinkPainter {

    private MarkdownLinkPainter() {
    }

    /**
     * Returns if the fragment of a link is underlined right now.
     */
    static boolean isUnderlined(@NotNull MarkdownTextFragment fragment) {
        MarkdownUnderlineMode mode = fragment.renderer.style.linkUnderline.get();
        return (mode == MarkdownUnderlineMode.ALWAYS) || ((mode == MarkdownUnderlineMode.ON_HOVER) && isHovered(fragment));
    }

    private static boolean isHovered(@NotNull MarkdownTextFragment fragment) {
        return (fragment.link != null) && fragment.link.isHovered();
    }

    /**
     * Returns the color of the underline this painter draws below the fragment of a link right now, or NULL if it draws none,
     * which is the case while the fragment is not underlined or its underline is part of its text.
     */
    @Nullable
    static ColorOption getUnderlineColor(@NotNull MarkdownTextFragment fragment) {
        MarkdownStyle style = fragment.renderer.style;
        if (!style.linkUnderlineColor.isSet() || !isUnderlined(fragment)) return null;
        return (isHovered(fragment) && style.linkHoverUnderlineColor.isSet()) ? style.linkHoverUnderlineColor : style.linkUnderlineColor;
    }

    /**
     * Returns the width of the underline below the fragment of a link, which ends where the text of the link ends.
     */
    static float getUnderlineWidth(@NotNull MarkdownTextFragment fragment) {
        MarkdownRenderer renderer = fragment.renderer;
        // The space behind the last word of a link is drawn behind the link, and the one at the end of a line is not drawn at all
        float width = fragment.getUnscaledLinedTextWidth();
        if (renderer.style.trimGlyphSpacing.get()) width -= renderer.textFont.metrics().glyphSpacing();
        return Math.max(0.0F, width) * fragment.getScale();
    }

    /**
     * Returns the top of the underline below the fragment of a link.
     */
    static float getUnderlineY(@NotNull MarkdownTextFragment fragment) {
        MarkdownRenderer renderer = fragment.renderer;
        MarkdownFontMetrics metrics = renderer.textFont.metrics();
        float baseline = fragment.getTextY() + (metrics.baseline() * fragment.getScale());
        // Smooth fonts move their letters to whole pixels, and the space between them and the line would be different in every line without that
        if (!metrics.pixelFont()) baseline = renderer.scaling.roundY(baseline);
        return baseline + (metrics.underlineOffset() * fragment.getScale());
    }

    static void renderUnderline(@NotNull GuiGraphicsExtractor graphics, @NotNull MarkdownTextFragment fragment) {
        ColorOption colorOption = getUnderlineColor(fragment);
        if (colorOption == null) return;
        MarkdownRenderer renderer = fragment.renderer;
        MarkdownFontMetrics metrics = renderer.textFont.metrics();
        float scale = fragment.getScale();
        float x = fragment.getTextX();
        float y = getUnderlineY(fragment);
        float width = getUnderlineWidth(fragment);
        float thickness = metrics.underlineThickness() * scale;
        int color = renderer.getRenderColor(colorOption);
        if (renderer.textFont.hasShadow()) {
            GuiFills.fill(graphics, x + scale, y + scale, x + scale + width, y + scale + thickness, MarkdownPixelArt.shadowColor(color));
        }
        GuiFills.fill(graphics, x, y, x + width, y + thickness, color);
    }

}
