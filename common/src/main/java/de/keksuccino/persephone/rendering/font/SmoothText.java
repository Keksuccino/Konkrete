package de.keksuccino.persephone.rendering.font;

import de.keksuccino.persephone.rendering.transform.GuiArea;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Text in a {@link SmoothFont} that knows where each of its characters is, for everything that is more than a simple label: wrapped text, text people can click on, and text fields with a caret and a selection.
 *
 * <pre>{@code
 * SmoothText text = SmoothText.of(SmoothFonts.NOTO_SANS, component, TextSettings.builder().maxWidth(150.0F).build());
 * text.render(graphics, x, y, 0xFFFFFFFF);
 * Style clicked = text.getStyleAt(mouseX - x, mouseY - y);
 * }</pre>
 *
 * <p>{@link SmoothFonts#NOTO_SANS} comes with Persephone and has nearly all languages and emojis. Own fonts can use it for the characters they don't have, see {@link SmoothFont.Builder#fallbackToNotoSans()}.</p>
 *
 * <p>All positions are in GUI units and relative to the position the text gets drawn at. All indexes are the ones of {@link #getText()}, which is the visible text without formatting codes, in the order it gets shown.</p>
 *
 * <p>Keep the object as long as the text stays the same. It calculates its layout when something needs it for the first time, and again if the font or the language changed. Only works in the main thread.</p>
 */
public final class SmoothText {

    private final SmoothFont font;
    private final TextSettings settings;
    /** NULL if the text is no component, so nothing can change its order anymore. */
    @Nullable
    private final Component component;
    private final FormattedCharSequence source;
    /** The order of the source. */
    private final TextOrder order;
    /** If the text has a height, even if nothing of it is visible. */
    private final boolean neverEmpty;
    private TextContent content = new TextContent(0);
    @Nullable
    private GlyphLayout layout;
    /** If the text already got shortened before it got laid out. */
    private boolean shortenedBefore;
    private int revision;
    @Nullable
    private String text;
    /** The first character of every codepoint. NULL if every codepoint only has one character. */
    @Nullable
    private int[] characterIndexes;

    private SmoothText(@NotNull SmoothFont font, @NotNull TextSettings settings, @Nullable Component component, @NotNull FormattedCharSequence source, @NotNull TextOrder order, boolean neverEmpty) {
        this.font = Objects.requireNonNull(font);
        this.settings = Objects.requireNonNull(settings);
        this.component = component;
        this.source = Objects.requireNonNull(source);
        this.order = order;
        this.neverEmpty = neverEmpty;
    }

    @NotNull
    private static SmoothText of(@NotNull SmoothFont font, @NotNull Component text, @NotNull TextSettings settings, boolean neverEmpty) {
        // Reads the component again every time, because translations change together with the language
        return new SmoothText(font, settings, text, sink -> LayoutCache.readFormatted(text, sink), TextOrder.READING, neverEmpty);
    }

    @NotNull
    public static SmoothText of(@NotNull SmoothFont font, @NotNull String text, @NotNull TextSettings settings) {
        if (settings.hasFormattingCodes()) return of(font, Component.literal(text), settings, !text.isEmpty());
        return new SmoothText(font, settings, null, sink -> LayoutCache.readUnformatted(text, sink), TextOrder.TYPED, !text.isEmpty());
    }

    @NotNull
    public static SmoothText of(@NotNull SmoothFont font, @NotNull Component text, @NotNull TextSettings settings) {
        return of(font, Objects.requireNonNull(text), settings, false);
    }

    /**
     * @param text In the order it gets drawn in, for example from {@link Component#getVisualOrderText()}. Use the component itself if you have it, because only that one can get wrapped and shortened if the language gets read from right to left.
     */
    @NotNull
    public static SmoothText of(@NotNull SmoothFont font, @NotNull FormattedCharSequence text, @NotNull TextSettings settings) {
        return new SmoothText(font, settings, null, text, TextOrder.VISUAL, false);
    }

    @NotNull
    private GlyphLayout layout() {
        int currentRevision = SmoothFont.getRevision();
        if ((this.layout != null) && (this.revision == currentRevision)) return this.layout;
        this.revision = currentRevision;
        this.shortenedBefore = false;
        TextOrder order = this.order;
        // Nearly all languages already are in the right order
        if ((this.component != null) && !LayoutCache.isReordered(this.component.getString())) order = TextOrder.VISUAL;
        TextContent content = new TextContent(32).reset(this.settings.layoutOptions(), order);
        this.source.accept(content);
        if (order == TextOrder.READING) {
            VisualText visualText = VisualText.of(this.font, content);
            content = visualText.content();
            this.shortenedBefore = visualText.isShortened();
        }
        this.content = content.copy();
        this.text = null;
        this.characterIndexes = null;
        this.layout = TextShaper.shape(this.font, this.content);
        if ((this.layout.lineCount == 0) && this.neverEmpty) this.layout = GlyphLayout.EMPTY_LINE;
        return this.layout;
    }

    /**
     * Draws the text. If its color changes a part of the text, like a red word, the transparency of this color still counts.
     *
     * @param x what this is depends on {@link TextSettings.Builder#alignment}
     * @param y The top of the first line. {@link SmoothFont#getCenteredLineY(float, float)} finds the right one for a centered label.
     * @param color in the ARGB format
     */
    public void render(@NotNull GuiGraphicsExtractor graphics, float x, float y, int color) {
        TextPainter.drawText(graphics, this.font, this.layout(), x, y, color, this.settings.getSize(), this.settings.getLineSpacing(), this.settings.getAlignment(), this.settings.hasShadow(), this.settings.getOutlineWidth(), this.settings.getOutlineColor());
    }

    @NotNull
    public SmoothFont getFont() {
        return this.font;
    }

    @NotNull
    public TextSettings getSettings() {
        return this.settings;
    }

    /**
     * The visible text without formatting codes. Also contains the parts that are hidden because the text got shortened, but not the "…". For languages like Arabic it's the other way around,
     * and there is a line break at the end of every line, because the order of the characters depends on where the lines break. If a word had to break, it can have an invisible character there that keeps its letters connected.
     */
    @NotNull
    public String getText() {
        this.layout();
        if (this.text == null) this.text = new String(this.content.codepoints(), 0, this.content.length());
        return this.text;
    }

    // ---------------------------------------- Size and Lines ----------------------------------------

    /** The width of the widest line. */
    public float getWidth() {
        return this.layout().width * this.settings.getSize();
    }

    /** 0 if the text is empty. */
    public float getHeight() {
        int lineCount = this.layout().lineCount;
        return (lineCount == 0) ? 0.0F : ((lineCount * this.getLineHeight()) - this.settings.getLineSpacing());
    }

    /** The distance between the tops of two lines, including the line spacing. */
    public float getLineHeight() {
        return this.font.getLineHeight(this.settings.getSize()) + this.settings.getLineSpacing();
    }

    /** 0 if the text is empty. */
    public int getLineCount() {
        return this.layout().lineCount;
    }

    /** If the end of the text is hidden, because it needs more lines than allowed. */
    public boolean isShortened() {
        return this.layout().shortened || this.shortenedBefore;
    }

    /** The index of the first character of the line. */
    public int getLineStart(int line) {
        return this.toCharacterIndex(this.layout().lineStarts[line]);
    }

    /** The index behind the last visible character of the line. Doesn't contain line breaks, and no spaces that are hidden because the line got wrapped there. */
    public int getLineEnd(int line) {
        return this.toCharacterIndex(this.layout().lineEnds[line]);
    }

    public float getLineWidth(int line) {
        return this.layout().lineWidths[line] * this.settings.getSize();
    }

    /** The left side of the line. Always 0, except if the text has another alignment. */
    public float getLineX(int line) {
        return TextMesh.getAlignmentOffset(this.settings.getAlignment(), this.getLineWidth(line));
    }

    /** The top of the line. */
    public float getLineY(int line) {
        return line * this.getLineHeight();
    }

    /** The line that is closest to the position. 0 if the text is empty. */
    public int getLineAt(float y) {
        return Math.clamp((long)Math.floor(y / this.getLineHeight()), 0, Math.max(0, this.layout().lineCount - 1));
    }

    /** The line a character is in. Line breaks and hidden spaces belong to the line in front of them. */
    public int getLineOf(int index) {
        return this.layout().findLine(this.toCodepointIndex(index));
    }

    // ---------------------------------------- Characters ----------------------------------------

    /**
     * Where a caret has to be to stand in front of the character at the index, or behind the text if the index is its length. Inside of things like emojis, which consist of multiple characters, it's in front of them.
     */
    public float getCaretX(int index) {
        GlyphLayout layout = this.layout();
        if (layout.lineCount == 0) return 0.0F;
        int codepoint = this.toCodepointIndex(index);
        return this.getLineX(layout.findLine(codepoint)) + (this.findCaret(codepoint) * this.settings.getSize());
    }

    /** The top of the line the caret is in. */
    public float getCaretY(int index) {
        return this.getLineY(this.getLineOf(index));
    }

    /**
     * Returns the index the caret should move to when someone clicks at a position, which is the closest one in the closest line. Never returns an index inside of things like emojis, which consist of multiple characters.
     */
    public int getCaretAt(float x, float y) {
        GlyphLayout layout = this.layout();
        if (layout.lineCount == 0) return 0;
        int line = this.getLineAt(y);
        float localX = (x - this.getLineX(line)) / this.settings.getSize();
        int closest = layout.lineStarts[line];
        float closestDistance = Float.MAX_VALUE;
        for (int i = layout.lineStarts[line]; i <= layout.lineEnds[line]; i++) {
            // The end of a wrapped line can also be the start of the next one, and the caret would jump there
            if ((i > layout.lineStarts[line]) && (layout.findLine(i) != line)) break;
            float distance = Math.abs(layout.carets[i] - localX);
            if (distance < closestDistance) {
                closest = i;
                closestDistance = distance;
            }
        }
        return this.toCharacterIndex(closest);
    }

    /**
     * Returns the index of the character at a position. For things that consist of multiple characters, like emojis, it's the first one of them.
     *
     * @return -1 if there is no character
     */
    public int getCharacterAt(float x, float y) {
        int codepoint = this.findCodepointAt(x, y);
        return (codepoint >= 0) ? this.toCharacterIndex(codepoint) : -1;
    }

    private int findCodepointAt(float x, float y) {
        GlyphLayout layout = this.layout();
        if ((y < 0.0F) || (y >= (layout.lineCount * this.getLineHeight()))) return -1;
        int line = this.getLineAt(y);
        float localX = (x - this.getLineX(line)) / this.settings.getSize();
        if (localX < 0.0F) return -1;
        int found = -1;
        for (int i = layout.lineStarts[line]; i < layout.lineEnds[line]; i++) {
            if (Float.isNaN(layout.carets[i])) continue;
            if (layout.carets[i] > localX) return found;
            found = i;
        }
        // An ellipsis at the end isn't part of the text
        float end = layout.shortened && (line == (layout.lineCount - 1)) ? layout.carets[layout.lineEnds[line]] : layout.lineWidths[line];
        return (localX < end) ? found : -1;
    }

    /**
     * Returns the style of the character at a position, for example to get its click event or its tooltip.
     *
     * @return NULL if there is no character
     */
    @Nullable
    public Style getStyleAt(float x, float y) {
        int codepoint = this.findCodepointAt(x, y);
        if (codepoint < 0) return null;
        StyleFinder finder = new StyleFinder(this.content.sourceIndex(codepoint));
        this.source.accept(finder);
        return finder.style;
    }

    /**
     * Returns the areas that a part of the text covers, one for every line, for example to draw a selection or to underline a link.
     *
     * @param end the index behind the last character
     */
    @NotNull
    public List<GuiArea> getAreas(int start, int end) {
        GlyphLayout layout = this.layout();
        int first = this.toCodepointIndex(Math.min(start, end));
        int last = this.toCodepointIndex(Math.max(start, end));
        List<GuiArea> areas = new ArrayList<>(1);
        for (int line = 0; line < layout.lineCount; line++) {
            int areaStart = Math.max(first, layout.lineStarts[line]);
            int areaEnd = Math.min(last, layout.lineEnds[line]);
            if (areaStart >= areaEnd) continue;
            float left = this.findCaret(areaStart) * this.settings.getSize();
            // The caret at the end of the line can already be the one at the start of the next line
            float right = (areaEnd == layout.lineEnds[line]) ? this.getLineWidth(line) : (this.findCaret(areaEnd) * this.settings.getSize());
            areas.add(new GuiArea(this.getLineX(line) + left, this.getLineY(line), right - left, this.font.getLineHeight(this.settings.getSize())));
        }
        return areas;
    }

    /**
     * Returns the caret in front of the cluster a codepoint is in.
     */
    private float findCaret(int codepoint) {
        float[] carets = this.layout().carets;
        int index = Math.min(codepoint, carets.length - 1);
        while ((index > 0) && Float.isNaN(carets[index])) index--;
        return Float.isNaN(carets[index]) ? 0.0F : carets[index];
    }

    private int toCharacterIndex(int codepoint) {
        int[] indexes = this.characterIndexes();
        return (indexes != null) ? indexes[codepoint] : codepoint;
    }

    private int toCodepointIndex(int character) {
        int clamped = Math.clamp(character, 0, this.getText().length());
        return (this.characterIndexes() != null) ? this.getText().codePointCount(0, clamped) : clamped;
    }

    @Nullable
    private int[] characterIndexes() {
        String text = this.getText();
        if ((this.characterIndexes == null) && (text.length() != this.content.length())) {
            this.characterIndexes = new int[this.content.length() + 1];
            for (int i = 0; i < this.content.length(); i++) {
                this.characterIndexes[i + 1] = this.characterIndexes[i] + Character.charCount(this.content.codepoint(i));
            }
        }
        return this.characterIndexes;
    }

    private static final class StyleFinder implements FormattedCharSink {

        private int remaining;
        @Nullable
        private Style style;

        private StyleFinder(int index) {
            this.remaining = index;
        }

        @Override
        public boolean accept(int index, @NotNull Style style, int codepoint) {
            if (this.remaining-- == 0) this.style = style;
            return this.remaining >= 0;
        }

    }

}
