package de.keksuccino.persephone.markdown;

import it.unimi.dsi.fastutil.objects.Object2FloatOpenHashMap;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.NotNull;

/**
 * Remembers the text widths a {@link MarkdownRenderer} measured for its fragments, so parsing a text again only measures the words that are new.
 * That matters for texts that change all the time, like the ones with placeholders, because most of their words stay the same.
 *
 * <p>The cache only works between {@link #beginParse()} and {@link #endParse()}. It keeps the widths of exactly one parse: a width that the following
 * parse didn't ask for gets dropped at the end of that parse, so texts that keep changing can't make the cache grow.</p>
 */
final class MarkdownTextWidthCache {

    private final MarkdownRenderer renderer;
    private Object2FloatOpenHashMap<Key> widths = new Object2FloatOpenHashMap<>();
    private Object2FloatOpenHashMap<Key> lastParseWidths = new Object2FloatOpenHashMap<>();
    private boolean parsing = false;

    MarkdownTextWidthCache(@NotNull MarkdownRenderer renderer) {
        this.renderer = renderer;
        this.widths.defaultReturnValue(Float.NaN);
        this.lastParseWidths.defaultReturnValue(Float.NaN);
    }

    /**
     * Has to get called when text gets measured differently from now on.
     */
    void clear() {
        this.widths.clear();
        this.lastParseWidths.clear();
    }

    void beginParse() {
        // The widths of the last parse become the ones this parse can take over
        Object2FloatOpenHashMap<Key> reused = this.lastParseWidths;
        this.lastParseWidths = this.widths;
        this.widths = reused;
        this.widths.clear();
        this.parsing = true;
    }

    void endParse() {
        this.parsing = false;
        this.lastParseWidths.clear();
    }

    /**
     * Returns the unscaled width of the text of a fragment, built from the given parts like {@link MarkdownTextFont#component(Style, String, boolean)} builds it.
     */
    float getWidth(@NotNull Style style, @NotNull String renderText, boolean separateTrailingSpace) {
        if (!this.parsing) return this.measure(style, renderText, separateTrailingSpace);
        Key key = new Key(style, renderText, separateTrailingSpace);
        float width = this.widths.getFloat(key);
        if (!Float.isNaN(width)) return width;
        width = this.lastParseWidths.getFloat(key);
        if (Float.isNaN(width)) width = this.measure(style, renderText, separateTrailingSpace);
        this.widths.put(key, width);
        return width;
    }

    private float measure(@NotNull Style style, @NotNull String renderText, boolean separateTrailingSpace) {
        return this.renderer.textFont.width(this.renderer.textFont.component(style, renderText, separateTrailingSpace));
    }

    private static final class Key {

        private final Style style;
        private final String renderText;
        private final boolean separateTrailingSpace;
        // Styles compute their hash on every call, and a key gets looked up in both maps
        private final int hash;

        private Key(@NotNull Style style, @NotNull String renderText, boolean separateTrailingSpace) {
            this.style = style;
            this.renderText = renderText;
            this.separateTrailingSpace = separateTrailingSpace;
            this.hash = (((style.hashCode() * 31) + renderText.hashCode()) * 31) + (separateTrailingSpace ? 1 : 0);
        }

        @Override
        public boolean equals(Object other) {
            if (this == other) return true;
            if (!(other instanceof Key key)) return false;
            return (this.hash == key.hash) && (this.separateTrailingSpace == key.separateTrailingSpace) && this.renderText.equals(key.renderText) && this.style.equals(key.style);
        }

        @Override
        public int hashCode() {
            return this.hash;
        }

    }

}
