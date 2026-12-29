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
 * Text in a {@link SmoothFont} that knows where each of its characters is, for everything that is more than a simple label: wrapped text, text people can click on, and text fields with a caret and a
 * selection. {@link SmoothTextRenderer} is easier for text that only gets drawn.
 *
 * <pre>{@code
 * SmoothText text = SmoothText.of(SmoothFonts.NOTO_SANS, component, TextSettings.builder().maxWidth(150.0F).build());
 * text.render(graphics, x, y, 0xFFFFFFFF);
 * Style clicked = text.getStyleAt(mouseX - x, mouseY - y);
 * }</pre>
 *
 * <p>Create the object once and keep it until the text changes. It remembers its layout, so a new object in every frame would calculate everything again, which is slow. It notices on its own if the
 * font or the language changed.</p>
 *
 * <p><b>Text fields need {@link TextSettings.Builder#formattingCodes(boolean) formattingCodes(false)}.</b> Otherwise, codes like {@code §a} disappear from the text, and Arabic and Hebrew change their
 * order, so the indexes don't fit to the typed text anymore.</p>
 *
 * <ul>
 *     <li>All positions are in GUI units and relative to the position the text gets drawn at. So subtract that position from the one of the mouse, and add it to all positions that come from
 *     here.</li>
 *     <li>All indexes are the ones of {@link #getText()}, which can be different from the original text. Indexes outside of the text count as its start or its end.</li>
 * </ul>
 *
 * <p>{@link SmoothFonts#NOTO_SANS} comes with Persephone and has most languages and emojis. Own fonts can use it for the characters they don't have, see
 * {@link SmoothFont.Builder#fallbackToNotoSans()}. Only works in the main thread.</p>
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

    /**
     * Creates text from a string, for example for a text field. Codes like {@code §a} change how it looks, except with {@link TextSettings.Builder#formattingCodes(boolean) formattingCodes(false)},
     * which text fields always need. Click events and tooltips only work with a {@link Component}.
     */
    @NotNull
    public static SmoothText of(@NotNull SmoothFont font, @NotNull String text, @NotNull TextSettings settings) {
        if (settings.hasFormattingCodes()) return of(font, Component.literal(text), settings, !text.isEmpty());
        return new SmoothText(font, settings, null, sink -> LayoutCache.readUnformatted(text, sink), TextOrder.TYPED, !text.isEmpty());
    }

    /**
     * Creates text with styles, click events or translations. Translations change together with the language of the game. Formatting codes like {@code §a} in the component always work, no matter what
     * the settings say.
     */
    @NotNull
    public static SmoothText of(@NotNull SmoothFont font, @NotNull Component text, @NotNull TextSettings settings) {
        return of(font, Objects.requireNonNull(text), settings, false);
    }

    /**
     * Creates text from characters that already are in the order they get drawn in. Use the component itself if you have it, because wrapping or shortening this text cuts off the wrong end in
     * languages like Arabic.
     *
     * @param text for example from {@link Component#getVisualOrderText()}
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
     * Draws the text with everything from its settings.
     *
     * @param x the left side of the text, its center or its right side, depending on {@link TextSettings.Builder#alignment}
     * @param y The top of the first line. {@link SmoothFont#getCenteredLineY(float, float)} finds the right one for a centered label.
     * @param color ARGB, for all characters that have no color in their style. Its alpha counts for the whole text, so {@code 0xFFFFFF} is invisible.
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
     * The visible text, which all indexes here belong to. Only use it together with them, and never as replacement for the original text, because it can be different:
     *
     * <ul>
     *     <li>Normally, it contains all characters without formatting codes. That includes the ones that are hidden because the text got {@linkplain #isShortened() shortened}, but not the "…".</li>
     *     <li>Strings and components with Arabic, Hebrew or other letters from right to left have the characters in the order they are visible in, from left to right. So words in these languages are
     *     backwards. Every visible line ends with a line break, except for the last one. The hidden characters are missing, and the "…" is part of the text. Words that had to break can contain
     *     invisible characters that keep their letters connected. While the language of the game goes from right to left, the same happens with all other strings and components.</li>
     *     <li>Strings with {@link TextSettings.Builder#formattingCodes(boolean) formattingCodes(false)} always keep all of their characters in the same order.</li>
     * </ul>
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

    /** The height of all lines, with the line spacing between them. 0 if the text is empty. */
    public float getHeight() {
        int lineCount = this.layout().lineCount;
        return (lineCount == 0) ? 0.0F : ((lineCount * this.getLineHeight()) - this.settings.getLineSpacing());
    }

    /** The distance between the tops of two lines, including the line spacing. */
    public float getLineHeight() {
        return this.font.getLineHeight(this.settings.getSize()) + this.settings.getLineSpacing();
    }

    /** 0 if the text is empty. Strings that only consist of formatting codes have one empty line, but components without visible characters have none. */
    public int getLineCount() {
        return this.layout().lineCount;
    }

    /** If the end of the text is hidden, because it needs more lines than allowed. */
    public boolean isShortened() {
        return this.layout().shortened || this.shortenedBefore;
    }

    /**
     * The index of the first character of the line.
     *
     * @param line from 0 to {@link #getLineCount()} - 1, everything else throws an exception
     */
    public int getLineStart(int line) {
        return this.toCharacterIndex(this.layout().lineStarts[line]);
    }

    /**
     * The index behind the last visible character of the line. Doesn't contain line breaks, and no spaces that are hidden because the line got wrapped there.
     *
     * @param line from 0 to {@link #getLineCount()} - 1, everything else throws an exception
     */
    public int getLineEnd(int line) {
        return this.toCharacterIndex(this.layout().lineEnds[line]);
    }

    /**
     * The width of a single line.
     *
     * @param line from 0 to {@link #getLineCount()} - 1, everything else throws an exception
     */
    public float getLineWidth(int line) {
        return this.layout().lineWidths[line] * this.settings.getSize();
    }

    /**
     * The left side of the line, relative to the X position the text gets drawn at. That's 0 for normal text, minus half of the width of the line for centered text, and minus its whole width for text
     * that is aligned to the right.
     *
     * @param line from 0 to {@link #getLineCount()} - 1, everything else throws an exception
     */
    public float getLineX(int line) {
        return TextMesh.getAlignmentOffset(this.settings.getAlignment(), this.getLineWidth(line));
    }

    /** The top of the line, relative to the Y position the text gets drawn at. */
    public float getLineY(int line) {
        return line * this.getLineHeight();
    }

    /**
     * Returns the line that is closest to the position.
     *
     * @param y relative to the Y position the text gets drawn at, for example {@code mouseY - y}
     * @return 0 for empty text, although it has no lines. So check {@link #getLineCount()} before passing the result to methods like {@link #getLineStart(int)}, or they throw an exception.
     */
    public int getLineAt(float y) {
        return Math.clamp((long)Math.floor(y / this.getLineHeight()), 0, Math.max(0, this.layout().lineCount - 1));
    }

    /**
     * Returns the line a character is in. Line breaks and hidden spaces belong to the line in front of them.
     *
     * @return 0 for empty text, although it has no lines. So check {@link #getLineCount()} before passing the result to methods like {@link #getLineStart(int)}, or they throw an exception.
     */
    public int getLineOf(int index) {
        return this.layout().findLine(this.toCodepointIndex(index));
    }

    // ---------------------------------------- Characters ----------------------------------------

    /**
     * Where a caret has to be to stand in front of the character at the index, or behind the text if the index is its length. Relative to the X position the text gets drawn at. Inside of things like
     * emojis, which consist of multiple characters, it's in front of them.
     */
    public float getCaretX(int index) {
        GlyphLayout layout = this.layout();
        if (layout.lineCount == 0) return 0.0F;
        int codepoint = this.toCodepointIndex(index);
        return this.getLineX(layout.findLine(codepoint)) + (this.findCaret(codepoint) * this.settings.getSize());
    }

    /** The top of the line the caret is in, relative to the Y position the text gets drawn at. */
    public float getCaretY(int index) {
        return this.getLineY(this.getLineOf(index));
    }

    /**
     * Returns the index the caret should move to when someone clicks at a position, which is the closest one in the closest line. Never returns an index inside of things like emojis, which consist of
     * multiple characters.
     *
     * @param x relative to the X position the text gets drawn at, for example {@code mouseX - x}
     * @param y relative to the Y position the text gets drawn at, for example {@code mouseY - y}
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
     * @param x relative to the X position the text gets drawn at, for example {@code mouseX - x}
     * @param y relative to the Y position the text gets drawn at, for example {@code mouseY - y}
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
     * @param x relative to the X position the text gets drawn at, for example {@code mouseX - x}
     * @param y relative to the Y position the text gets drawn at, for example {@code mouseY - y}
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
     * Returns the areas that a part of the text covers, for example to draw a selection or to underline a link. There is one for every line that has at least one of the characters, so blank lines
     * inside of a selection have none.
     *
     * <p>The areas are relative to the position the text gets drawn at. They are as high as a line without the {@link TextSettings.Builder#lineSpacing(float)}, so there are gaps between them if the
     * text has one.</p>
     *
     * @param start can also be behind the end, which is practical for selections
     * @param end the index behind the last character
     * @return empty if there are no visible characters between both indexes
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
