package de.keksuccino.persephone.text;

import de.keksuccino.persephone.rendering.font.SmoothFont;
import de.keksuccino.persephone.rendering.font.SmoothTextRenderer;
import de.keksuccino.persephone.rendering.font.TestFonts;
import de.keksuccino.persephone.text.TextShortener.Position;
import net.minecraft.client.gui.Font;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.text.BreakIterator;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TextShortenerTest {

    private static final String FAMILY = "👨‍👩‍👧";

    @Test
    void shortensAtAllPositions() {
        assertEquals("abcd…", TextShortener.shorten("abcdefgh", 5));
        assertEquals("…efgh", TextShortener.shorten("abcdefgh", 5, Position.START));
        assertEquals("ab…gh", TextShortener.shorten("abcdefgh", 5, Position.MIDDLE));
        assertEquals("abc…gh", TextShortener.shorten("abcdefgh", 6, Position.MIDDLE));
        assertEquals("abc", TextShortener.shorten("abc", 3));
        assertEquals("…", TextShortener.shorten("abc", 1, Position.MIDDLE));
        assertEquals("", TextShortener.shorten("abc", 0));
        assertEquals("", TextShortener.shorten("abc", -1));
    }

    @Test
    void leavesNoSpaceNextToTheEllipsis() {
        assertEquals("Hello…", TextShortener.shorten("Hello World", 7));
        assertEquals("…World", TextShortener.shorten("Hello World", 7, Position.START));
        // The accent belongs to the space, so it has to go too
        assertEquals("…xy", TextShortener.shorten("abcd \u0301xy", 5, Position.START));
    }

    @Test
    void neverCutsThroughFormattingCodes() {
        assertEquals("ab…", TextShortener.shorten("ab§cdef", 4));
        assertEquals("ab§c…", TextShortener.shorten("ab§cdef", 5));
        assertEquals("…def", TextShortener.shorten("ab§cdef", 5, Position.START));
        assertEquals("ab", TextShortener.truncate("ab§cdef", 3));
        assertEquals("ab…", TextShortener.shorten("ab§ cdef", 5));
        assertEquals("a", TextShortener.truncate("a§§§b", 4));
    }

    @Test
    void truncatesWithoutAnEllipsis() {
        assertEquals("Hello ", TextShortener.truncate("Hello World", 6));
        assertEquals("a", TextShortener.truncate("a😀", 2));
        assertEquals("a😀", TextShortener.truncate("a😀", 3));
        assertEquals("", TextShortener.truncate("abc", 0));
        assertEquals("", TextShortener.truncate("abc", -1));
    }

    @ParameterizedTest
    @ValueSource(strings = {"a" + FAMILY + "b" + FAMILY, "🇩🇪🇫🇷🇪🇸", "e\u0301a\u0301\u0302x", "👍🏽!👍🏽", "a\r\nb\r\nc", "한국어 텍스트", "क्षि क्षि", "中文😀中文"})
    void onlyCutsBetweenVisibleCharacters(String text) {
        Set<Integer> boundaries = new HashSet<>();
        BreakIterator iterator = BreakIterator.getCharacterInstance(Locale.ROOT);
        iterator.setText(text);
        for (int i = iterator.first(); i != BreakIterator.DONE; i = iterator.next()) boundaries.add(i);
        for (int index = 0; index <= text.length(); index++) {
            int floor = index;
            int ceil = index;
            while (!boundaries.contains(floor)) floor--;
            while (!boundaries.contains(ceil)) ceil++;
            assertEquals(floor, Graphemes.floor(text, index), "floor " + index);
            assertEquals(ceil, Graphemes.ceil(text, index), "ceil " + index);
        }
    }

    @ParameterizedTest
    @EnumSource
    void usesTheAvailableWidth(Position position) {
        // Every m is as wide as three other characters
        String text = "mamb" + FAMILY + "mcmmdem";
        for (int maxWidth = 0; maxWidth <= measure(text); maxWidth++) {
            String shortened = TextShortener.shortenToWidth(text, maxWidth, TextShortenerTest::measure, position);
            assertTrue(measure(shortened) <= maxWidth, shortened);
            assertEquals(maxWidth == 0, shortened.isEmpty());
            // The biggest thing that could still have fit is the emoji
            if (maxWidth < measure(text)) assertTrue(maxWidth - measure(shortened) < FAMILY.length(), shortened + " " + maxWidth);
        }
        assertEquals("abc…", TextShortener.shortenToWidth("abcde", 4, TextShortenerTest::measure));
        assertSame(text, TextShortener.shortenToWidth(text, measure(text), TextShortenerTest::measure, position));
        assertEquals("", TextShortener.shortenToWidth("", 0, TextShortenerTest::measure, position));
    }

    @Test
    void fitsIntoTheFontOfMinecraft() {
        Font font = TestFonts.minecraftFont(1.5F);
        assertEquals("abc…", TextShortener.shortenToWidth("abcdef", 6, font));
        assertEquals("…def", TextShortener.shortenToWidth("abcdef", 6, font, Position.START));
        // Bold characters are wider
        assertEquals("§lab…", TextShortener.shortenToWidth("§labcdef", 7.5, font));
        // Font.width would return 5 here
        assertEquals("abc", TextShortener.shortenToWidth("abc", 4.5, font));
    }

    @Test
    void fitsIntoSmoothFonts() {
        SmoothFont font = TestFonts.font(TestFonts.BASE);
        for (float size : new float[]{8.0F, 20.0F}) {
            assertEquals("Hello…", TextShortener.shortenToWidth("Hello World", SmoothTextRenderer.getWidth(font, "Hello…", size), font, size));
            assertEquals("…World", TextShortener.shortenToWidth("Hello World", SmoothTextRenderer.getWidth(font, "…World", size), font, size, Position.START));
            assertEquals("Hello World", TextShortener.shortenToWidth("Hello World", SmoothTextRenderer.getWidth(font, "Hello World", size), font, size));
        }
    }

    private static int measure(String text) {
        return text.length() + (2 * StringUtils.countMatches(text, "m"));
    }

}
