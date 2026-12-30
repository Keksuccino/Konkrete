package de.keksuccino.persephone.media.subtitle.tx3g;

import de.keksuccino.persephone.media.subtitle.ass.script.AssStyle;
import de.keksuccino.persephone.media.subtitle.tx3g.TextSample.Range;
import de.keksuccino.persephone.media.subtitle.tx3g.TextSample.Syllable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Writes the text of one sample with the tags of a script. The text gets split into runs, where every character of a run looks the same during the whole subtitle.<br><br>
 *
 * Highlighted text can have a box behind its characters. Scripts can only have that for a whole event, so it needs a second event behind the text, which has exactly the same characters and tags, but
 * only the boxes are visible. Then both events have the same layout, and the boxes are at the right places.
 */
final class TextWriter {

    private static final int BOLD_WEIGHT = 700;
    /** Scripts count the height of a line as the size of a font, which is a bit more than the size everywhere else. How much depends on the font, this is between the common ones. */
    private static final double LINE_HEIGHT = 1.2;
    /** Limits for the size of placed text, as parts of the height of the script. */
    private static final double MIN_SIZE = 0.03;
    private static final double MAX_SIZE = 0.5;
    /** Limits for the size of text in normal subtitles, compared to the default style of the track. */
    private static final double MIN_RELATIVE_SIZE = 0.5;
    private static final double MAX_RELATIVE_SIZE = 4.0;
    /** The fonts that programs write if nobody has chosen one, in lower case. The specification has the names with "serif" for the default fonts of the computer. */
    private static final Set<String> DEFAULT_FONTS = Set.of("", "arial", "helvetica", "serif", "sans-serif", "sans serif", "sans");
    private static final Set<String> SANS_SERIF_FONTS = Set.of("", "sans-serif", "sans serif", "sans");

    // Colors are 0xBBGGRR here, like in scripts
    private static final int KARAOKE_COLOR = 0x00D7FF;
    /** For text that already has nearly the {@link #KARAOKE_COLOR}. */
    private static final int OTHER_KARAOKE_COLOR = 0xFFFFFF;
    private static final int LINK_COLOR = 0xFFB46E;

    /** How long blinking text is visible and invisible in milliseconds. */
    private static final int BLINK_VISIBLE = 700;
    private static final int BLINK_PERIOD = 1000;
    /** Longer subtitles stop blinking after this many times. */
    private static final int MAX_BLINKS = 300;
    /**
     * Broken samples can have thousands of runs that all change thousands of times. If the text gets longer than this, the rest of it stays without animations. Real ones need a few thousand
     * characters.
     */
    private static final int MAX_ANIMATED_LENGTH = 256 * 1024;
    /** Invisible. Keeps a backslash from changing the meaning of what comes after it. */
    private static final int SEPARATOR = 0x2060;

    private final TextSample sample;
    private final SampleEntry entry;
    private final TextPlacement placement;
    private final AssStyle style;
    private final int scriptHeight;
    private final SampleClock clock;
    private final int start;
    private final int end;
    /** Tags that every run needs, because {@code \r} removes them. */
    private final String commonTags;
    private final StringBuilder target = new StringBuilder();

    /**
     * @param style The style of the text event.
     * @param start The first character that gets written. Everything between it and the end has to be more than spaces.
     */
    TextWriter(@NotNull TextSample sample, @NotNull SampleEntry entry, @NotNull TextPlacement placement, @NotNull AssStyle style, int scriptHeight, @NotNull SampleClock clock, int start, int end) {
        this.sample = sample;
        this.entry = entry;
        this.placement = placement;
        this.style = style;
        this.scriptHeight = scriptHeight;
        this.clock = clock;
        this.start = start;
        this.end = end;
        this.commonTags = this.isVertical() ? "\\frz-90" : "";
    }

    private boolean isVertical() {
        return (this.placement.box() != null) && this.entry.has(SampleEntry.VERTICAL_TEXT);
    }

    /**
     * If there is highlighted text that needs a box.
     */
    boolean hasHighlight() {
        for (Range range : this.sample.getHighlights()) {
            if ((range.start() < this.end) && (range.end() > this.start) && (range.start() < range.end())) return true;
        }
        return false;
    }

    /**
     * @param boxes If only the boxes behind the highlighted text should be visible. The event needs a style with boxes then.
     */
    @NotNull
    String write(boolean boxes) {
        this.target.setLength(0);
        boolean[] edges = this.findEdges();
        int runStart = this.start;
        for (int i = this.start + 1; i <= this.end; i++) {
            if ((i < this.end) && !edges[i]) continue;
            this.writeRun(runStart, i, boxes);
            runStart = i;
        }
        return this.target.toString();
    }

    /**
     * Finds out where new runs can start.
     */
    private boolean[] findEdges() {
        boolean[] edges = new boolean[this.sample.getCharacters().length + 1];
        for (StyleRecord record : this.sample.getStyles()) {
            edges[record.start()] = true;
            edges[record.end()] = true;
        }
        for (List<Range> ranges : List.of(this.sample.getHighlights(), this.sample.getLinks(), this.sample.getBlinks())) {
            for (Range range : ranges) markEdges(range, edges);
        }
        for (Syllable syllable : this.sample.getKaraoke()) markEdges(syllable.range(), edges);
        return edges;
    }

    private static void markEdges(Range range, boolean[] edges) {
        edges[range.start()] = true;
        edges[range.end()] = true;
    }

    private void writeRun(int start, int end, boolean boxes) {
        int tagsStart = this.target.length();
        this.target.append('{');
        if (start > this.start) this.target.append("\\r");
        this.target.append(this.commonTags);
        StyleRecord record = this.findStyle(start);
        boolean link = contains(this.sample.getLinks(), start);
        boolean highlighted = contains(this.sample.getHighlights(), start);
        this.writeFont(record, link);
        if (boxes) {
            this.writeBoxColor(record, highlighted);
        } else {
            this.writeColors(record, link, highlighted, start);
        }
        // Most subtitles don't need any tags
        if (this.target.length() == (tagsStart + 1)) {
            this.target.setLength(tagsStart);
        } else {
            this.target.append('}');
        }
        this.writeCharacters(start, end);
    }

    private static boolean contains(List<Range> ranges, int index) {
        for (Range range : ranges) {
            if (range.contains(index)) return true;
        }
        return false;
    }

    private StyleRecord findStyle(int index) {
        for (StyleRecord record : this.sample.getStyles()) {
            if ((index >= record.start()) && (index < record.end())) return record;
        }
        return this.entry.style();
    }

    /**
     * Writes everything that changes the layout, so it has to be the same for both events.
     */
    private void writeFont(StyleRecord record, boolean link) {
        String font = this.findFont(record.font());
        if (this.isVertical()) {
            this.target.append("\\fn@").append((font != null) ? font : this.style.fontName());
        } else if (font != null) {
            this.target.append("\\fn").append(font);
        }
        double size = this.findSize(record.size());
        if (size != this.style.fontSize()) this.target.append("\\fs").append(Math.round(size * 100.0) / 100.0);
        if (((record.face() & StyleRecord.BOLD) != 0) && (this.style.weight() != BOLD_WEIGHT)) this.target.append("\\b1");
        if ((record.face() & StyleRecord.ITALIC) != 0) this.target.append("\\i1");
        if (link || ((record.face() & StyleRecord.UNDERLINE) != 0)) this.target.append("\\u1");
    }

    /**
     * @return NULL for the font of the user.
     */
    @Nullable
    private String findFont(int number) {
        String name = SampleEntry.getFont(this.sample.getFonts(), number);
        if (name == null) name = SampleEntry.getFont(this.entry.fonts(), number);
        if (name == null) return null;
        String key = name.toLowerCase(Locale.ROOT);
        if (((number == this.entry.style().font()) ? DEFAULT_FONTS : SANS_SERIF_FONTS).contains(key)) return null;
        // These characters have a meaning in tags
        return ((name.indexOf('\\') >= 0) || (name.indexOf('}') >= 0) || (name.indexOf('(') >= 0)) ? null : name;
    }

    /**
     * @param size The size in the file.
     * @return In units of the script.
     */
    private double findSize(int size) {
        double normal = this.style.fontSize();
        if (size == 0) return normal;
        if (this.placement.unit() > 0.0) return Math.max(MIN_SIZE * this.scriptHeight, Math.min(size * this.placement.unit() * LINE_HEIGHT, MAX_SIZE * this.scriptHeight));
        int defaultSize = this.entry.style().size();
        if ((defaultSize == 0) || (defaultSize == size)) return normal;
        return normal * Math.max(MIN_RELATIVE_SIZE, Math.min((double) size / defaultSize, MAX_RELATIVE_SIZE));
    }

    /**
     * If somebody has chosen the color of the default style. Everybody writes white if not, and invisible text or black text without a background makes no sense.
     */
    private boolean isColorChosen(int color) {
        if ((color & 0xFF) == 0) return false;
        return (color != 0xFFFFFFFF) && ((color != 0xFF) || (this.placement.background() != null));
    }

    private static int toScriptColor(int color) {
        return Integer.reverseBytes(color) & 0xFFFFFF;
    }

    private void writeColors(StyleRecord record, boolean link, boolean highlighted, int index) {
        int normal = this.style.primaryColor() & 0xFFFFFF;
        boolean isDefault = record.color() == this.entry.style().color();
        boolean chosen = !isDefault || this.isColorChosen(record.color());
        int color = chosen ? toScriptColor(record.color()) : normal;
        if (link && isDefault) color = LINK_COLOR;
        // Without a color for highlights, the text and the color behind it get swapped
        if (highlighted && (this.sample.getHighlightColor() == null)) color = this.style.borderColor() & 0xFFFFFF;
        if (color != normal) this.writeColor("\\1c", color);
        // The box behind the text already makes it readable
        if (highlighted || (this.placement.background() != null)) this.target.append("\\bord0\\shad0");
        int opacity = chosen ? (record.color() & 0xFF) : 0xFF;
        if (opacity != 0xFF) this.writeOpacity(opacity);
        this.writeKaraoke(color, index);
        if (contains(this.sample.getBlinks(), index)) this.writeBlinking(opacity);
    }

    private void writeColor(String tag, int color) {
        this.target.append(tag).append(String.format(Locale.ROOT, "&H%06X&", color));
    }

    /**
     * Makes the text transparent together with its border and shadow.
     *
     * @param opacity 0 is invisible, 255 is opaque.
     */
    private void writeOpacity(int opacity) {
        this.writeAlpha("\\1a", 0xFF, opacity);
        this.writeAlpha("\\3a", 0xFF - (this.style.borderColor() >>> 24), opacity);
        this.writeAlpha("\\4a", 0xFF - (this.style.shadowColor() >>> 24), opacity);
    }

    private void writeAlpha(String tag, int styleOpacity, int opacity) {
        this.target.append(tag).append(String.format(Locale.ROOT, "&H%02X&", 0xFF - ((styleOpacity * opacity) / 0xFF)));
    }

    private void writeBoxColor(StyleRecord record, boolean highlighted) {
        if (!highlighted) {
            this.target.append("\\alpha&HFF&");
            return;
        }
        Integer highlight = this.sample.getHighlightColor();
        boolean chosen = (record.color() != this.entry.style().color()) || this.isColorChosen(record.color());
        int color = (highlight != null) ? toScriptColor(highlight) : (chosen ? toScriptColor(record.color()) : (this.style.primaryColor() & 0xFFFFFF));
        int opacity = (highlight != null) ? (highlight & 0xFF) : 0xFF;
        this.target.append("\\alpha&HFF&");
        this.writeColor("\\3c", color);
        this.writeAlpha("\\3a", 0xFF, opacity);
    }

    /**
     * Lets the text change its color while it gets sung. A change at a single moment is an animation that is as short as possible.
     *
     * @param color The color of the text at all other times.
     */
    private void writeKaraoke(int color, int index) {
        List<Syllable> karaoke = this.sample.getKaraoke();
        if (karaoke.isEmpty()) return;
        Integer highlight = this.sample.getHighlightColor();
        int sung = (highlight != null) ? toScriptColor(highlight) : (isSimilar(color, KARAOKE_COLOR) ? OTHER_KARAOKE_COLOR : KARAOKE_COLOR);
        boolean continuous = this.entry.has(SampleEntry.CONTINUOUS_KARAOKE);
        for (int i = 0; (i < karaoke.size()) && (this.target.length() < MAX_ANIMATED_LENGTH); i++) {
            if (!isSung(karaoke.get(i), index, continuous)) continue;
            int start = this.clock.toEventTime(karaoke.get(i).start());
            // The color doesn't have to change between syllables that both contain the text
            while (((i + 1) < karaoke.size()) && isSung(karaoke.get(i + 1), index, continuous)) i++;
            int end = this.clock.toEventTime(karaoke.get(i).end());
            if (end <= Math.max(0, start)) continue;
            this.writeColorChange(start, sung);
            if (!this.clock.hasEnd() || (end < this.clock.duration())) this.writeColorChange(end, color);
        }
    }

    private static boolean isSung(Syllable syllable, int index, boolean continuous) {
        return continuous ? (index < syllable.range().end()) : syllable.range().contains(index);
    }

    private void writeColorChange(int time, int color) {
        // An animation that ends at 0 would end together with the event
        if (time > 0) this.target.append("\\t(").append(time).append(',').append(time).append(',');
        this.writeColor("\\1c", color);
        if (time > 0) this.target.append(')');
    }

    private static boolean isSimilar(int color, int other) {
        int difference = 0;
        for (int shift = 0; shift <= 16; shift += 8) difference += Math.abs(((color >> shift) & 0xFF) - ((other >> shift) & 0xFF));
        return difference < 0x60;
    }

    private void writeBlinking(int opacity) {
        for (int i = 0; (i < MAX_BLINKS) && (this.target.length() < MAX_ANIMATED_LENGTH); i++) {
            int time = (i * BLINK_PERIOD) + BLINK_VISIBLE;
            if (this.clock.hasEnd() && (time >= this.clock.duration())) return;
            this.target.append("\\t(").append(time).append(',').append(time).append(",\\alpha&HFF&)");
            time += BLINK_PERIOD - BLINK_VISIBLE;
            this.target.append("\\t(").append(time).append(',').append(time).append(',');
            this.writeOpacity(opacity);
            this.target.append(')');
        }
    }

    private void writeCharacters(int start, int end) {
        int[] characters = this.sample.getCharacters();
        for (int i = start; i < end; i++) {
            int character = characters[i];
            switch (character) {
                case '\r' -> {
                    // Together with the next one, it's a single line break
                    if (((i + 1) >= characters.length) || (characters[i + 1] != '\n')) this.target.append("\\N");
                }
                case '\n', 0x85, 0x2028, 0x2029 -> this.target.append("\\N");
                case '\t' -> this.target.append(' ');
                case '{', '}' -> this.target.append('\\').append((char) character);
                case '\\' -> this.target.append('\\').appendCodePoint(SEPARATOR);
                default -> {
                    if (isVisible(character)) this.target.appendCodePoint(character);
                }
            }
        }
    }

    /**
     * Control characters and the ones that the specification reserves (section 5.3) must not show anything.
     */
    static boolean isVisible(int character) {
        return (character >= ' ') && ((character < 0x7F) || (character > 0x9F)) && ((character < 0xE000) || (character > 0xE0FF));
    }

}
