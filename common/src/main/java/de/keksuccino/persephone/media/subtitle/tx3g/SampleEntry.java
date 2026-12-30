package de.keksuccino.persephone.media.subtitle.tx3g;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * What the samples of a track have in common (3GPP TS 26.245, section 5.16). The older sample entry of QuickTime text has the same things in other places (QuickTime File Format, text sample
 * description).
 *
 * @param flags The flags in this class.
 * @param horizontal Where the text is in its box: 0 is left, 1 is the center, -1 is right.
 * @param vertical 0 is top, 1 is the center, -1 is bottom.
 * @param background Color of the box behind the text, 0xRRGGBBAA. An alpha of 255 is opaque.
 * @param box Where the text is if the sample doesn't tell it.
 * @param style How the text looks where the sample doesn't tell it.
 * @param fonts Names of the fonts by their number.
 */
record SampleEntry(boolean quickTime, int flags, int horizontal, int vertical, int background, @NotNull TextBox box, @NotNull StyleRecord style, @NotNull Map<Integer, String> fonts) {

    static final int SCROLL_IN = 0x20;
    static final int SCROLL_OUT = 0x40;
    /** Karaoke doesn't only highlight the current syllable, but also everything in front of it. */
    static final int CONTINUOUS_KARAOKE = 0x800;
    static final int VERTICAL_TEXT = 0x20000;
    /** The background fills the whole track and not only the box of the text. */
    static final int FILL_REGION = 0x40000;
    /** From the subtitle format of QuickTime. */
    static final int ALL_FORCED = 0x80000000;

    private static final int DIRECTION_SHIFT = 7;
    /** The flags that mean the same in QuickTime text. */
    private static final int QUICK_TIME_FLAGS = SCROLL_IN | SCROLL_OUT | (3 << DIRECTION_SHIFT);
    /** QuickTime text has no transparent colors, but these two flags turn the background off. */
    private static final int QUICK_TIME_NO_BACKGROUND = 0x4000 | 0x8;

    /** The fields that all sample entries have. */
    private static final int COMMON_SIZE = 8;
    private static final int SIZE = COMMON_SIZE + 10 + TextBox.SIZE + StyleRecord.SIZE;
    private static final int QUICK_TIME_SIZE = COMMON_SIZE + 43;
    static final int FONT_TABLE = 0x66746162;
    private static final int WHITE = 0xFFFFFFFF;
    /** For broken entries. */
    private static final SampleEntry DEFAULT = new SampleEntry(false, 0, 1, -1, 0, new TextBox(0, 0, 0, 0), new StyleRecord(0, 0, 0, 0, 0, WHITE), Map.of());

    /**
     * @param entry An entry that is too short gives one with default values.
     */
    @NotNull
    static SampleEntry read(@NotNull TimedTextSetup.Entry entry) {
        ByteBuffer data = ByteBuffer.wrap(entry.data());
        if (data.limit() < (entry.quickTime() ? QUICK_TIME_SIZE : SIZE)) return DEFAULT;
        data.position(COMMON_SIZE);
        return entry.quickTime() ? readQuickTime(data) : readTimedText(data);
    }

    private static SampleEntry readTimedText(ByteBuffer data) {
        int flags = data.getInt();
        int horizontal = data.get();
        int vertical = data.get();
        int background = data.getInt();
        TextBox box = TextBox.read(data);
        StyleRecord style = StyleRecord.read(data);
        // Without any size, nobody has filled the fields, so the text shouldn't be at the top left
        if ((style.size() == 0) && (horizontal == 0) && (vertical == 0)) {
            horizontal = DEFAULT.horizontal;
            vertical = DEFAULT.vertical;
        }
        Map<Integer, String> fonts = new HashMap<>();
        for (BoxCursor boxes = new BoxCursor(data); boxes.next(); ) {
            if (boxes.getType() == FONT_TABLE) readFonts(boxes.getContent(), fonts);
        }
        return new SampleEntry(false, flags, horizontal, vertical, background, box, style, fonts);
    }

    private static SampleEntry readQuickTime(ByteBuffer data) {
        int flags = data.getInt();
        int horizontal = data.getInt();
        int background = StyleRecord.readQuickTimeColor(data);
        TextBox box = TextBox.read(data);
        data.getLong();
        int font = data.getShort() & 0xFFFF;
        int face = data.getShort();
        data.get();
        data.getShort();
        int color = StyleRecord.readQuickTimeColor(data);
        if ((flags & QUICK_TIME_NO_BACKGROUND) != 0) background = 0;
        Map<Integer, String> fonts = new HashMap<>();
        if (data.hasRemaining()) fonts.put(font, readName(data, data.get() & 0xFF));
        // The entry has no size, and the text always starts at the top of its box
        return new SampleEntry(true, flags & QUICK_TIME_FLAGS, horizontal, 0, background, box, new StyleRecord(0, 0, font, face, 0, color), fonts);
    }

    /**
     * Reads the content of a font table. Broken ones give the fonts in front of the broken part.
     */
    static void readFonts(@NotNull ByteBuffer table, @NotNull Map<Integer, String> target) {
        if (table.remaining() < Short.BYTES) return;
        int count = table.getShort() & 0xFFFF;
        for (int i = 0; (i < count) && (table.remaining() >= 3); i++) {
            int font = table.getShort() & 0xFFFF;
            target.put(font, readName(table, table.get() & 0xFF));
        }
    }

    private static String readName(ByteBuffer source, int length) {
        byte[] name = new byte[Math.min(length, source.remaining())];
        source.get(name);
        boolean utf16 = (name.length >= 2) && (name[0] == (byte) 0xFE) && (name[1] == (byte) 0xFF);
        return new String(name, utf16 ? StandardCharsets.UTF_16 : StandardCharsets.UTF_8);
    }

    boolean has(int flag) {
        return (this.flags & flag) != 0;
    }

    boolean scrolls() {
        return this.has(SCROLL_IN | SCROLL_OUT);
    }

    /**
     * The direction of scrolling text: 0 is up, 1 is left, 2 is down, 3 is right.
     */
    int getDirection() {
        return (this.flags >> DIRECTION_SHIFT) & 3;
    }

    /**
     * Returns the first name of a font, or NULL if the table doesn't have it. A font can have several names separated by commas, for computers that don't have the first one.
     */
    @Nullable
    static String getFont(@NotNull Map<Integer, String> fonts, int font) {
        String names = fonts.get(font);
        if (names == null) return null;
        int end = names.indexOf(',');
        return ((end < 0) ? names : names.substring(0, end)).trim();
    }

}
