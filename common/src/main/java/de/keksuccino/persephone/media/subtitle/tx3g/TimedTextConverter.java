package de.keksuccino.persephone.media.subtitle.tx3g;

import de.keksuccino.persephone.media.subtitle.SubtitleOptions;
import de.keksuccino.persephone.media.subtitle.ass.script.AssMarquee;
import de.keksuccino.persephone.media.subtitle.ass.script.AssMarquee.Direction;
import de.keksuccino.persephone.media.subtitle.ass.script.AssScript;
import de.keksuccino.persephone.media.subtitle.ass.script.AssStyle;
import de.keksuccino.persephone.media.subtitle.srt.ScriptStyles;
import de.keksuccino.persephone.media.subtitle.srt.SubtitleStyle;
import de.keksuccino.persephone.media.subtitle.tx3g.TextPlacement.Area;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Locale;

/**
 * Turns the packets of a Timed Text track into events of a script. The script has the aspect ratio of the video, so everything keeps its shape.
 */
public final class TimedTextConverter {

    /** Height of the script. Some numbers in scripts have no fraction, so it's larger than most videos to be exact enough. */
    private static final int HEIGHT = SubtitleStyle.HEIGHT * 4;
    private static final double DEFAULT_ASPECT = 16.0 / 9.0;
    private static final double MAX_ASPECT = 100.0;
    /** The style for the boxes behind highlighted text. */
    private static final String BOX_STYLE = "Box";
    /** Every character gets a box, as large as its border. */
    private static final int BOXES = 3;
    /** Without a border, there would be no boxes. A larger one lets the boxes overlap, which looks uneven at their edges. */
    private static final double BOX_BORDER = 0.01;
    private static final int BOTTOM_CENTER = 2;

    // The layers of the script
    private static final int BACKGROUND_LAYER = 0;
    private static final int BOX_LAYER = 1;
    private static final int TEXT_LAYER = 2;

    private final TimedTextSetup setup;
    private final List<SampleEntry> entries;
    private final boolean onlyForced;
    private final int width;
    private final AssStyle style;
    private final AssScript script;

    /**
     * @param codecPrivate The setup data of the track, made by {@link TimedTextSetup#toBytes()}.
     */
    public TimedTextConverter(byte @NotNull [] codecPrivate, @NotNull SubtitleOptions options) {
        this.setup = TimedTextSetup.parse(codecPrivate);
        this.entries = this.setup.entries().stream().map(SampleEntry::read).toList();
        this.onlyForced = options.onlyForced();
        TextRegion region = this.setup.region();
        double aspect = ((region.videoWidth() > 0.0) && (region.videoHeight() > 0.0)) ? (region.videoWidth() / region.videoHeight()) : DEFAULT_ASPECT;
        this.width = (int) Math.round(HEIGHT * Math.max(1.0 / MAX_ASPECT, Math.min(aspect, MAX_ASPECT)));
        this.style = ScriptStyles.create(options.style(), this.width, HEIGHT);
        AssStyle boxStyle = new AssStyle(BOX_STYLE, this.style.fontName(), this.style.fontSize(), this.style.primaryColor(), this.style.secondaryColor(), this.style.borderColor(), this.style.shadowColor(), this.style.weight(), false, false, false, 1.0, 1.0, 0.0, 0.0, BOXES, BOX_BORDER, 0.0, this.style.alignment(), this.style.marginLeft(), this.style.marginRight(), this.style.marginVertical(), this.style.encoding());
        this.script = new AssScript(List.of(this.style, boxStyle), this.width, HEIGHT);
    }

    /**
     * The script that all packets get added to.
     */
    @NotNull
    public AssScript getScript() {
        return this.script;
    }

    /**
     * Adds a packet, made by {@link TimedTextPacket#create(int, int, byte[])}. Does nothing if the same one exists already.
     *
     * @param time When it gets visible, in milliseconds.
     * @param duration In milliseconds. 0 if it's unknown, then it's visible until the next one starts.
     */
    public void add(byte @NotNull [] data, int offset, int size, long time, long duration) {
        if (size <= TimedTextPacket.HEADER_SIZE) return;
        int entryIndex = TimedTextPacket.getEntry(data, offset);
        if ((entryIndex < 0) || (entryIndex >= this.entries.size())) return;
        SampleEntry entry = this.entries.get(entryIndex);
        TextSample sample = TextSample.read(data, offset + TimedTextPacket.HEADER_SIZE, size - TimedTextPacket.HEADER_SIZE, entry.quickTime());
        if ((sample == null) || (this.onlyForced && !sample.isForced() && !entry.has(SampleEntry.ALL_FORCED))) return;
        int[] characters = sample.getCharacters();
        int alignment = readAlignment(characters);
        int start = (alignment != 0) ? 6 : 0;
        int end = characters.length;
        while ((start < end) && isBlank(characters[start])) start++;
        while ((end > start) && isBlank(characters[end - 1])) end--;
        if (start == end) return;

        TextPlacement placement = TextPlacement.find(this.setup.region(), entry, sample.getBox(), this.width, HEIGHT);
        SampleClock clock = new SampleClock(this.setup.timeScale(), TimedTextPacket.getSkippedMillis(data, offset), duration);
        TextWriter writer = new TextWriter(sample, entry, placement, this.style, HEIGHT, clock, start, end);
        if (placement.box() == null) {
            if (alignment == 0) alignment = placement.alignment();
            this.addText(writer, (alignment == BOTTOM_CENTER) ? "" : ("{\\an" + alignment + "}"), 0, 0, null, time, duration);
        } else {
            if (placement.background() != null) this.addBackground(placement.background(), entry.background(), time, duration);
            this.addPlacedText(writer, sample, entry, placement, clock, time, duration);
        }
    }

    /**
     * Many subtitles in SRT files start with a tag for their alignment, like {@code {\an8}} for the top. Some programs that turn them into Timed Text don't understand it and leave it in the text.
     *
     * @return 1 to 9 like the number pad, or 0 if there is no such tag.
     */
    private static int readAlignment(int[] characters) {
        boolean tag = (characters.length >= 6) && (characters[0] == '{') && (characters[1] == '\\') && (characters[2] == 'a') && (characters[3] == 'n') && (characters[4] >= '1') && (characters[4] <= '9') && (characters[5] == '}');
        return tag ? (characters[4] - '0') : 0;
    }

    private static boolean isBlank(int character) {
        return !TextWriter.isVisible(character) || Character.isWhitespace(character);
    }

    /**
     * @param prefix Tags that count for the whole text.
     */
    private void addText(TextWriter writer, String prefix, int marginLeft, int marginRight, @Nullable AssMarquee marquee, long time, long duration) {
        if (writer.hasHighlight()) this.script.addEvent(BOX_LAYER, BOX_STYLE, marginLeft, marginRight, 0, marquee, prefix + writer.write(true), time, duration);
        this.script.addEvent(TEXT_LAYER, this.style.name(), marginLeft, marginRight, 0, marquee, prefix + writer.write(false), time, duration);
    }

    private void addPlacedText(TextWriter writer, TextSample sample, SampleEntry entry, TextPlacement placement, SampleClock clock, long time, long duration) {
        Area box = placement.box();
        int column = placement.getColumn();
        int row = placement.getRow();
        double x = (column == 0) ? box.left() : ((column == 1) ? ((box.left() + box.right()) / 2.0) : box.right());
        double y = (row == 0) ? box.bottom() : ((row == 1) ? ((box.top() + box.bottom()) / 2.0) : box.top());
        int alignment = placement.alignment();
        double marginLeft = box.left();
        double marginRight = this.width - box.right();
        if (entry.has(SampleEntry.VERTICAL_TEXT)) {
            // It's horizontal text that gets rotated clockwise. So its lines start at the top, and the first one is at the right
            alignment = (3 * column) + (2 - row) + 1;
            marginLeft = 0.0;
            marginRight = this.width - box.getHeight();
        }
        StringBuilder prefix = new StringBuilder().append("{\\an").append(alignment).append("\\pos(").append(format(x)).append(',').append(format(y)).append(')');
        AssMarquee marquee = null;
        if (entry.scrolls() && clock.hasEnd()) {
            marquee = createMarquee(sample, entry, box, clock);
            prefix.append(String.format(Locale.ROOT, "\\clip(%d,%d,%d,%d)", marquee.left(), marquee.top(), marquee.right(), marquee.bottom()));
            // Text that moves sideways can be longer than its box
            boolean sideways = (marquee.direction() == Direction.LEFT) || (marquee.direction() == Direction.RIGHT);
            if (sideways && !entry.has(SampleEntry.VERTICAL_TEXT) && !sample.isWrapping()) prefix.append("\\q2");
        }
        this.addText(writer, prefix.append('}').toString(), toMargin(marginLeft), toMargin(marginRight), marquee, time, duration);
    }

    private static String format(double value) {
        return Double.toString(Math.round(value * 100.0) / 100.0);
    }

    /**
     * 0 would mean the margin of the style.
     */
    private static int toMargin(double margin) {
        int rounded = (int) Math.round(margin);
        return (rounded == 0) ? 1 : rounded;
    }

    /**
     * Section 5.8: the text stays at its normal place for the time of the delay, and moves for the rest of the time.
     */
    private static AssMarquee createMarquee(TextSample sample, SampleEntry entry, Area box, SampleClock clock) {
        boolean in = entry.has(SampleEntry.SCROLL_IN);
        boolean out = entry.has(SampleEntry.SCROLL_OUT);
        Direction direction = switch (entry.getDirection()) {
            case 0 -> Direction.UP;
            case 1 -> Direction.LEFT;
            case 2 -> Direction.DOWN;
            default -> Direction.RIGHT;
        };
        int start = -clock.skipped();
        int end = clock.limit(clock.duration());
        long moving = Math.max(0L, (long) end - clock.toEventTime(sample.getScrollDelay()));
        // Both movements share the time
        if (in && out) moving /= 2L;
        int inEnd = in ? (int) (start + moving) : start;
        int outStart = out ? (int) (end - moving) : end;
        return new AssMarquee(direction, (int) Math.round(box.left()), (int) Math.round(box.top()), (int) Math.round(box.right()), (int) Math.round(box.bottom()), start, inEnd, outStart, end);
    }

    /**
     * @param color 0xRRGGBBAA.
     */
    private void addBackground(Area area, int color, long time, long duration) {
        String shape = String.format(Locale.ROOT, "{\\an7\\pos(0,0)\\bord0\\shad0\\1c&H%06X&\\1a&H%02X&\\p1}m %d %d l %d %d %d %d %d %d", Integer.reverseBytes(color) & 0xFFFFFF, 0xFF - (color & 0xFF), Math.round(area.left()), Math.round(area.top()), Math.round(area.right()), Math.round(area.top()), Math.round(area.right()), Math.round(area.bottom()), Math.round(area.left()), Math.round(area.bottom()));
        this.script.addEvent(BACKGROUND_LAYER, this.style.name(), 0, 0, 0, null, shape, time, duration);
    }

}
