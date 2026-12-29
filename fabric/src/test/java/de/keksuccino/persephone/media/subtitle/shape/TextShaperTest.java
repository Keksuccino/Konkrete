package de.keksuccino.persephone.media.subtitle.shape;

import de.keksuccino.persephone.file.woff2.Woff2Reader;
import de.keksuccino.persephone.media.subtitle.font.FontSource;
import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextShaperTest {

    private static byte[] file;
    private static OpenTypeFont font;
    private static OpenTypeFont japanese;

    private final TextShaper shaper = new TextShaper();
    private final GlyphRun run = new GlyphRun();

    @BeforeAll
    static void loadFonts() throws IOException {
        file = read("noto_sans");
        font = OpenTypeFont.readAll(FontSource.of("font", file)).get(0);
        japanese = OpenTypeFont.readAll(FontSource.of("font", read("noto_sans_jp"))).get(0);
    }

    private static byte[] read(String name) throws IOException {
        try (InputStream stream = TextShaperTest.class.getResourceAsStream("/assets/persephone/font/noto_sans/" + name + ".woff2")) {
            return Woff2Reader.readFont(stream);
        }
    }

    private static String join(int[] values, int length) {
        return Arrays.stream(values, 0, length).mapToObj(String::valueOf).collect(Collectors.joining(" "));
    }

    private void shape(OpenTypeFont font, String text, boolean vertical, boolean kerning, boolean ligatures) {
        int[] codepoints = text.codePoints().toArray();
        Character.UnicodeScript[] scripts = new Character.UnicodeScript[codepoints.length];
        BidiText.resolveScripts(codepoints, 0, codepoints.length, scripts);
        this.shaper.shape(font, codepoints, 0, codepoints.length, 0, codepoints.length, scripts[0], null, false, vertical, kerning, ligatures, this.run);
    }

    private void assertShape(OpenTypeFont font, String text, String glyphs, String clusters) {
        this.shape(font, text, false, true, true);
        assertEquals(glyphs, join(this.run.glyph, this.run.length));
        assertEquals(clusters, join(this.run.cluster, this.run.length));
    }

    @Test
    void movesLettersTogether() {
        this.shape(font, "AVATAR To", false, false, true);
        for (int i = 0; i < this.run.length; i++) assertEquals(font.getScaledAdvance(this.run.glyph[i]), this.run.advanceX[i]);
        this.shape(font, "AVATAR To", false, true, true);
        int[] kerning = {-40, -40, -70, -70, 0, 0, 0, -70, 0};
        for (int i = 0; i < this.run.length; i++) assertEquals(font.getScaledAdvance(this.run.glyph[i]) + font.scale(kerning[i]), this.run.advanceX[i], 1);
    }

    @Test
    void combinesLettersAndMarks() {
        this.assertShape(font, "\u00E9x", "171 91", "0 1");
        this.assertShape(font, "e\u0301x", "171 91", "0 2");
        this.assertShape(font, "\u03A9\u0301", "348", "0");
        // No letter exists for these ones. The order of the marks is always the same, and they don't take any space
        this.assertShape(font, "x\u0301\u0323", "91 2696 2665", "0 0 0");
        this.assertShape(font, "x\u0323\u0301", "91 2696 2665", "0 0 0");
        assertArrayEquals(new int[] {0, 0}, Arrays.copyOfRange(this.run.advanceX, 1, 3));
        assertEquals(font.scale(34) - font.getScaledAdvance(91) + font.scale(529), this.run.offsetX[1], 2);
    }

    @Test
    void usesFeaturesOfFont() {
        this.assertShape(font, "fi", "1654", "0");
        this.assertShape(font, "1\u20442", "2273 533 2264", "0 1 2");
        this.shape(font, "fi", false, true, false);
        assertEquals("73 76", join(this.run.glyph, this.run.length));
    }

    @Test
    void keepsNumeratorOnTheLeft() {
        this.assertShape(font, "2\u20441", "2274 533 2263", "0 1 2");
        String expected = join(this.run.glyph, this.run.length);
        int[] codepoints = "1\u20442".codePoints().toArray();
        this.shaper.shape(font, codepoints, 0, 3, 0, 3, Character.UnicodeScript.LATIN, null, true, false, true, true, this.run);
        assertEquals(expected, join(this.run.glyph, this.run.length));
        assertEquals("2 1 0", join(this.run.cluster, this.run.length));
    }

    @Test
    void splitsLongRuns() {
        this.shape(font, "word ", false, true, true);
        int[] glyphs = Arrays.copyOf(this.run.glyph, this.run.length);
        int[] codepoints = "word ".repeat(1000).codePoints().toArray();
        for (boolean rightToLeft : new boolean[] {false, true}) {
            this.shaper.shape(font, codepoints, 0, 5000, 0, 5000, Character.UnicodeScript.LATIN, null, rightToLeft, false, true, true, this.run);
            assertEquals(5000, this.run.length);
            for (int i = 0; i < 5000; i++) {
                int character = rightToLeft ? 4999 - i : i;
                assertEquals(character, this.run.cluster[i]);
                assertEquals(glyphs[character % 5], this.run.glyph[i]);
            }
        }
    }

    @Test
    void joinsLettersOfLongRuns() {
        // The forms are isolated, final, initial and medial. The text has no spaces, so it gets split between two joined letters
        int[] codepoints = "\u0628".repeat(3000).codePoints().toArray();
        OpenTypeFont arabic = new TinyFont("\u0628\uFE8F\uFE90\uFE91\uFE92", 0).font();
        this.shaper.shape(arabic, codepoints, 0, 3000, 0, 3000, Character.UnicodeScript.ARABIC, null, true, false, true, true, this.run);
        assertEquals("3 " + "5 ".repeat(2998) + "4", join(this.run.glyph, this.run.length));
    }

    @Test
    void hidesInvisibleCharactersOfLongRuns() {
        // Without a glyph for spaces, they disappear
        int[] codepoints = "a\u200B".repeat(1500).codePoints().toArray();
        this.shaper.shape(new TinyFont("a", 0).font(), codepoints, 0, 3000, 0, 3000, Character.UnicodeScript.LATIN, null, false, false, true, true, this.run);
        assertEquals(1500, this.run.length);
        for (int i = 0; i < 1500; i++) assertEquals(i * 2, this.run.cluster[i]);
    }

    @Test
    void survivesThousandsOfMarks() {
        int[] codepoints = ("a" + "\u0301".repeat(200_000)).codePoints().toArray();
        // Takes about 0.2 seconds. If the time grows with the square of the length, it's more than 20
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> this.shaper.shape(font, codepoints, 0, codepoints.length, 0, codepoints.length, Character.UnicodeScript.LATIN, null, false, false, true, true, this.run));
        assertEquals(200_000, this.run.length);
    }

    @Test
    void hidesInvisibleCharacters() {
        this.assertShape(font, "a\u200Bb\u200D\u200Cc", "68 3 69 3 3 70", "0 1 2 2 4 5");
        assertEquals(0, this.run.advanceX[1] | this.run.advanceX[3] | this.run.advanceX[4]);
    }

    @Test
    void replacesMissingSpaces() {
        // A third of an em, the width of a digit, and an em. The font only has the normal space
        TinyFont tiny = new TinyFont("a 0", 0).advance(3, 600);
        assertEquals("1 2+333 1 2+600 1 2+1000", tiny.getPositions("a\u2004a\u2007a\u2003"));
    }

    @Test
    void shapesDevanagari() {
        this.assertShape(font, "\u0939\u093F\u0928\u094D\u0926\u0940", "4022 3924 4230 3899 3930", "0 0 2 4 4");
        this.assertShape(font, "\u0930\u094D\u0915\u093F", "4069 3935 4035", "0 0 0");
        this.assertShape(font, "\u0935\u093F\u0926\u094D\u092F\u093E\u0930\u094D\u0925\u0940", "4023 3997 4373 3881 3983 4421", "0 0 2 2 6 6");
    }

    @Test
    void shapesJapanese() {
        this.assertShape(japanese, "\u300C\u3042\u300D\u30FC\u3002", "1150 1203 1151 1387 1140", "0 1 2 3 4");
        this.assertShape(japanese, "\u304B\u3099", "1213", "0");
        this.assertShape(japanese, "\u845B\uDB40\uDD00\u845B", "11120 1 11120", "0 0 2");
        this.shape(japanese, "\u300C\u3042\u300D\u30FC\u3002", true, true, true);
        assertEquals("15229 16758 15230 16939 15204", join(this.run.glyph, this.run.length));
        assertEquals(japanese.getScaledVerticalAdvance(1203), this.run.advanceX[1]);
    }

    @Test
    void looksAtTextAroundRun() {
        int[] codepoints = {0x628, 0x628, 0x628};
        OpenTypeFont arabic = new TinyFont("\u0628\uFE8F\uFE90\uFE91\uFE92", 0).font();
        this.shaper.shape(arabic, codepoints, 1, 2, 1, 2, Character.UnicodeScript.ARABIC, null, true, false, true, true, this.run);
        assertEquals("2 1", this.run.glyph[0] + " " + this.run.cluster[0]);
        this.shaper.shape(arabic, codepoints, 1, 2, 0, 3, Character.UnicodeScript.ARABIC, null, true, false, true, true, this.run);
        assertEquals(5, this.run.glyph[0]);
        this.shaper.shape(arabic, codepoints, 1, 2, 0, 2, Character.UnicodeScript.ARABIC, null, true, false, true, true, this.run);
        assertEquals(3, this.run.glyph[0]);
    }

    @Test
    void placesMarksWithoutHelpOfFont() {
        // The marks have boxes from (0, 0) to (100, 100). They get centered over the advance of the letter, on top of each other, with a gap
        TinyFont tiny = new TinyFont("a\u0301\u0302\u0323", 0).box(2, 0, 0, 100, 100).box(3, 0, 0, 100, 100).box(4, 0, 0, 100, 100);
        assertEquals("1 2+0@-300,562", tiny.getPositions("a\u0301"));
        assertEquals("1 2+0@-300,562 3+0@-300,725", tiny.getPositions("a\u0301\u0302"));
        assertEquals("1 4+0@-300,-162", tiny.getPositions("a\u0323"));
    }

    @Test
    void survivesDamagedFonts() {
        ByteBuffer directory = ByteBuffer.wrap(file);
        Random random = new Random(1);
        int[] codepoints = "Affix \u0439\u0301 \u0939\u093F\u0928\u094D\u0926\u0940 \u0930\u094D\u0915".codePoints().toArray();
        int damaged = 0;
        for (int round = 0; round < 60; round++) {
            byte[] data = file.clone();
            for (int i = 0; i < directory.getShort(4); i++) {
                int record = 12 + i * 16;
                String tag = new String(file, record, 4, StandardCharsets.US_ASCII);
                if (!List.of("GSUB", "GPOS", "GDEF").contains(tag)) continue;
                int offset = directory.getInt(record + 8);
                int length = directory.getInt(record + 12);
                for (int j = 0; j < 30; j++) data[offset + random.nextInt(length)] = (byte) (random.nextBoolean() ? 0xFF : random.nextInt(256));
                damaged++;
            }
            OpenTypeFont broken = OpenTypeFont.readAll(FontSource.of("font", data)).get(0);
            for (Character.UnicodeScript script : List.of(Character.UnicodeScript.LATIN, Character.UnicodeScript.DEVANAGARI)) {
                this.shaper.shape(broken, codepoints, 0, codepoints.length, 0, codepoints.length, script, null, false, false, true, true, this.run);
                for (int i = 0; i < this.run.length; i++) assertTrue(this.run.cluster[i] >= 0 && this.run.cluster[i] < codepoints.length);
            }
        }
        assertEquals(180, damaged);
    }

}
