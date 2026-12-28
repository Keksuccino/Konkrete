package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.rendering.font.SmoothFont;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

/**
 * Measures and draws the text of a {@link MarkdownRenderer}. There is one for Minecraft's font and one for smooth fonts, and mods can add their own ones.
 *
 * <p>All sizes are the ones of normal text. The renderer scales the pose for text that is bigger or smaller. Renderers compare fonts with {@link Object#equals(Object)} in every frame to notice when they
 * get another one, so a font that gets created again and again should be a record.</p>
 */
public interface MarkdownFont {

    /**
     * Minecraft's font, with everything resource packs do to it.
     */
    @NotNull
    static MarkdownFont minecraft() {
        return MinecraftMarkdownFont.DEFAULT;
    }

    @NotNull
    static MarkdownFont minecraft(@NotNull Font font) {
        return new MinecraftMarkdownFont(font);
    }

    /**
     * @param size the size of normal text, see {@link de.keksuccino.persephone.rendering.font.TextSettings#DEFAULT_SIZE}
     */
    @NotNull
    static MarkdownFont smooth(@NotNull SmoothFont font, float size) {
        return new SmoothMarkdownFont(font, size);
    }

    float getWidth(@NotNull Component text);

    float getLineHeight();

    /**
     * The height of a line that has room for everything below the baseline, like the lower part of "g". {@link de.keksuccino.persephone.markdown.style.MarkdownStyle#fullLineHeight} uses it.
     */
    default float getFullLineHeight() {
        return this.getLineHeight();
    }

    @NotNull
    MarkdownFontMetrics getMetrics();

    /**
     * @param y the top of the line
     * @param color ARGB
     * @param shadow never true if {@link #supportsShadow()} isn't
     */
    void draw(@NotNull GuiGraphicsExtractor graphics, @NotNull Component text, float x, float y, int color, boolean shadow);

    /**
     * If text and pixel art next to it get a shadow in styles that want one.
     */
    default boolean supportsShadow() {
        return true;
    }

    /**
     * If the font in the style of a component changes how it gets drawn, like for Minecraft's font. Only then code gets the font that the style of the text has for it.
     */
    default boolean supportsMinecraftFonts() {
        return true;
    }

    /**
     * Has to change whenever the same text can have another size than before, so renderers measure their texts again. They check this in every frame.
     */
    default int getRevision() {
        return 0;
    }

}
