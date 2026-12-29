package de.keksuccino.persephone.media.subtitle.ass.script;

import de.keksuccino.persephone.media.subtitle.font.FontSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.ByteArrayOutputStream;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Goes through a script line by line and collects everything in it. The sections can be in any order and exist several times. What is in unknown sections belongs to the section before, which is no problem, because all lines have a
 * name in front that tells what they are.
 */
final class ScriptReader {

    /** Reads 8 bytes of an array at once. The first one is the lowest one. */
    static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    private static final long LOW_BITS = 0x0101010101010101L;
    private static final long HIGH_BITS = 0x8080808080808080L;

    /** Real scripts have less than 100. */
    private static final int MAX_FONTS = 1000;

    private static final byte[] FORMAT = toBytes("Format:");
    private static final byte[] STYLE = toBytes("Style:");
    static final byte[] DIALOGUE = toBytes("Dialogue:");
    private static final byte[] FONT_NAME = toBytes("fontname:");

    private final byte[] data;
    private final int end;
    private final ScriptInfo info;
    private final StyleTable styles;
    private final AssEvents events;
    private final List<FontSource> fonts = new ArrayList<>();
    private Section section = Section.NONE;
    /** NULL until there is a line for it, or an event without such a line. */
    @Nullable
    private FormatLine eventFormatLine;
    /** Made out of {@link #eventFormatLine}. */
    @Nullable
    private EventFormat eventFormat;
    private final EventFormat.Head head = new EventFormat.Head();
    /** The font whose data comes line by line, or NULL. */
    @Nullable
    private String fontName;
    private final ByteArrayOutputStream fontData = new ByteArrayOutputStream(0);

    /**
     * @param data UTF-8.
     */
    ScriptReader(byte @NotNull [] data, @NotNull ScriptInfo info, @NotNull StyleTable styles, @NotNull AssEvents events) {
        this.data = data;
        this.info = info;
        this.styles = styles;
        this.events = events;
        this.end = data.length;
    }

    private static byte[] toBytes(String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    /**
     * If a line starts with a text.
     */
    static boolean startsWith(byte @NotNull [] data, int start, int end, byte @NotNull [] text) {
        if ((end - start) < text.length) return false;
        for (int i = 0; i < text.length; i++) {
            if (data[start + i] != text[i]) return false;
        }
        return true;
    }

    /**
     * Reads the complete script.
     */
    void read() {
        byte[] data = this.data;
        int position = 0;
        while (position < this.end) {
            if ((data[position] == '\r') || (data[position] == '\n')) {
                position++;
            } else if (data[position] == 0) {
                // Scripts end like the strings of C
                break;
            } else if (startsWith(data, position, this.end, TextDecoder.BYTE_ORDER_MARK)) {
                position += TextDecoder.BYTE_ORDER_MARK.length;
            } else {
                int lineEnd = this.findLineEnd(position);
                this.readLine(position, lineEnd);
                position = lineEnd;
            }
        }
        this.finishFont();
    }

    /**
     * Searches for the first byte that is a line break or 0.
     */
    private int findLineEnd(int position) {
        byte[] data = this.data;
        for (int last = this.end - Long.BYTES; position <= last; ) {
            // The highest bit of every byte that is less than 14, up to the first one of them. The ones after it can be wrong.
            long bytes = (long) LONGS.get(data, position);
            long found = (bytes - (LOW_BITS * 14L)) & ~bytes & HIGH_BITS;
            if (found == 0L) {
                position += Long.BYTES;
                continue;
            }
            position += Long.numberOfTrailingZeros(found) >> 3;
            if (isLineEnd(data[position])) return position;
            position++;
        }
        while ((position < this.end) && !isLineEnd(data[position])) position++;
        return position;
    }

    private static boolean isLineEnd(byte character) {
        return (character == '\n') || (character == '\r') || (character == 0);
    }

    private void readLine(int start, int end) {
        start = FieldReader.skipSpaces(this.data, start, end);
        if ((start < end) && (this.data[start] == '[') && this.readSectionName(start, end)) return;
        switch (this.section) {
            case INFO -> this.info.readLine(this.data, start, end);
            case STYLES -> this.readStyleLine(start, end);
            case EVENTS -> this.readEventLine(start, end);
            case FONTS -> this.readFontLine(start, end);
            case NONE -> {
            }
        }
    }

    /**
     * @return False if the line isn't the start of a section.
     */
    private boolean readSectionName(int start, int end) {
        for (Section section : Section.VALUES) {
            for (byte[] name : section.names) {
                if (!this.isSectionName(start, end, name)) continue;
                this.section = section;
                if (section == Section.STYLES) this.info.setVersion((name == Section.SSA_STYLES) ? ScriptVersion.SSA : ScriptVersion.ASS);
                return true;
            }
        }
        if ((this.section != Section.FONTS) || (this.data[end - 1] != ']')) return false;
        // The data of fonts can start with a bracket too, but it has no lower case letters. So this is a section that nobody knows, like the one for images, and it must not become a part of the font.
        for (int i = start; i < end; i++) {
            if ((this.data[i] >= 'a') && (this.data[i] <= 'z')) {
                this.finishFont();
                return true;
            }
        }
        return false;
    }

    /**
     * @param name The name of the section in lower case.
     */
    private boolean isSectionName(int start, int end, byte[] name) {
        if ((end - start) < name.length) return false;
        for (int i = 0; i < name.length; i++) {
            int character = this.data[start + i];
            if ((character >= 'A') && (character <= 'Z')) character += 'a' - 'A';
            if (character != name[i]) return false;
        }
        return true;
    }

    private void readStyleLine(int start, int end) {
        if (startsWith(this.data, start, end, FORMAT)) {
            FormatLine format = FormatLine.parse(this.data, start + FORMAT.length, end);
            this.styles.setFormat(format);
            this.info.onFormatLine(format, (this.info.getVersion() == ScriptVersion.ASS) ? FormatLine.ASS_STYLES : FormatLine.SSA_STYLES);
        } else if (startsWith(this.data, start, end, STYLE)) {
            this.styles.readStyle(this.data, start + STYLE.length, end, this.info.getVersion());
        }
    }

    private void readEventLine(int start, int end) {
        if (startsWith(this.data, start, end, DIALOGUE)) {
            start = FieldReader.skipSpaces(this.data, start + DIALOGUE.length, end);
            if (this.eventFormat == null) this.eventFormat = EventFormat.forFile(this.getEventFormatLine());
            if (this.eventFormat.readHead(this.data, start, end, this.styles, this.head)) this.events.add(this.eventFormat, this.head, false, start, end - start);
        } else if (startsWith(this.data, start, end, FORMAT)) {
            FormatLine format = FormatLine.parse(this.data, start + FORMAT.length, end);
            // Without this, a script with the same line in front of every event would have too many formats
            if (!format.equals(this.eventFormatLine)) this.eventFormat = null;
            this.eventFormatLine = format;
            this.info.onFormatLine(format, (this.info.getVersion() == ScriptVersion.ASS) ? FormatLine.ASS_EVENTS : FormatLine.SSA_EVENTS);
            this.info.onEventFormatLine(this.styles);
        }
    }

    /**
     * The format of the events, which is the one of the specification if the script has none.
     */
    @NotNull
    FormatLine getEventFormatLine() {
        if (this.eventFormatLine == null) this.eventFormatLine = (this.info.getVersion() == ScriptVersion.SSA) ? FormatLine.SSA_EVENTS : FormatLine.ASS_EVENTS;
        return this.eventFormatLine;
    }

    private void readFontLine(int start, int end) {
        if (startsWith(this.data, start, end, FONT_NAME)) {
            this.finishFont();
            start = FieldReader.skipSpaces(this.data, start + FONT_NAME.length, end);
            this.fontName = new String(this.data, start, end - start, StandardCharsets.UTF_8);
        } else if (this.fontName != null) {
            this.fontData.write(this.data, start, end - start);
        }
    }

    /**
     * Nothing marks the end of a font, so it ends with the next one or with the script.
     */
    private void finishFont() {
        if (this.fontName == null) return;
        if ((this.fontData.size() > 0) && (this.fonts.size() < MAX_FONTS)) this.fonts.add(new EmbeddedFont(this.fontName, this.fontData.toByteArray()));
        this.fontName = null;
        this.fontData.reset();
    }

    /**
     * The fonts in the script.
     */
    @NotNull
    List<FontSource> getFonts() {
        return this.fonts;
    }

    private enum Section {

        NONE,
        INFO("[script info]"),
        STYLES("[v4 styles]", "[v4+ styles]", "[v4++ styles]"),
        EVENTS("[events]"),
        FONTS("[fonts]");

        private static final Section[] VALUES = values();
        private static final byte[] SSA_STYLES = STYLES.names[0];

        private final byte[][] names;

        Section(String... names) {
            this.names = new byte[names.length][];
            for (int i = 0; i < names.length; i++) this.names[i] = toBytes(names[i]);
        }

    }

}
