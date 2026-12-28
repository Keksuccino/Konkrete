package de.keksuccino.persephone.markdown;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * @param customFont NULL for the font of the game, which doesn't exist yet when the first mods get loaded
 */
record MinecraftMarkdownFont(@Nullable Font customFont) implements MarkdownFont {

    static final MinecraftMarkdownFont DEFAULT = new MinecraftMarkdownFont(null);

    @NotNull
    private Font getFont() {
        return (this.customFont != null) ? this.customFont : Minecraft.getInstance().font;
    }

    @Override
    public float getWidth(@NotNull Component text) {
        return this.getFont().width(text);
    }

    @Override
    public float getLineHeight() {
        return this.getFont().lineHeight;
    }

    @Override
    @NotNull
    public MarkdownFontMetrics getMetrics() {
        return MarkdownFontMetrics.MINECRAFT;
    }

    @Override
    public void draw(@NotNull GuiGraphicsExtractor graphics, @NotNull Component text, float x, float y, int color, boolean shadow) {
        graphics.text(this.getFont(), text, (int) x, (int) y, color, shadow);
    }

    /**
     * Resource packs can replace the font, and two options of the game switch to other glyphs.
     */
    @Override
    public int getRevision() {
        Options options = Minecraft.getInstance().options;
        return (ResourceReloads.getCount() * 4) + (options.forceUnicodeFont().get() ? 2 : 0) + (options.japaneseGlyphVariants().get() ? 1 : 0);
    }

}
