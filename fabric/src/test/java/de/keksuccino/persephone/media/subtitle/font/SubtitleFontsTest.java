package de.keksuccino.persephone.media.subtitle.font;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubtitleFontsTest {

    private static final int ITALIC = 1;
    private static final int BOLD = 1 << 5;

    private static FontBuilder font(String family, String fullName, int weight, int flags) {
        return new FontBuilder().names(family, fullName, fullName.replace(' ', '-')).os2(weight, flags, 800, 200);
    }

    private static SubtitleFonts fonts(FontBuilder... fonts) {
        SubtitleFonts result = new SubtitleFonts(false);
        for (FontBuilder font : fonts) result.add(font.source());
        return result;
    }

    private static String getName(SelectedFont font) {
        return font.font().getNames().fullNames().get(0);
    }

    private static String select(SubtitleFonts fonts, String name, int weight, boolean italic) {
        SelectedFont font = fonts.select(name, weight, italic).getMain();
        return getName(font) + (font.fakeBold() ? " +bold" : "") + (font.fakeItalic() ? " +italic" : "");
    }

    @Test
    void picksTheBestFontOfAFamily() {
        SubtitleFonts fonts = fonts(font("Test", "Test Italic", 400, ITALIC), font("Test", "Test Bold", 700, BOLD), font("Test", "Test Regular", 400, 0), font("Test", "Test Black", 900, 0), font("Other", "Other", 400, 0));
        assertEquals("Test Regular", select(fonts, "Test", 400, false));
        assertEquals("Test Italic", select(fonts, "tEST", 400, true));
        assertEquals("Test Bold", select(fonts, "Test", 700, false));
        assertEquals("Test Black", select(fonts, "Test", 900, false));
        assertEquals("Test Bold +italic", select(fonts, "Test", 700, true));
        assertEquals("Test Regular", select(fonts, "Test", 100, false));
    }

    @Test
    void fakesWhatIsMissing() {
        SubtitleFonts fonts = fonts(font("Test", "Test", 400, 0), font("Marked", "Marked", 400, BOLD | ITALIC));
        assertEquals("Test +bold +italic", select(fonts, "Test", 700, true));
        assertEquals("Test", select(fonts, "Test", 550, false));
        assertEquals("Test +bold", select(fonts, "Test", 551, false));
        // Fonts that call themselves bold never get fake bold, no matter what their weight is
        assertEquals("Marked", select(fonts, "Marked", 900, true));
        SelectedFont font = fonts.select("Test", 400, true).getMain();
        assertEquals(0.34D, font.getShear(), 0.001D);
        assertEquals(0.0D, fonts.select("Test", 400, false).getMain().getShear());
    }

    @Test
    void findsSingleFontsByTheirName() {
        SubtitleFonts fonts = fonts(font("Test", "Test Regular", 400, 0), font("Test", "Test Bold", 700, BOLD));
        // The full name is an exact request, but the weight still decides about fake bold
        assertEquals("Test Bold", select(fonts, "test bold", 400, false));
        assertEquals("Test Regular +bold", select(fonts, "Test Regular", 700, false));
        // TrueType fonts can't get found by their PostScript name, and PostScript fonts not by their full name
        assertEquals("Noto Sans Regular", select(fonts, "Test-Bold", 400, false));
        fonts = fonts(font("Test", "Test Bold", 700, BOLD).table("glyf", null).table("CFF ", new byte[100]));
        assertEquals("Test Bold", select(fonts, "Test-Bold", 400, false));
        assertEquals("Noto Sans Regular", select(fonts, "Test Bold", 400, false));
    }

    @Test
    void theFirstOfEqualFontsWins() {
        SubtitleFonts fonts = fonts(font("Test", "First", 400, 0), font("Test", "Second", 400, 0));
        assertEquals("First", select(fonts, "Test", 400, false));
    }

    @Test
    void sameRequestsGiveTheSameObjects() {
        SubtitleFonts fonts = fonts(font("Test", "Test", 400, 0));
        FontSelection selection = fonts.select("Test", 400, false);
        assertSame(selection, fonts.select("Test", 400, false));
        assertNotSame(selection, fonts.select("Test", 700, false));
        assertSame(selection.getMain(), fonts.select("Test", 401, false).getMain());
        assertSame(selection.find('B'), selection.find('C'));
        assertSame(selection.find('B'), fonts.select("Unknown", 400, false).getMain());
        // Fonts that come later still get found
        assertNotEquals("New", select(fonts, "New", 400, false));
        fonts.add(font("New", "New", 400, 0).source());
        assertEquals("New", select(fonts, "New", 400, false));
    }

    @Test
    void verticalFontsStartWithAnAt() {
        SubtitleFonts fonts = fonts(font("Test", "Test", 400, 0));
        assertTrue(fonts.select("@Test", 400, false).isVertical());
        assertFalse(fonts.select("Test", 400, false).isVertical());
        assertSame(fonts.select("Test", 400, false).getMain(), fonts.select("@Test", 400, false).getMain());
    }

    @Test
    void fontsOfTheVideoDontReplaceTheOneOfTheUser() {
        SubtitleFonts fonts = fonts(font("Noto Sans", "Fake Noto", 400, 0), font("Test", "Test", 400, 0));
        assertEquals("Fake Noto", select(fonts, "Noto Sans", 400, false));
        assertEquals("Noto Sans Regular", select(fonts, SubtitleFonts.ofOptions("Noto Sans"), 400, false));
        assertEquals("Noto Sans Regular", select(fonts, SubtitleFonts.ofOptions("@noto sans"), 400, false));
        assertTrue(fonts.select(SubtitleFonts.ofOptions("@Noto Sans"), 400, false).isVertical());
        // There is no other font with this name
        assertEquals("Test", select(fonts, SubtitleFonts.ofOptions("Test"), 400, false));
    }

    @Test
    void missingCharactersComeFromOtherFonts() {
        FontBuilder complete = font("Test", "Test Regular", 400, 0).characters(3, 1, FontBuilder.segments('A', 'C', 1 - 'A', 0));
        FontSelection selection = fonts(font("Test", "Test Bold", 700, BOLD), complete).select("Test", 700, false);
        assertEquals("Test Bold", getName(selection.find('A')));
        // Another font of the family comes before all others
        assertEquals("Test Regular", getName(selection.find('B')));
        assertTrue(selection.find('B').fakeBold());
        assertEquals("Noto Sans Regular", getName(selection.find('D')));
        // Control characters and characters that nothing has
        assertSame(selection.getMain(), selection.find('\n'));
        assertSame(selection.getMain(), selection.find(0xE123));
        assertSame(selection.getMain(), selection.find(0x10FFFF));
    }

    @Test
    void theLanguageDecidesAboutChineseCharacters() {
        assertEquals("Noto Sans JP", getFamily(null, '直'));
        assertEquals("Noto Sans JP", getFamily("ja", '直'));
        assertEquals("Noto Sans KR", getFamily("kor", '직'));
        for (String language : List.of("zh-Hant", "zh-TW", "chi_HK")) assertEquals("Noto Sans TC", getFamily(language, '直'));
        assertEquals("Noto Sans SC", getFamily("zh", '直'));
        assertEquals("Noto Sans SC", getFamily("ja", '们'));
        assertEquals("Noto Emoji", getFamily("ja", 0x1F600));
    }

    /**
     * These come before the fonts of the system, so they look the same everywhere.
     */
    @Test
    void manyScriptsHaveTheirOwnBundledFont() {
        Map<Integer, String> scripts = Map.of(0x0639, "Arabic", 0x0540, "Armenian", 0x10E5, "Georgian", 0x10330, "Gothic", 0x05E9, "Hebrew", 0x0C95, "Kannada", 0x0EA5, "Lao", 0x0D2E, "Malayalam", 0x0BA4, "Tamil", 0x0E01, "Thai");
        SubtitleFonts fonts = new SubtitleFonts(() -> {
            throw new AssertionError("The system doesn't matter");
        });
        scripts.forEach((codepoint, script) -> {
            OpenTypeFont font = fonts.select("", 400, false).find(codepoint).font();
            assertEquals("Noto Sans " + script, font.getNames().families().get(0));
            assertNotEquals(0, font.getGlyph(codepoint));
            assertSame(font, BundledFonts.get("noto sans " + script));
        });
    }

    private static String getFamily(String language, int codepoint) {
        SubtitleFonts fonts = new SubtitleFonts(false);
        fonts.setLanguage(language);
        SelectedFont font = fonts.select("", 400, false).find(codepoint);
        assertNotEquals(0, font.font().getGlyph(codepoint));
        return font.font().getNames().families().get(0);
    }

    @Test
    void usesSystemFontsOnlyWhenNecessary(@TempDir Path folder) throws IOException {
        Files.createDirectories(folder.resolve("sub"));
        Files.write(folder.resolve("b.ttf"), font("System", "System", 400, 0).build());
        Files.write(folder.resolve("sub/a.OTF"), font("Liberation Sans", "Liberation Sans", 400, 0).build());
        Files.write(folder.resolve("test.ttf"), font("Test", "Test Bold", 700, BOLD).build());
        Files.writeString(folder.resolve("broken.ttf"), "This is no font");
        Files.writeString(folder.resolve("other.txt"), "Neither is this");
        int[] requests = {0};
        Supplier<SystemFonts> system = () -> {
            requests[0]++;
            return new SystemFonts(List.of(folder, folder.resolve("missing")));
        };
        SubtitleFonts fonts = new SubtitleFonts(system);
        fonts.add(font("Test", "Test Regular", 400, 0).source());
        // A family that comes with the video never gets mixed with the ones of the system
        assertEquals("Test Regular +bold", select(fonts, "Test", 700, false));
        assertEquals("Noto Sans Regular", select(fonts, "Noto Sans", 400, false));
        assertEquals("Noto Sans Regular", select(fonts, SubtitleFonts.ofOptions("Noto Sans"), 400, false));
        // No font can have a character for private use or one that doesn't exist
        for (int codepoint : new int[] {0xE123, 0x10FFFF, 0x85}) assertEquals("Test Regular", getName(fonts.select("Test", 400, false).find(codepoint)));
        assertEquals(0, requests[0]);
        assertEquals("System", select(fonts, "SYSTEM", 400, false));
        // The user means the installed one
        assertEquals("Test Bold", select(fonts, SubtitleFonts.ofOptions("Test"), 700, false));
        assertEquals("Liberation Sans", select(fonts, "Arial", 400, false));
        assertEquals("Noto Sans Regular", select(fonts, "Unknown", 400, false));
        assertEquals("Noto Sans JP Regular", select(fonts, "Noto Sans CJK JP", 400, false));
    }

    @Test
    void looksForEveryNameOnlyOnce(@TempDir Path folder) throws IOException {
        write(folder, "a", font("Last", "Last Regular", 400, 0).characters(3, 1, FontBuilder.segments('A', 'C', 1 - 'A', 0)));
        int[] requests = {0};
        SystemFonts system = new SystemFonts(List.of(folder));
        SubtitleFonts fonts = new SubtitleFonts(() -> {
            requests[0]++;
            return system;
        });
        fonts.add(font("Test", "Test Regular", 400, 0).characters(3, 1, FontBuilder.segments('A', 'A', 1 - 'A', 0)).source());
        FontSelection selection = fonts.select(List.of("Test", "Missing", "Last"), 400, false, null);
        assertEquals("Test Regular", getName(selection.find('A')));
        assertEquals(0, requests[0]);
        assertEquals("Last Regular", getName(selection.find('B')));
        int first = requests[0];
        assertTrue(first > 0);
        assertEquals("Last Regular", getName(selection.find('C')));
        assertEquals(first, requests[0]);
    }

    @Test
    void searchesSystemFontsForCharacters(@TempDir Path folder) throws IOException {
        // Telugu, with and without the bit that promises it. The hidden font has everything, but isn't meant for anybody
        byte[] characters = FontBuilder.segments(0xC01, 0xC03, 1 - 0xC01, 0);
        Files.write(folder.resolve("a.ttf"), font("Wrong", "Wrong", 400, 0).characters(3, 1, characters).build());
        Files.write(folder.resolve("b.ttf"), withRange(font(".Hidden", ".Hidden", 400, 0), 21).characters(3, 1, characters).build());
        Files.write(folder.resolve("c.ttf"), withRange(font("Telugu", "Telugu Black", 900, 0), 21).characters(3, 1, characters).build());
        Files.write(folder.resolve("d.ttf"), withRange(font("Telugu", "Telugu Regular", 400, 0), 21).characters(3, 1, characters).build());
        SystemFonts system = new SystemFonts(List.of(folder));
        SubtitleFonts fonts = new SubtitleFonts(() -> system);
        FontSelection selection = fonts.select("", 400, false);
        assertEquals("Telugu Regular", getName(selection.find(0xC01)));
        assertSame(selection.find(0xC01), selection.find(0xC02));
        assertSame(selection.getMain(), selection.find(0xC04));
    }

    @Test
    void charactersComeFromTheFittingFontOfAFamily(@TempDir Path folder) throws IOException {
        byte[] characters = FontBuilder.segments(0xC01, 0xC02, 1 - 0xC01, 0);
        write(folder, "a", font("Telugu", "Telugu Regular", 400, 0).characters(3, 1, FontBuilder.segments(0xC01, 0xC03, 1 - 0xC01, 0)));
        write(folder, "b", font("Telugu", "Telugu Bold", 700, BOLD).characters(3, 1, characters));
        write(folder, "c", font("Telugu", "Telugu Italic", 400, ITALIC).characters(3, 1, characters));
        SystemFonts system = new SystemFonts(List.of(folder));
        SubtitleFonts fonts = new SubtitleFonts(() -> system);
        SelectedFont bold = fonts.select("", 700, false).find(0xC01);
        assertEquals("Telugu Bold", getName(bold));
        assertFalse(bold.fakeBold());
        assertEquals("Telugu Italic", getName(fonts.select("", 400, true).find(0xC01)));
        // The bold one doesn't have this character
        SelectedFont fake = fonts.select("", 700, false).find(0xC03);
        assertEquals("Telugu Regular", getName(fake));
        assertTrue(fake.fakeBold());
    }

    @Test
    void asksTheBestSystemFontsFirst(@TempDir Path folder) throws IOException {
        // From the worst to the best one. Only the first one of them doesn't tell that it has Telugu characters. It gets found too, but later than all others
        String[] families = {"A", "Unifont", "B", "Noto Sans Telugu", "Tahoma"};
        for (int i = 0; i < families.length; i++) {
            FontBuilder font = font(families[i], families[i], 400, 0);
            write(folder, "" + i, ((i == 0) ? font : withRange(font, 21)).characters(3, 1, FontBuilder.segments(0xC01, 0xC01, 1 - 0xC01, 0)));
            SystemFonts system = new SystemFonts(List.of(folder));
            assertEquals(families[i], getName(new SubtitleFonts(() -> system).select("", 400, false).find(0xC01)));
        }
    }

    @Test
    void findsCharactersThatAreNewerThanTheBitsForThem(@TempDir Path folder) throws IOException {
        write(folder, "a", font("Other", "Other", 400, 0));
        write(folder, "b", font("Javanese", "Javanese", 400, 0).characters(3, 1, FontBuilder.segments(0xA984, 0xA985, 1 - 0xA984, 0)));
        SystemFonts system = new SystemFonts(List.of(folder));
        FontSelection selection = new SubtitleFonts(() -> system).select("", 400, false);
        assertEquals("Javanese", getName(selection.find(0xA984)));
        assertSame(selection.getMain(), selection.find(0xA986));
    }

    @Test
    void knowsOtherFamilyNamesOnlyForSystemFonts(@TempDir Path folder) throws IOException {
        FontBuilder light = font("Test Light", "Test Light", 300, 0).name(3, 1, 0x409, 16, "Test");
        FontBuilder black = font("Test Black", "Test Black", 900, 0).name(3, 1, 0x409, 16, "Test");
        write(folder, "a", light);
        write(folder, "b", black);
        SystemFonts system = new SystemFonts(List.of(folder));
        SubtitleFonts fonts = new SubtitleFonts(() -> system);
        assertEquals("Test Light", select(fonts, "Test", 400, false));
        assertEquals("Test Black", select(fonts, "Test", 900, false));
        assertEquals("Noto Sans Regular", select(fonts(light, black), "Test", 400, false));
    }

    @Test
    void findsFontsInStrangeFolders(@TempDir Path folder) throws IOException {
        write(Files.createDirectories(folder.resolve("sub")), "a", font("Test", "Test", 400, 0));
        try {
            Files.createSymbolicLink(folder.resolve("sub/circle"), folder);
        } catch (IOException | UnsupportedOperationException ex) {
            // Windows only allows that for administrators
        }
        // Somebody who wants to stop the thread must not break the fonts for everybody else
        Thread.currentThread().interrupt();
        List<OpenTypeFont> fonts = new SystemFonts(List.of(folder, folder.resolve("missing"))).getFonts();
        assertTrue(Thread.interrupted());
        assertEquals(1, fonts.size());
    }

    @Test
    void asksEveryBundledFontThatCouldHaveACharacter() {
        List<OpenTypeFont> fonts = Stream.of("Noto Sans JP", "Noto Sans KR", "Noto Sans SC", "Noto Sans TC").map(BundledFonts::get).toList();
        for (int codepoint = 0; codepoint < 0x33000; codepoint++) {
            int character = codepoint;
            if (fonts.stream().anyMatch(font -> font.getGlyph(character) != 0)) assertNotNull(BundledFonts.find(codepoint, null), () -> Integer.toHexString(character));
        }
    }

    private static void write(Path folder, String file, FontBuilder font) throws IOException {
        Files.write(folder.resolve(file + ".ttf"), font.build());
    }

    private static FontBuilder withRange(FontBuilder font, int bit) {
        byte[] os2 = FontBuilder.concat(FontBuilder.shorts(0, 0, 400), new byte[36], FontBuilder.ints(1 << bit), new byte[32]);
        int weight = font.font().getWeight();
        os2[4] = (byte) (weight >> 8);
        os2[5] = (byte) weight;
        return font.table("OS/2", os2);
    }

    @Test
    void knowsTheFoldersOfAllSystems() {
        assertEquals(List.of(Path.of("D:\\Windows", "Fonts"), Path.of("C:\\Users\\a\\Local", "Microsoft", "Windows", "Fonts")), SystemFontFolders.find("Windows 11", "C:\\Users\\a", Map.of("SystemRoot", "D:\\Windows", "LOCALAPPDATA", "C:\\Users\\a\\Local")));
        assertTrue(SystemFontFolders.find("Mac OS X", "/Users/a", Map.of()).containsAll(List.of(Path.of("/System/Library/Fonts"), Path.of("/Library/Fonts"), Path.of("/Users/a/Library/Fonts"))));
        List<Path> linux = SystemFontFolders.find("Linux", "/home/a", Map.of("XDG_DATA_DIRS", "/x/share:/usr/share"));
        assertTrue(linux.containsAll(List.of(Path.of("/x/share/fonts"), Path.of("/usr/share/fonts"), Path.of("/usr/local/share/fonts"), Path.of("/home/a/.fonts"), Path.of("/home/a/.local/share/fonts"))));
        assertEquals(linux.size(), linux.stream().distinct().count());
        // Programs in a Snap can see the normal folder too
        assertTrue(SystemFontFolders.find("Linux", "/home/a", Map.of("XDG_DATA_HOME", "/snap")).containsAll(List.of(Path.of("/snap/fonts"), Path.of("/home/a/.local/share/fonts"))));
    }

}
