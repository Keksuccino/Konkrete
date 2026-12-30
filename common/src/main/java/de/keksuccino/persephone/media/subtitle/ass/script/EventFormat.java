package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * Knows where the fields of an event are, and reads them in two steps. Files can have hundreds of thousands of events, so only what is needed to find them gets read while opening the file.
 */
final class EventFormat {

    /** How many fields in front of the others are missing in the packets of video files: the layer, the start and the end. The packets have their own way to store them. */
    private static final int PACKET_FIELDS = 3;
    private static final String TEXT = "text";

    /** Only a text, without any other field. */
    static final EventFormat TEXT_ONLY = new EventFormat(List.of(TEXT));
    /** What {@link AssScript#addEvent} writes. */
    static final EventFormat PLACED_TEXT = new EventFormat(Field.STYLE, Field.MARGIN_LEFT, Field.MARGIN_RIGHT, Field.MARGIN_VERTICAL, Field.MARQUEE);

    /** All fields in front of the text. */
    private final Field[] fields;
    /** Events without a text don't exist. */
    private final boolean valid;

    private EventFormat(List<String> names) {
        // Nothing can come after the text, because it can have commas
        int textIndex = names.indexOf(TEXT);
        this.valid = textIndex >= 0;
        this.fields = new Field[Math.max(0, textIndex)];
        for (int i = 0; i < this.fields.length; i++) this.fields[i] = Field.of(names.get(i));
    }

    private EventFormat(Field... fields) {
        this.fields = fields;
        this.valid = true;
    }

    @NotNull
    static EventFormat forFile(@NotNull FormatLine format) {
        return new EventFormat(format.fields());
    }

    /**
     * The format of the packets of video files, after their first two fields.
     */
    @NotNull
    static EventFormat forPackets(@NotNull FormatLine format) {
        List<String> names = format.fields();
        return new EventFormat(names.subList(Math.min(PACKET_FIELDS, names.size()), names.size()));
    }

    /**
     * Reads the fields that decide when the event is visible and how it gets sorted.
     *
     * @return False if the event has too few fields.
     */
    boolean readHead(byte @NotNull [] data, int start, int end, @NotNull StyleTable styles, @NotNull Head target) {
        target.start = 0L;
        target.end = 0L;
        target.layer = 0;
        target.style = 0;
        if (!this.valid) return false;
        FieldReader reader = new FieldReader(data, start, end);
        for (Field field : this.fields) {
            if (!reader.next()) return false;
            switch (field) {
                case START -> target.start = parseTime(data, reader.fieldStart, reader.fieldEnd);
                case END -> target.end = parseTime(data, reader.fieldStart, reader.fieldEnd);
                case LAYER -> target.layer = reader.readInt();
                case STYLE -> target.style = styles.find(data, reader.fieldStart, reader.fieldEnd);
                default -> {
                }
            }
        }
        return true;
    }

    /**
     * Reads the rest of an event that {@link #readHead} accepted.
     */
    @NotNull
    AssEvent readEvent(@NotNull AssScript script, byte @NotNull [] data, int start, int end, @NotNull Head head, int readOrder) {
        int marginLeft = 0;
        int marginRight = 0;
        int marginVertical = 0;
        AssEffect effect = null;
        AssMarquee marquee = null;
        FieldReader reader = new FieldReader(data, start, end);
        for (Field field : this.fields) {
            if (!reader.next()) break;
            switch (field) {
                case MARGIN_LEFT -> marginLeft = reader.readInt();
                case MARGIN_RIGHT -> marginRight = reader.readInt();
                case MARGIN_VERTICAL -> marginVertical = reader.readInt();
                case EFFECT -> effect = AssEffect.parse(data, reader.fieldStart, reader.fieldEnd);
                case MARQUEE -> marquee = AssMarquee.parse(data, reader.fieldStart, reader.fieldEnd);
                default -> {
                }
            }
        }
        int textStart = reader.getPosition();
        int textEnd = end;
        while ((textEnd > textStart) && ((data[textEnd - 1] == ' ') || (data[textEnd - 1] == '\t') || (data[textEnd - 1] == '\r'))) textEnd--;
        return new AssEvent(script, head.start, head.end - head.start, head.layer, readOrder, script.getStyles().get(head.style), marginLeft, marginRight, marginVertical, effect, marquee, data, textStart, textEnd);
    }

    /**
     * Reads a time like {@code 0:01:23.45}. All four numbers can have any number of digits, but the last one always counts hundredths of a second, so {@code 1.5} means 1.05 seconds.
     *
     * @return In milliseconds. 0 if something is missing.
     */
    static long parseTime(byte @NotNull [] data, int position, int end) {
        long time = 0L;
        for (int i = 0; i < 4; i++) {
            if (i > 0) {
                if ((position >= end) || (data[position] != ((i == 3) ? '.' : ':'))) return 0L;
                position++;
            }
            while ((position < end) && NumberReader.isSpace(data[position])) position++;
            boolean negative = (position < end) && (data[position] == '-');
            if (negative || ((position < end) && (data[position] == '+'))) position++;
            int first = position;
            long number = 0L;
            for (; (position < end) && (data[position] >= '0') && (data[position] <= '9'); position++) number = Math.min((number * 10L) + (data[position] - '0'), Integer.MAX_VALUE);
            if (position == first) return 0L;
            if (negative) number = -number;
            time = (i == 3) ? ((time * 1000L) + (number * 10L)) : ((time * 60L) + number);
        }
        return time;
    }

    /**
     * What {@link #readHead} found.
     */
    static final class Head {

        /** In milliseconds, like the end. */
        long start;
        long end;
        int layer;
        /** Index in the {@link StyleTable}. */
        int style;

    }

    private enum Field {

        /** {@link #MARQUEE} has no name, so the files of scripts can't have it. */
        LAYER, START, END, STYLE, MARGIN_LEFT, MARGIN_RIGHT, MARGIN_VERTICAL, EFFECT, MARQUEE, UNKNOWN;

        private static Field of(String name) {
            return switch (name) {
                case "layer" -> LAYER;
                case "start" -> START;
                case "end", "duration" -> END;
                case "style" -> STYLE;
                case "marginl" -> MARGIN_LEFT;
                case "marginr" -> MARGIN_RIGHT;
                case "marginv" -> MARGIN_VERTICAL;
                case "effect" -> EFFECT;
                default -> UNKNOWN;
            };
        }

    }

}
