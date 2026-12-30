package de.keksuccino.persephone.media.subtitle.tx3g;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * A sample of the track: a text, and boxes behind it that change something (3GPP TS 26.245, section 5.17). All ranges are indexes of characters, with the end behind the last one.
 */
final class TextSample {

    // The types of the boxes
    private static final int STYLES = 0x7374796C;
    private static final int HIGHLIGHT = 0x686C6974;
    private static final int HIGHLIGHT_COLOR = 0x68636C72;
    private static final int KARAOKE = 0x6B726F6B;
    private static final int SCROLL_DELAY = 0x646C6179;
    private static final int LINK = 0x68726566;
    private static final int BOX = 0x74626F78;
    private static final int BLINK = 0x626C6E6B;
    private static final int WRAPPING = 0x74777270;
    private static final int FORCED = 0x66726364;

    /** Real samples have a handful of styles, and one syllable per word or less. Broken ones could make everything very slow. */
    private static final int MAX_RECORDS = 2048;
    private static final int KARAOKE_RECORD_SIZE = 8;

    private final SampleText text;
    private final List<StyleRecord> styles = new ArrayList<>();
    private final List<Range> highlights = new ArrayList<>();
    private final List<Range> links = new ArrayList<>();
    private final List<Range> blinks = new ArrayList<>();
    private final List<Syllable> karaoke = new ArrayList<>();
    private final Map<Integer, String> fonts = new HashMap<>();
    @Nullable
    private Integer highlightColor;
    @Nullable
    private TextBox box;
    private long scrollDelay;
    private boolean wrapping;
    private boolean forced;

    private TextSample(SampleText text) {
        this.text = text;
    }

    /**
     * @param quickTime If it's a sample of QuickTime text, whose boxes have other fields.
     * @return NULL if there is no text, which is how files store the time between two subtitles.
     */
    @Nullable
    static TextSample read(byte @NotNull [] data, int offset, int size, boolean quickTime) {
        if (size <= Short.BYTES) return null;
        ByteBuffer source = ByteBuffer.wrap(data, offset, size).slice();
        int textSize = Math.min(source.getShort() & 0xFFFF, source.remaining());
        if (textSize == 0) return null;
        TextSample sample = new TextSample(SampleText.decode(data, offset + Short.BYTES, textSize, quickTime));
        source.position(Short.BYTES + textSize);
        for (BoxCursor boxes = new BoxCursor(source); boxes.next(); ) {
            if (quickTime) {
                sample.readQuickTimeBox(boxes.getType(), boxes.getContent());
            } else {
                sample.readBox(boxes.getType(), boxes.getContent());
            }
        }
        sample.resolveRanges();
        return sample;
    }

    private void readBox(int type, ByteBuffer content) {
        int size = content.remaining();
        switch (type) {
            case STYLES -> {
                for (int count = readCount(content, StyleRecord.SIZE); count > 0; count--) this.styles.add(StyleRecord.read(content));
            }
            case HIGHLIGHT -> readRange(content, this.highlights);
            case HIGHLIGHT_COLOR -> {
                if (size >= Integer.BYTES) this.highlightColor = content.getInt();
            }
            case KARAOKE -> this.readKaraoke(content);
            case SCROLL_DELAY -> {
                if (size >= Integer.BYTES) this.scrollDelay = content.getInt() & 0xFFFFFFFFL;
            }
            case LINK -> readRange(content, this.links);
            case BOX -> {
                if (size >= TextBox.SIZE) this.box = TextBox.read(content);
            }
            case BLINK -> readRange(content, this.blinks);
            case WRAPPING -> this.wrapping = (size > 0) && (content.get() == 1);
            case FORCED -> this.forced = true;
            default -> {
            }
        }
    }

    /**
     * QuickTime File Format, text sample data.
     */
    private void readQuickTimeBox(int type, ByteBuffer content) {
        switch (type) {
            case STYLES -> {
                for (int count = readCount(content, StyleRecord.QUICK_TIME_SIZE); count > 0; count--) this.styles.add(StyleRecord.readQuickTime(content));
                for (int i = 1; i < this.styles.size(); i++) this.styles.set(i - 1, this.styles.get(i - 1).withRange(this.styles.get(i - 1).start(), this.styles.get(i).start()));
            }
            case SampleEntry.FONT_TABLE -> SampleEntry.readFonts(content, this.fonts);
            case HIGHLIGHT -> {
                if (content.remaining() >= (2 * Integer.BYTES)) this.highlights.add(new Range(content.getInt(), content.getInt()));
            }
            case HIGHLIGHT_COLOR -> {
                if (content.remaining() >= (3 * Short.BYTES)) this.highlightColor = StyleRecord.readQuickTimeColor(content);
            }
            default -> {
            }
        }
    }

    /**
     * Reads how many records a box has. Never more than there are bytes for them.
     */
    private static int readCount(ByteBuffer content, int recordSize) {
        if (content.remaining() < Short.BYTES) return 0;
        int count = content.getShort() & 0xFFFF;
        return Math.min(Math.min(count, content.remaining() / recordSize), MAX_RECORDS);
    }

    private static void readRange(ByteBuffer content, List<Range> target) {
        if ((content.remaining() >= (2 * Short.BYTES)) && (target.size() < MAX_RECORDS)) target.add(new Range(content.getShort() & 0xFFFF, content.getShort() & 0xFFFF));
    }

    private void readKaraoke(ByteBuffer content) {
        if (content.remaining() < Integer.BYTES) return;
        long time = content.getInt() & 0xFFFFFFFFL;
        for (int count = readCount(content, KARAOKE_RECORD_SIZE); count > 0; count--) {
            long end = content.getInt() & 0xFFFFFFFFL;
            this.karaoke.add(new Syllable(time, end, new Range(content.getShort() & 0xFFFF, content.getShort() & 0xFFFF)));
            time = end;
        }
    }

    /**
     * Turns all numbers from the file into indexes. That needs all of them, see {@link SampleText#chooseUnit(int[])}.
     */
    private void resolveRanges() {
        IntStream edges = this.styles.stream().flatMapToInt(style -> IntStream.of(style.start(), style.end()));
        for (List<Range> ranges : List.of(this.highlights, this.links, this.blinks)) edges = IntStream.concat(edges, ranges.stream().flatMapToInt(Range::edges));
        edges = IntStream.concat(edges, this.karaoke.stream().flatMapToInt(syllable -> syllable.range().edges()));
        this.text.chooseUnit(edges.toArray());
        this.styles.replaceAll(style -> style.withRange(this.text.toIndex(style.start()), this.text.toIndex(style.end())));
        this.highlights.replaceAll(this::resolve);
        this.links.replaceAll(this::resolve);
        this.blinks.replaceAll(this::resolve);
        this.karaoke.replaceAll(syllable -> new Syllable(syllable.start(), syllable.end(), this.resolve(syllable.range())));
    }

    private Range resolve(Range range) {
        return new Range(this.text.toIndex(range.start()), this.text.toIndex(range.end()));
    }

    /**
     * Nobody is allowed to change the array.
     */
    int @NotNull [] getCharacters() {
        return this.text.getCharacters();
    }

    /**
     * The parts of the text that don't have the default style.
     */
    @NotNull
    List<StyleRecord> getStyles() {
        return this.styles;
    }

    @NotNull
    List<Range> getHighlights() {
        return this.highlights;
    }

    @NotNull
    List<Range> getLinks() {
        return this.links;
    }

    @NotNull
    List<Range> getBlinks() {
        return this.blinks;
    }

    @NotNull
    List<Syllable> getKaraoke() {
        return this.karaoke;
    }

    /**
     * Fonts that only the sample knows, by their number. Only QuickTime text can have them.
     */
    @NotNull
    Map<Integer, String> getFonts() {
        return this.fonts;
    }

    /**
     * 0xRRGGBBAA, or NULL if the sample doesn't tell it.
     */
    @Nullable
    Integer getHighlightColor() {
        return this.highlightColor;
    }

    /**
     * NULL if the one of the sample entry counts.
     */
    @Nullable
    TextBox getBox() {
        return this.box;
    }

    /**
     * How long a scrolling text stays at its normal place, in ticks of the track.
     */
    long getScrollDelay() {
        return this.scrollDelay;
    }

    /**
     * If the sample asks for long lines to get wrapped.
     */
    boolean isWrapping() {
        return this.wrapping;
    }

    /**
     * If the subtitle should also get shown to people who understand the language of the video.
     */
    boolean isForced() {
        return this.forced;
    }

    record Range(int start, int end) {

        private IntStream edges() {
            return IntStream.of(this.start, this.end);
        }

        boolean contains(int index) {
            return (index >= this.start) && (index < this.end);
        }

    }

    /**
     * A part of the text that gets highlighted for a while.
     *
     * @param start In ticks of the track since the start of the sample, like the end.
     */
    record Syllable(long start, long end, @NotNull Range range) {
    }

}
