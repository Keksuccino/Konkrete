package de.keksuccino.persephone.text;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TextLinesTest {

    @Test
    void splitsAtAllKindsOfLineBreaks() {
        assertEquals(List.of("a", "b", "c", "", "d", ""), TextLines.splitLines("a\nb\r\nc\r\rd\n"));
        assertEquals(List.of(""), TextLines.splitLines(""));
        assertEquals(List.of("a"), TextLines.splitLines("a"));
        for (String text : List.of("", "a", "\n", "a\n\nb", "\r\n\r", "\n\r\n")) {
            assertEquals(TextLines.splitLines(text).size(), TextLines.countLines(text));
            assertEquals(TextLines.normalizeLineBreaks(text), String.join("\n", TextLines.splitLines(text)));
        }
        assertEquals(List.of("a", "b", "c", "d", "e", "f"), TextLines.splitLines("a\u000Bb\fc\u0085d\u2028e\u2029f"));
        assertEquals("a\nb", TextLines.normalizeLineBreaks("a\u2028b"));
        assertTrue(TextLines.containsLineBreak("a\r"));
        assertFalse(TextLines.containsLineBreak("a b"));
    }

    @Test
    void splitsComponents() {
        Component text = Component.literal("a§lb\r\nc").withStyle(ChatFormatting.RED).append(Component.literal("d\n\ne").withStyle(ChatFormatting.BLUE)).append("f");
        List<Component> lines = TextLines.splitLines(text);
        assertEquals(List.of("§ca§c§lb", "§c§lc§9d", "", "§9e§cf"), lines.stream().map(ComponentConverter::toLegacyText).toList());
        assertEquals(List.of(Component.empty()), TextLines.splitLines(Component.empty()));
        assertEquals(List.of(Component.literal("a"), Component.empty()), TextLines.splitLines(Component.literal("a\n")));
    }

    @Test
    void replacesLineBreaks() {
        assertEquals("a|b|c|", TextLines.replaceLineBreaks("a\r\nb\rc\n", "|"));
        assertEquals("a\nb\n\nc", TextLines.normalizeLineBreaks("a\r\nb\r\rc"));
        assertEquals("a b c", TextLines.toSingleLine("  a \n\n\t b\r\nc\n"));
        assertEquals("a  b", TextLines.toSingleLine(" a  b "));
        assertEquals("", TextLines.toSingleLine("\n \n"));
    }

    @Test
    void indentsLines() {
        assertEquals("> a\r\n\n  \n>  b\n", TextLines.indent("a\r\n\n  \n b\n", "> "));
        assertEquals("", TextLines.indent("", "> "));
        assertEquals("  a", TextLines.indent("a", "  "));
    }

}
