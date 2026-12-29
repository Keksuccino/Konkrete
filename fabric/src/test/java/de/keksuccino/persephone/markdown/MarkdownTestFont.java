package de.keksuccino.persephone.markdown;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * A font for tests that works without the game. Every character is 6 pixels wide, and 10 if it belongs to a script without spaces, unless a test changes that.
 */
final class MarkdownTestFont implements MarkdownFont {

    int characterWidth = 6;
    int spacelessCharacterWidth = 10;
    /** Makes this a font whose letters have different widths. */
    int extraWidthOfM = 0;
    int revision = 0;
    float lineHeight = 9.0F;
    MarkdownFontMetrics metrics = MarkdownFontMetrics.MINECRAFT;
    /** The texts that got drawn, with their X position. */
    final List<String> drawnTexts = new ArrayList<>();
    /** The texts that got measured. */
    final List<String> measuredTexts = new ArrayList<>();

    /**
     * A renderer with this font for a window with a GUI scale of 1, whose code font has all characters of ASCII.
     */
    @NotNull
    MarkdownRenderer renderer(@NotNull String text, float width) {
        MarkdownRenderer renderer = new MarkdownRenderer().setFont(this).setImageLoader(MarkdownImageLoader.NONE).setText(text).setWidth(width);
        renderer.scaling.guiScale = () -> 1.0D;
        renderer.textFont.fontCoverage = font -> MarkdownFontCoverageTest.withCharacters(MarkdownFontCoverageTest.ASCII);
        return renderer;
    }

    @Override
    public float getWidth(@NotNull Component text) {
        String string = text.getString();
        this.measuredTexts.add(string);
        int width = 0;
        for (int i = 0; i < string.length(); i++) width += MarkdownLineBreaks.isSpaceless(string.charAt(i)) ? this.spacelessCharacterWidth : (this.characterWidth + ((string.charAt(i) == 'm') ? this.extraWidthOfM : 0));
        return width;
    }

    @Override
    public float getLineHeight() {
        return this.lineHeight;
    }

    @Override
    @NotNull
    public MarkdownFontMetrics getMetrics() {
        return this.metrics;
    }

    @Override
    public void draw(@NotNull GuiGraphicsExtractor graphics, @NotNull Component text, float x, float y, int color, boolean shadow) {
        this.drawnTexts.add(text.getString() + "@" + x);
    }

    @Override
    public int getRevision() {
        return this.revision;
    }

}
