package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.rendering.font.SmoothFont;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

/**
 * Measures and draws the text of a {@link MarkdownRenderer}. {@link #minecraft()} and {@link #smooth(SmoothFont, float)} are enough for nearly everything, but mods can also add their own ones.
 *
 * <p>Two things are important for own ones:</p>
 * <ul>
 *     <li>All sizes are the ones of normal text. The renderer scales the pose for text that is bigger or smaller.</li>
 *     <li>If the font isn't equal to the one of the last frame, the renderer parses and measures the whole text again. A font that gets created again and again would cause that in every frame,
 *     so make it a record.</li>
 * </ul>
 */
public interface MarkdownFont {

    /**
     * Minecraft's font, with everything resource packs do to it.
     */
    @NotNull
    static MarkdownFont minecraft() {
        return MinecraftMarkdownFont.DEFAULT;
    }

    /**
     * Like {@link #minecraft()}, but with the given object instead of the font of the game.
     */
    @NotNull
    static MarkdownFont minecraft(@NotNull Font font) {
        return new MinecraftMarkdownFont(font);
    }

    /**
     * A font with smooth letters instead of pixels, like {@link de.keksuccino.persephone.rendering.font.SmoothFonts#NOTO_SANS}. {@link de.keksuccino.persephone.markdown.style.MarkdownLook#NEUTRAL} is
     * the look that is made for it.
     *
     * <p>Smooth text never has a shadow, no matter what the style says. The files of these fonts load in the background, so the size of the text can still change when they are done.</p>
     *
     * @param size the size of normal text in GUI units. {@link de.keksuccino.persephone.rendering.font.TextSettings#DEFAULT_SIZE} is about as big as Minecraft's font.
     */
    @NotNull
    static MarkdownFont smooth(@NotNull SmoothFont font, float size) {
        return new SmoothMarkdownFont(font, size);
    }

    float getWidth(@NotNull Component text);

    /**
     * Needs to have enough space for all letters, from the top of the highest ones to the bottom of "g". The lines below headlines and the backgrounds of code start right where a line ends.
     */
    float getLineHeight();

    @NotNull
    MarkdownFontMetrics getMetrics();

    /**
     * Draws a text at its normal size.
     *
     * @param text Its style has the decorations, like bold and underlined, and also the color of everything that isn't normal text, like links and headlines.
     * @param y the top of the line
     * @param color ARGB, for all parts of the text without a color in their style. Its alpha counts for all parts, also for the ones with their own color, because that's how the text gets its
     *              opacity.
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
     * If {@link net.minecraft.network.chat.Style#getFont()} of a text changes how it gets drawn, like it does for Minecraft's font. Return FALSE if everything gets drawn with the same letters. Code
     * has the same font as the rest of the text then, and {@link de.keksuccino.persephone.markdown.style.MarkdownStyle#codeFont} does nothing.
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
