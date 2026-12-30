package de.keksuccino.persephone.media.subtitle.tx3g;

import de.keksuccino.persephone.media.subtitle.tx3g.TextSample.Range;
import de.keksuccino.persephone.media.subtitle.tx3g.TextSample.Syllable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static de.keksuccino.persephone.media.subtitle.tx3g.TimedTextScene.*;
import static org.junit.jupiter.api.Assertions.*;

class TextSampleTest {

    private static final int RED = 0xFF0000FF;

    private static TextSample read(byte[] data) {
        return TextSample.read(data, 0, data.length, false);
    }

    private static TextSample read(String text, byte[]... boxes) {
        return read(createSample(text, boxes));
    }

    private static String getText(TextSample sample) {
        return new String(sample.getCharacters(), 0, sample.getCharacters().length);
    }

    @Test
    void aSampleWithoutTextIsNothing() {
        for (byte[] data : new byte[][] {{}, {0}, {0, 0}, {0, 5}, createSample("", styles(style(0, 1, 1, 0, 10, RED)))}) assertNull(read(data));
    }

    @ParameterizedTest
    @ValueSource(strings = {"UTF-8", "UTF-16BE", "UTF-16LE"})
    void readsAllEncodings(String name) {
        Charset charset = Charset.forName(name);
        byte[] text = (name.equals("UTF-8") ? "Größe 日本 😀" : "\uFEFFGröße 日本 😀").getBytes(charset);
        TextSample sample = read(join(shorts(text.length), text, styles(style(0, 5, 1, 0, 10, RED))));
        assertEquals("Größe 日本 😀", getText(sample));
        assertEquals(List.of(new StyleRecord(0, 5, 1, 0, 10, RED)), sample.getStyles());
    }

    @Test
    void readsTheOldEncodingOfQuickTime() {
        byte[] text = {(byte) 'G', (byte) 'r', (byte) 0x9A, (byte) 0xA7, 'e'};
        assertEquals("Größe", TimedTextPacket.readText(join(shorts(5), text), true));
        assertEquals("Größe", TimedTextPacket.readText(createSample("Größe"), true));
        assertEquals("", TimedTextPacket.readText(new byte[2], true));
    }

    @Test
    void readsAllBoxes() {
        TextSample sample = read("0123456789", styles(style(1, 3, 2, 5, 30, RED), style(4, 99, 1, 2, 20, WHITE)), box("hlit", shorts(2, 4)), box("hlit", shorts(6, 7)), box("hclr", ints(RED)), box("krok", ints(100), shorts(2), ints(200), shorts(0, 1), ints(350), shorts(1, 5)), box("dlay", ints(700)), box("href", shorts(3, 8), new byte[] {0, 0}), box("blnk", shorts(0, 2)), box("tbox", shorts(1, 2, 3, 4)), box("twrp", new byte[] {1}), box("what", new byte[5]), box("frcd"));
        assertEquals(List.of(new StyleRecord(1, 3, 2, 5, 30, RED), new StyleRecord(4, 10, 1, 2, 20, WHITE)), sample.getStyles());
        assertEquals(List.of(new Range(2, 4), new Range(6, 7)), sample.getHighlights());
        assertEquals(List.of(new Syllable(100L, 200L, new Range(0, 1)), new Syllable(200L, 350L, new Range(1, 5))), sample.getKaraoke());
        assertEquals(List.of(new Range(3, 8)), sample.getLinks());
        assertEquals(List.of(new Range(0, 2)), sample.getBlinks());
        assertEquals(new TextBox(1, 2, 3, 4), sample.getBox());
        assertEquals(List.of(RED, 700L, true, true), List.of(sample.getHighlightColor(), sample.getScrollDelay(), sample.isWrapping(), sample.isForced()));
    }

    /**
     * Some programs count an emoji as one character, others as two. Styles nearly always start and end between two words, which shows what a file means.
     */
    @Test
    void findsOutHowEmojisGetCounted() {
        for (int size = 1; size <= 2; size++) {
            TextSample sample = read("😀 one 😀 two", styles(style(size + 1, size + 4, 1, 1, 10, RED)), box("hlit", shorts((2 * size) + 6, (2 * size) + 9)));
            assertEquals(new StyleRecord(2, 5, 1, 1, 10, RED), sample.getStyles().get(0));
            assertEquals(new Range(8, 11), sample.getHighlights().get(0));
        }
    }

    /**
     * A record of QuickTime only has a start, and everything counts bytes.
     */
    @Test
    void readsTheBoxesOfQuickTime() {
        byte[] first = join(ints(0), shorts(12, 9, 3), new byte[] {StyleRecord.BOLD, 0}, shorts(14, 0xFFFF, 0, 0));
        byte[] second = join(ints(7), shorts(12, 9, 4), new byte[] {StyleRecord.ITALIC, 0}, shorts(16, 0, 0x8000, 0xFFFF));
        byte[] data = createSample("Größe x", box("styl", shorts(2), first, second), box("ftab", shorts(1, 4), new byte[] {6}, text("Geneva")), box("hlit", ints(8, 9)), box("hclr", shorts(0, 0, 0xFFFF)));
        TextSample sample = TextSample.read(data, 0, data.length, true);
        assertEquals(List.of(new StyleRecord(0, 5, 3, StyleRecord.BOLD, 14, RED), new StyleRecord(5, 7, 4, StyleRecord.ITALIC, 16, 0x0080FFFF)), sample.getStyles());
        assertEquals(Map.of(4, "Geneva"), sample.getFonts());
        assertEquals(List.of(new Range(6, 7)), sample.getHighlights());
        assertEquals(0x0000FFFF, sample.getHighlightColor());
    }

    @Test
    void brokenBoxesDoNotMatter() {
        byte[][] boxes = {box("styl"), box("styl", shorts(500), style(0, 2, 1, 0, 10, RED), new byte[5]), box("hlit", shorts(1)), box("hclr", shorts(1)), box("krok", ints(1), shorts(9), new byte[7]), box("dlay"), box("href"), box("tbox", new byte[7]), box("twrp"), ints(3), text("styl")};
        TextSample sample = read("abc", boxes);
        assertEquals("abc", getText(sample));
        assertEquals(List.of(new StyleRecord(0, 2, 1, 0, 10, RED)), sample.getStyles());
        assertTrue(sample.getHighlights().isEmpty() && sample.getKaraoke().isEmpty());
        assertNull(sample.getBox());
        // The text says that it's longer than the sample
        assertEquals("abc", getText(read(join(shorts(60000), text("abc")))));

        Random random = new Random(3);
        byte[] whole = createSample("Karaoke 😀", styles(style(0, 5, 1, 1, 10, RED), style(6, 8, 1, 1, 10, RED)), box("krok", ints(0), shorts(1), ints(5), shorts(0, 3)), box("hlit", shorts(1, 4)));
        for (int i = 0; i < 2000; i++) {
            byte[] data = whole.clone();
            for (int j = 0; j < 4; j++) data[random.nextInt(data.length)] = (byte) random.nextInt();
            TextSample.read(data, 0, random.nextInt(data.length + 1), i % 2 == 0);
        }
    }

    @Test
    void readsFontsWithSeveralNames() {
        Map<Integer, String> fonts = SampleEntry.read(new TimedTextSetup.Entry(false, entryWithFonts("Serif, Times", "Größe"))).fonts();
        assertEquals("Serif", SampleEntry.getFont(fonts, 1));
        assertEquals("Größe", SampleEntry.getFont(fonts, 2));
        assertNull(SampleEntry.getFont(fonts, 3));
    }

    private static byte[] entryWithFonts(String first, String second) {
        byte[] table = box("ftab", shorts(2, 1), new byte[] {(byte) text(first).length}, text(first), shorts(2), new byte[] {(byte) text(second).length}, text(second));
        return join(new byte[8], ints(0), new byte[6], box(NO_BOX), style(0, 0, 1, 0, 18, WHITE), table);
    }

    @Test
    void brokenEntriesGiveDefaultValues() {
        for (boolean quickTime : new boolean[] {false, true}) {
            SampleEntry entry = SampleEntry.read(new TimedTextSetup.Entry(quickTime, new byte[20]));
            assertEquals(List.of(1, -1, 0), List.of(entry.horizontal(), entry.vertical(), entry.background()));
        }
        byte[] utf16 = join(new byte[] {2}, "\uFEFF".getBytes(StandardCharsets.UTF_16BE));
        assertEquals(1, SampleEntry.read(new TimedTextSetup.Entry(false, join(new byte[38], box("ftab", shorts(9, 1), utf16)))).fonts().size());
    }

}
