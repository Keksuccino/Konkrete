package de.keksuccino.persephone.media.subtitle.font;

import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OpenTypeFontTest {

    @Test
    void readsRealFont() {
        OpenTypeFont font = BundledFonts.getDefault();
        assertEquals(new FontNames(List.of("Noto Sans"), List.of(), List.of("Noto Sans Regular"), "NotoSans-Regular"), font.getNames());
        assertEquals(400, font.getWeight());
        assertFalse(font.isBold() || font.isItalic() || font.isPostScript());
        assertEquals(1000, font.getUnitsPerEm());
        assertEquals(font.getAscent() + font.getDescent(), font.getLineHeight());
        assertNotNull(font.getTable("GSUB"));
        assertNull(font.getTable("none"));
        Outline outline = new Outline();
        int[] box = new int[4];
        float[] bounds = new float[4];
        int drawn = 0;
        for (int glyph = 0; glyph < font.getGlyphCount(); glyph++) {
            outline.clear();
            assertEquals(font.getBounds(glyph, box), font.getOutline(glyph, outline));
            if (!outline.getBounds(bounds)) continue;
            // Control points can be outside of the box, but never the other way around
            assertTrue(bounds[0] <= box[0] + 1 && -bounds[3] <= box[1] + 1 && bounds[2] >= box[2] - 1 && -bounds[1] >= box[3] - 1, "Glyph " + glyph);
            drawn++;
        }
        assertTrue(drawn > font.getGlyphCount() * 0.9D);
        assertFalse(font.getOutline(font.getGlyph(' '), outline));
        assertTrue(font.getAdvance(font.getGlyph(' ')) > 0);
    }

    @Test
    void readsNamesInAllLanguages() {
        FontNames names = new FontBuilder().names("Test", "Test Bold", "Test-Bold").name(3, 1, 0x411, 1, "テスト").name(3, 1, 0x411, 4, "テスト 太字").name(3, 1, 0x409, 16, "Typographic").name(1, 0, 0, 1, "Mac").name(1, 0, 0, 1, "Test").font().getNames();
        assertEquals(new FontNames(List.of("Test", "テスト"), List.of("Typographic", "Mac"), List.of("Test Bold", "テスト 太字"), "Test-Bold"), names);
    }

    @Test
    void readsMacintoshNamesOnlyWithoutOthers() {
        FontNames names = new FontBuilder().name(1, 0, 0, 1, "\u008Arger").name(1, 0, 0, 4, "Full").name(1, 0, 0, 6, "Bad [Name]").font().getNames();
        assertEquals(new FontNames(List.of("ärger"), List.of(), List.of("Full"), "BadName"), names);
    }

    @Test
    void readsStyle() {
        assertEquals(List.of(400, false, false), getStyle(new FontBuilder()));
        assertEquals(List.of(900, true, true), getStyle(new FontBuilder().os2(900, 0x21, 800, 200)));
        assertEquals(List.of(300, false, false), getStyle(new FontBuilder().os2(3, 0, 800, 200)));
        // Without the table, the header decides
        byte[] head = new byte[54];
        head[45] = 3;
        assertEquals(List.of(700, true, true), getStyle(new FontBuilder().table("OS/2", null).table("head", head)));
        assertEquals(List.of(400, false, false), getStyle(new FontBuilder().os2(0, 0, 800, 200).table("head", head)));
        assertEquals(List.of(700, true, false), getStyle(new FontBuilder().os2(0, 0x20, 800, 200)));
    }

    private static List<Object> getStyle(FontBuilder builder) {
        OpenTypeFont font = builder.font();
        return List.of(font.getWeight(), font.isBold(), font.isItalic());
    }

    @Test
    void sizeComesFromTheWindowsMetrics() {
        assertArrayEquals(new int[] {900, 300}, getHeights(new FontBuilder().os2(400, 0, 900, 300)));
        // Some fonts store negative numbers in the unsigned fields
        assertArrayEquals(new int[] {1000, -200}, getHeights(new FontBuilder().os2(400, 0, 1000, -200)));
        // Without them, it's the general ones, then the typographic ones, then the box around all glyphs
        assertArrayEquals(new int[] {800, 200}, getHeights(new FontBuilder().os2(400, 0, 0, 0)));
        assertArrayEquals(new int[] {700, 300}, getHeights(new FontBuilder().os2(400, 1 << 7, 0, 0)));
        assertArrayEquals(new int[] {700, 300}, getHeights(new FontBuilder().os2(400, 0, 0, 0).table("hhea", hhea(0, 0, 0))));
        assertArrayEquals(new int[] {800, 200}, getHeights(new FontBuilder().table("OS/2", null).table("hhea", hhea(0, 0, 0))));
        // A line gap that makes the complete height 0 counts as missing values too
        assertArrayEquals(new int[] {700, 300}, getHeights(new FontBuilder().os2(400, 0, 0, 0).table("hhea", hhea(800, -200, -1000))));
    }

    private static byte[] hhea(int ascender, int descender, int lineGap) {
        return FontBuilder.concat(new byte[4], FontBuilder.shorts(ascender, descender, lineGap), new byte[24], FontBuilder.shorts(4));
    }

    private static int[] getHeights(FontBuilder builder) {
        OpenTypeFont font = builder.font();
        assertTrue(font.getLineHeight() > 0);
        return new int[] {font.getAscent(), font.getDescent()};
    }

    @Test
    void readsAdvances() {
        OpenTypeFont font = new FontBuilder().table("hhea", FontBuilder.concat(new byte[34], FontBuilder.shorts(2))).font();
        // Glyphs behind the last entry have the same advance
        assertArrayEquals(new int[] {500, 600, 600, 600, 600, 0}, new int[] {font.getAdvance(0), font.getAdvance(1), font.getAdvance(2), font.getAdvance(3), font.getAdvance(9), font.getAdvance(-1)});
        // Without vertical metrics, all glyphs have the typographic height
        assertEquals(1000, font.getVerticalAdvance(1));
        font = new FontBuilder().table("vhea", FontBuilder.concat(new byte[34], FontBuilder.shorts(1))).table("vmtx", FontBuilder.shorts(880, 0)).font();
        assertEquals(880, font.getVerticalAdvance(3));
    }

    @Test
    void scalesToTheLayoutSize() {
        // 256 pixels for a line with 1000 units
        OpenTypeFont font = new FontBuilder().font();
        assertEquals(256 * 64 / 10, font.scale(100), 1);
        assertEquals(128 * 64, font.getScaledAdvance(0));
        assertEquals(154 * 64, font.getScaledAdvance(1));
        // An em has 255.74 pixels, but fonts with instructions can demand whole ones, which are enough for the next pixel here
        FontBuilder builder = new FontBuilder().os2(400, 0, 801, 200).table("hmtx", FontBuilder.shorts(1957, 0, 600, 0, 700, 0, 800, 0));
        assertEquals(500 * 64, builder.font().getScaledAdvance(0));
        byte[] head = FontBuilder.concat(new byte[16], FontBuilder.shorts(1 << 3, 1000), new byte[34]);
        assertEquals(500 * 64, builder.table("head", head).font().getScaledAdvance(0));
        assertEquals(501 * 64, builder.table("fpgm", new byte[10]).font().getScaledAdvance(0));
    }

    @Test
    void readsCollectionsAndCompressedFonts() {
        FontBuilder first = new FontBuilder().names("First", "First", "First");
        FontBuilder second = new FontBuilder().names("Second", "Second", "Second").os2(700, 0, 800, 200);
        List<OpenTypeFont> fonts = OpenTypeFont.readAll(FontSource.of("test", FontBuilder.buildCollection(first, second)));
        assertEquals(List.of(List.of("First"), List.of("Second")), fonts.stream().map(font -> font.getNames().families()).toList());
        assertEquals(700, fonts.get(1).getWeight());
        assertTrue(fonts.get(1).getOutline(1, new Outline()));
        OpenTypeFont compressed = OpenTypeFont.readAll(FontSource.of("test", new FontBuilder().names("Web", "Web", "Web").table("GSUB", new byte[5000]).buildWoff())).get(0);
        assertEquals(List.of("Web"), compressed.getNames().families());
        assertEquals(5000, compressed.getTable("GSUB").length());
        assertTrue(compressed.getOutline(compressed.getGlyph('A'), new Outline()));
    }

    /**
     * All tables of these files are compressed together, so nothing can get read without unpacking the complete file.
     */
    @Test
    void unpacksFontsOnlyWhenTheyGetUsed() throws IOException {
        CountingSource source = new CountingSource(readFile("small.woff2"));
        OpenTypeFont font = OpenTypeFont.readAll(source).get(0);
        OpenTypeFont original = OpenTypeFont.readAll(FontSource.of("test", readFile("small.ttf"))).get(0);
        assertEquals(List.of("Persephone Test"), font.getNames().families());
        // The first read finds out what it is
        assertEquals(2, source.reads);
        for (int glyph = 0; glyph < 24; glyph++) {
            Outline outline = new Outline();
            Outline expected = new Outline();
            assertEquals(original.getOutline(glyph, expected), font.getOutline(glyph, outline));
            assertEquals(getPoints(expected), getPoints(outline));
            assertEquals(original.getAdvance(glyph), font.getAdvance(glyph));
        }
        assertEquals(3, source.reads);
        assertTrue(OpenTypeFont.readAll(FontSource.of("test", Arrays.copyOf(readFile("small.woff2"), 1000))).isEmpty());
    }

    private static List<Float> getPoints(Outline outline) {
        return IntStream.range(0, outline.getPointCount() * 2).mapToObj(i -> (i % 2 == 0) ? outline.getX(i / 2) : outline.getY(i / 2)).toList();
    }

    private static byte[] readFile(String name) throws IOException {
        try (InputStream in = OpenTypeFontTest.class.getResourceAsStream("/fonts/" + name)) {
            return in.readAllBytes();
        }
    }

    @Test
    void ignoresAbsurdNumbersOfParts() {
        // Every one of them would need memory for each font of a collection
        FontBuilder builder = new FontBuilder().names("Test", "x".repeat(10_000), "Test");
        for (int i = 0; i < 1000; i++) builder.table("z" + (char) ('0' + i / 100) + (char) ('0' + i / 10 % 10) + (char) ('0' + i % 10), new byte[4]);
        OpenTypeFont font = builder.font();
        assertNotNull(font.getTable("z000"));
        assertNull(font.getTable("z999"));
        assertEquals(List.of(), font.getNames().fullNames());
        // A few kilobytes can become gigabytes if a compressed font is in a collection many times
        byte[] collection = FontBuilder.concat(FontBuilder.ints(FontDirectory.tag("ttcf"), 0x10000, 1, 16), new FontBuilder().names("Web", "Web", "Web").buildWoff());
        assertTrue(OpenTypeFont.readAll(FontSource.of("test", collection)).isEmpty());
    }

    @Test
    void readsOnlyWhatIsNeeded() {
        byte[] data = new FontBuilder().names("Test", "Test", "Test").table("AAAA", new byte[3_000_000]).table("ZZZZ", new byte[3_000_000]).build();
        CountingSource source = new CountingSource(data);
        OpenTypeFont font = OpenTypeFont.readAll(source).get(0);
        assertTrue(source.reads <= 3 && source.bytes < 50_000, source.reads + " reads with " + source.bytes + " bytes");
        assertTrue(font.getOutline(font.getGlyph('A'), new Outline()));
        assertTrue(source.reads <= 12 && source.bytes < 100_000, source.reads + " reads with " + source.bytes + " bytes");
    }

    @Test
    void readsFilesInsideOfOthers(@TempDir Path folder) throws IOException {
        // Like the ones of a mod. They are no normal files, and their streams can't always jump
        try (FileSystem zip = FileSystems.newFileSystem(folder.resolve("mod.jar"), Map.of("create", "true"))) {
            Path file = Files.write(zip.getPath("test.ttf"), new FontBuilder().names("Test", "Test", "Test").table("AAAA", new byte[2_000_000]).build());
            OpenTypeFont font = OpenTypeFont.readAll(FontSource.of(file)).get(0);
            assertTrue(font.getOutline(font.getGlyph('A'), new Outline()));
            assertThrows(IOException.class, () -> FontSource.of(file).read(Files.size(file) - 1L, 2));
        }
    }

    @Test
    void readsSmallFilesAtOnce() {
        CountingSource source = new CountingSource(new FontBuilder().names("Test", "Test", "Test").table("ZZZZ", new byte[500_000]).build());
        OpenTypeFont font = OpenTypeFont.readAll(source).get(0);
        int reads = source.reads;
        assertTrue(font.getOutline(font.getGlyph('A'), new Outline()));
        assertEquals(500_000, font.getTable("ZZZZ").length());
        assertEquals(reads + 1, source.reads);
    }

    @Test
    void failingReadsOnlyCauseMissingParts() {
        byte[] data = new FontBuilder().names("Test", "Test", "Test").table("ZZZZ", new byte[2_000_000]).build();
        for (int allowed = 0; allowed < 12; allowed++) {
            CountingSource source = new CountingSource(data);
            source.failAfter = allowed;
            for (OpenTypeFont font : OpenTypeFont.readAll(source)) useEverything(font);
        }
    }

    @Test
    void brokenFontsNeverCauseExceptions() {
        assertTrue(OpenTypeFont.readAll(FontSource.of("empty", new byte[0])).isEmpty());
        assertTrue(OpenTypeFont.readAll(FontSource.of("text", new byte[5000])).isEmpty());
        assertTrue(OpenTypeFont.readAll(new FontBuilder().table("glyf", null).source()).isEmpty());
        byte[] original = new FontBuilder().names("Test", "Test", "Test").build();
        Random random = new Random(3L);
        for (int i = 0; i < 5000; i++) {
            byte[] data = (i % 10 == 0) ? Arrays.copyOf(original, random.nextInt(original.length)) : original.clone();
            for (int j = random.nextInt(8); j >= 0 && data.length > 0; j--) data[random.nextInt(data.length)] = (byte) random.nextInt(256);
            for (OpenTypeFont font : OpenTypeFont.readAll(FontSource.of("broken", data))) useEverything(font);
        }
    }

    private static void useEverything(OpenTypeFont font) {
        Outline outline = new Outline();
        for (int glyph = -1; glyph < 6; glyph++) {
            font.getOutline(glyph, outline);
            font.getBounds(glyph, new int[4]);
            font.getScaledAdvance(glyph);
            font.getScaledVerticalAdvance(glyph);
        }
        for (int codepoint : new int[] {-1, 'A', 0x20000}) {
            int glyph = font.getGlyph(codepoint);
            assertTrue(glyph == 0 || glyph < font.getGlyphCount());
            font.getGlyph(codepoint, 0xFE00);
        }
    }

    /** Counts how much gets read. */
    private static final class CountingSource implements FontSource {

        private final FontSource source;
        private int reads;
        private long bytes;
        private int failAfter = Integer.MAX_VALUE;

        private CountingSource(byte[] data) {
            this.source = FontSource.of("test", data);
        }

        @Override
        @NotNull
        public String getName() {
            return "test";
        }

        @Override
        public long getSize() throws IOException {
            return this.source.getSize();
        }

        @Override
        public byte @NotNull [] read(long position, int length) throws IOException {
            if (this.reads == this.failAfter) throw new IOException("Broken on purpose");
            this.reads++;
            this.bytes += length;
            return this.source.read(position, length);
        }

    }

}
