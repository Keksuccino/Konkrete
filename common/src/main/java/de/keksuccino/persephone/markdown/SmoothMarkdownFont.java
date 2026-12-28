package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.rendering.font.SmoothFont;
import de.keksuccino.persephone.rendering.font.SmoothTextRenderer;
import de.keksuccino.persephone.rendering.font.TextSettings;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

record SmoothMarkdownFont(@NotNull SmoothFont font, float size) implements MarkdownFont {

    @Override
    public float getWidth(@NotNull Component text) {
        return SmoothTextRenderer.getWidth(this.font, text, this.size);
    }

    @Override
    public float getLineHeight() {
        return this.font.getLineHeight(this.size);
    }

    /**
     * The normal lines of smooth fonts can end at the baseline, so the lower parts of their letters hang out of them.
     */
    @Override
    public float getFullLineHeight() {
        if (this.font.isMinecraftFont()) return this.getLineHeight();
        return Math.max(this.getLineHeight(), this.font.getBaseline(this.size) + this.font.getDescent(this.size));
    }

    @Override
    @NotNull
    public MarkdownFontMetrics getMetrics() {
        if (this.font.isMinecraftFont()) {
            MarkdownFontMetrics metrics = MarkdownFontMetrics.MINECRAFT;
            float scale = this.size / TextSettings.DEFAULT_SIZE;
            return (scale == 1.0F) ? metrics : new MarkdownFontMetrics(metrics.baseline() * scale, metrics.xHeight() * scale, metrics.underlineOffset() * scale, metrics.underlineThickness() * scale, metrics.glyphSpacing() * scale, false);
        }
        return new MarkdownFontMetrics(this.font.getBaseline(this.size), this.font.getXHeight(this.size), this.font.getUnderlineOffset(this.size), this.font.getUnderlineThickness(this.size), 0.0F, false);
    }

    @Override
    public void draw(@NotNull GuiGraphicsExtractor graphics, @NotNull Component text, float x, float y, int color, boolean shadow) {
        SmoothTextRenderer.render(graphics, this.font, text, x, y, color, this.size, shadow);
    }

    /**
     * A shadow makes smooth text harder to read.
     */
    @Override
    public boolean supportsShadow() {
        return false;
    }

    @Override
    public boolean supportsMinecraftFonts() {
        return this.font.isMinecraftFont();
    }

    @Override
    public int getRevision() {
        return SmoothFont.getRevision();
    }

}
