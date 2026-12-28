package de.keksuccino.persephone.text;

import net.minecraft.ChatFormatting;
import net.minecraft.client.StringSplitter;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.ToFloatFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

import static org.junit.jupiter.api.Assertions.*;

class LineWrapperTest {

    /** Every character has a width of 1. */
    private final StringSplitter splitter = new StringSplitter((character, style) -> 1.0F);
    private final ToFloatFunction<FormattedText> measurer = this.splitter::stringWidth;

    @Test
    void wrapsAndKeepsStyles() {
        Component text = Component.literal("one ").append(Component.literal("two three").withStyle(ChatFormatting.RED));
        List<Component> lines = LineWrapper.wrap(List.of(text), 8, this.splitter);
        assertEquals(List.of("one two", "three"), lines.stream().map(Component::getString).toList());
        assertEquals(Component.literal("three").withStyle(ChatFormatting.RED), lines.get(1));
    }

    @Test
    void formattingCodesKeepTheirMeaning() {
        List<Component> lines = LineWrapper.wrap(List.of(Component.literal("§lone§r two §ared").withStyle(ChatFormatting.BLUE)), 4, this.splitter);
        assertEquals(List.of("§9§lone", "§9two", "§ared"), lines.stream().map(ComponentConverter::toLegacyText).toList());
    }

    @Test
    void keepsBlankLines() {
        List<Component> lines = LineWrapper.wrap(List.of(Component.literal("a\n\nb\n"), Component.empty(), Component.literal("c")), 8, this.splitter);
        assertEquals(List.of("a", "", "b", "", "", "c"), lines.stream().map(Component::getString).toList());
        assertEquals(List.of(), LineWrapper.wrap(List.of(), 8, this.splitter));
    }

    // ---------------------------------------- Other Fonts ----------------------------------------

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "one two three | 8 | one two/three",
            "one two three | 7 | one two/three",
            "one two three | 6.9 | one/two/three",
            "\"one  \t two   \" | 3 | one/two",
            "abcdefgh ij | 3 | abc/def/gh/ij",
            "ab cdefgh | 4 | ab/cdef/gh",
            // Never adds blank lines because of spaces at the start
            "\"  abcdef\" | 4 | \"  ab/cdef\"",
            "\"  ab cd\" | 5 | \"  ab/cd\"",
            "a\u00A0b c | 3 | a\u00A0b/c",
            "abc | 0 | a/b/c",
            "aa👨‍👩‍👧bb | 3 | aa/👨‍👩‍👧/bb",
            "\"\" | 3 | \"\""
    })
    void wrapsWithEveryMeasurer(String text, float maxWidth, String expected) {
        assertEquals(expected, String.join("/", getTexts(LineWrapper.wrap(Component.literal(text), maxWidth, this.measurer))));
    }

    @Test
    void otherFontsKeepStylesAndBlankLines() {
        Component text = Component.literal("§lone§r two §ared\n\nx\n").withStyle(ChatFormatting.BLUE).append(Component.literal("y z").withStyle(ChatFormatting.RED));
        assertEquals(List.of("§9§lone", "§9two", "§ared", "", "§ax", "§cy z", ""), LineWrapper.wrap(List.of(text, Component.empty()), 4.0F, this.measurer).stream().map(ComponentConverter::toLegacyText).toList());
    }

    /** Compares with a simple implementation that measures after every character, with characters of different widths. */
    @Test
    void findsTheBestLineBreaks() {
        StringSplitter wideSplitter = new StringSplitter((character, style) -> 1.0F + (character % 5));
        SplittableRandom random = new SplittableRandom(4L);
        for (int i = 0; i < 3_000; i++) {
            String text = TextGenerator.randomText(random, random.nextInt(200), "abcdefghij     ").strip().replaceAll(" +", " ");
            int maxWidth = 5 + random.nextInt(random.nextBoolean() ? 30 : 400);
            assertEquals(wrapSlowly(text, maxWidth, wideSplitter), getTexts(LineWrapper.wrap(Component.literal(text), (float)maxWidth, wideSplitter::stringWidth)), text);
        }
    }

    private static List<String> wrapSlowly(String text, int maxWidth, StringSplitter splitter) {
        List<String> lines = new ArrayList<>();
        String rest = text;
        while (splitter.stringWidth(rest) > maxWidth) {
            int end = 1;
            while (splitter.stringWidth(rest.substring(0, end + 1)) <= maxWidth) end++;
            int space = rest.lastIndexOf(' ', end);
            lines.add(rest.substring(0, (space > 0) ? space : end));
            rest = rest.substring((space > 0) ? (space + 1) : end);
        }
        lines.add(rest);
        return lines;
    }

    @Test
    void doesNotMeasureLongTextAgainForEveryLine() {
        long[] measuredCharacters = new long[1];
        String text = "some words ".repeat(2_000);
        LineWrapper.wrap(Component.literal(text), 60.0F, part -> {
            float width = this.splitter.stringWidth(part);
            measuredCharacters[0] += (long)width;
            return width;
        });
        assertTrue(measuredCharacters[0] < (text.length() * 10L), () -> "Measured characters: " + measuredCharacters[0]);
    }

    @Test
    void findsTheWidestLine() {
        assertEquals(3.0F, LineWrapper.getMaxWidth(List.of(Component.literal("ab"), Component.literal("§labc"), Component.empty()), this.measurer));
        assertEquals(0.0F, LineWrapper.getMaxWidth(List.of(), this.measurer));
    }

    private static List<String> getTexts(List<Component> lines) {
        return lines.stream().map(Component::getString).toList();
    }

}
