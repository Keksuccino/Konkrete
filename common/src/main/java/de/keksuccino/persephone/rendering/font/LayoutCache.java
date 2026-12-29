package de.keksuccino.persephone.rendering.font;

import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import net.minecraft.util.StringDecomposer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.text.Bidi;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Remembers the layouts of the texts a font drew or measured recently, because text gets drawn again in every frame.
 */
final class LayoutCache {

    private static final int MAX_LAYOUTS = 1024;
    /** Limits the memory for long texts that change all the time, like the content of a text editor. Every codepoint needs about 100 bytes. */
    static final int MAX_CODEPOINTS = 100_000;

    private final SmoothFont font;
    private final Cache<TextContent> layouts = new Cache<>();
    /** Strings have caches of their own, so they don't have to get read for formatting codes every time. */
    private final Cache<String> multilineStrings = new Cache<>();
    private final Cache<String> singleLineStrings = new Cache<>();
    private final TextContent reusedContent = new TextContent(64);
    private int revision;

    LayoutCache(@NotNull SmoothFont font) {
        this.font = font;
    }

    @NotNull
    GlyphLayout get(@NotNull FormattedCharSequence text, @NotNull LayoutOptions options) {
        this.removeOutdated();
        this.reusedContent.reset(options);
        text.accept(this.reusedContent);
        return this.get(this.reusedContent);
    }

    /**
     * @param formattingCodes If the text can contain formatting codes. Otherwise, they are normal characters.
     */
    @NotNull
    GlyphLayout get(@NotNull String text, @NotNull LayoutOptions options, boolean formattingCodes) {
        this.removeOutdated();
        // Reading text without formatting codes is as fast as reading a component, so it doesn't need another cache
        Cache<String> cache = !formattingCodes ? null : (options.equals(LayoutOptions.MULTILINE) ? this.multilineStrings : (options.equals(LayoutOptions.SINGLE_LINE) ? this.singleLineStrings : null));
        GlyphLayout layout = (cache != null) ? cache.get(text) : null;
        if (layout != null) return layout;
        this.reusedContent.reset(options);
        if (formattingCodes) {
            readFormatted(text, this.reusedContent);
        } else {
            readUnformatted(text, this.reusedContent);
        }
        layout = this.get(this.reusedContent);
        // Code that stacks multiple texts below each other expects that everything that isn't empty has a height
        if ((layout.lineCount == 0) && !text.isEmpty()) layout = GlyphLayout.EMPTY_LINE;
        if (cache != null) cache.put(text, layout);
        return layout;
    }

    /**
     * Reads text with formatting codes in the order it gets shown.
     */
    static boolean readFormatted(@NotNull String text, @NotNull FormattedCharSink output) {
        return isReordered(text) ? Language.getInstance().getVisualOrder(FormattedText.of(text)).accept(output) : StringDecomposer.iterateFormatted(text, Style.EMPTY, output);
    }

    /**
     * Reads text in the order it got typed, so the characters of a text field stay where they are.
     */
    static boolean readUnformatted(@NotNull String text, @NotNull FormattedCharSink output) {
        return StringDecomposer.iterate(text, Style.EMPTY, output);
    }

    /**
     * Returns if the text gets shown in a different order than it gets read, like Arabic and Hebrew.
     */
    static boolean isReordered(@NotNull String text) {
        return Language.getInstance().isDefaultRightToLeft() || Bidi.requiresBidi(text.toCharArray(), 0, text.length());
    }

    @NotNull
    private GlyphLayout get(@NotNull TextContent content) {
        GlyphLayout layout = this.layouts.get(content);
        if (layout == null) {
            layout = TextShaper.shape(this.font, content);
            this.layouts.put(content.copy(), layout);
        }
        return layout;
    }

    private void removeOutdated() {
        int currentRevision = FontLifecycle.revision();
        if (this.revision == currentRevision) return;
        this.revision = currentRevision;
        this.clear();
    }

    void clear() {
        this.layouts.clear();
        this.multilineStrings.clear();
        this.singleLineStrings.clear();
    }

    int size() {
        return this.layouts.layouts.size();
    }

    private static final class Cache<K> {

        /** The first ones are the ones that nobody used for the longest time. */
        private final Map<K, GlyphLayout> layouts = new LinkedHashMap<>(16, 0.75F, true);
        private int codepoints;

        @Nullable
        private GlyphLayout get(@NotNull K text) {
            return this.layouts.get(text);
        }

        /**
         * Only call this for text that isn't in the cache.
         */
        private void put(@NotNull K text, @NotNull GlyphLayout layout) {
            this.layouts.put(text, layout);
            this.codepoints += layout.carets.length;
            Iterator<GlyphLayout> oldest = this.layouts.values().iterator();
            while ((this.layouts.size() > 1) && ((this.layouts.size() > MAX_LAYOUTS) || (this.codepoints > MAX_CODEPOINTS))) {
                this.codepoints -= oldest.next().carets.length;
                oldest.remove();
            }
        }

        private void clear() {
            this.layouts.clear();
            this.codepoints = 0;
        }

    }

}
