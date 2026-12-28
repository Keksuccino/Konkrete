package de.keksuccino.persephone.markdown;

import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownDocumentTest {

    private static Style styleOf(Component component, String text) {
        Optional<Style> style = component.visit((partStyle, part) -> part.contains(text) ? Optional.of(partStyle) : Optional.empty(), Style.EMPTY, Style.EMPTY);
        return style.orElseThrow(() -> new AssertionError("Missing: " + text));
    }

    @Test
    void plainTextShowsTheStructure() {
        MarkdownDocument document = MarkdownParser.parse("# Head\n- a\n  - b\n3. c\n\n> **quote**\n\n| x | y |\n|---|---|\n| 1 | 2 |\n![cat](c.png)\n```\ncode\n```", MarkdownExtensions.ALL);
        assertEquals("Head\n• a\n  • b\n3. c\n\n▎ quote\n\nx | y\n1 | 2\ncat\ncode", document.toPlainText());
    }

    @Test
    void componentsKeepFormatsAndOnlySafeLinks() {
        Component component = MarkdownParser.parse("# Head\n**bold** *italic* %#123456%color%#% [safe](https://example.com) [unsafe](file:///etc/hosts) [event](click:id)").toComponent();
        assertTrue(styleOf(component, "Head").isBold());
        assertTrue(styleOf(component, "bold").isBold());
        assertFalse(styleOf(component, "italic").isBold());
        assertTrue(styleOf(component, "italic").isItalic());
        assertEquals(0x123456, styleOf(component, "color").getColor().getValue() & 0xFFFFFF);
        assertEquals("https://example.com", ((ClickEvent.OpenUrl) styleOf(component, "safe").getClickEvent()).uri().toString());
        assertTrue(styleOf(component, "safe").isUnderlined());
        assertNull(styleOf(component, "unsafe").getClickEvent());
        assertNull(styleOf(component, "event").getClickEvent());
    }

    @Test
    void linesKnowTheirQuoteAndWhereTheyAre() {
        List<MarkdownDocument.Line> lines = MarkdownParser.parse("> a\n> b\n\n> a\n```\ncode\n```\n\nlast").lines();
        assertSame(lines.get(0).quote(), lines.get(1).quote());
        assertNotEquals(lines.get(0).quote(), lines.get(3).quote());
        assertEquals(List.of(0, 1, 2, 3, 5, 7, 8), new ArrayList<>(lines.stream().map(MarkdownDocument.Line::sourceLine).toList()));
    }

    @Test
    void lineAlignmentsFollowTheirMarkers() {
        MarkdownAlignment left = MarkdownAlignment.LEFT;
        MarkdownAlignment centered = MarkdownAlignment.CENTERED;
        assertArrayEquals(new MarkdownAlignment[] {left, null, centered, centered, null, left, null, MarkdownAlignment.RIGHT, null, left}, MarkdownParser.getLineAlignments("a\n^^^\nb\r\n\n^^^\nc\n|||\nd\n|||\n"));
        assertArrayEquals(new MarkdownAlignment[] {left, left}, MarkdownParser.getLineAlignments("^^^\nnever closed"));
    }

    @Test
    void builderCreatesWhatTheParserReads() {
        String text = new MarkdownTextBuilder().addHeadline(2, "Head").addEmptyLine().addLine("text").addTable(List.of(List.of("a", "b", "c"), List.of("1")), List.of(MarkdownAlignment.RIGHT, MarkdownAlignment.CENTERED)).build();
        assertEquals("h2 Head\ntext\ntable / >a =b <c / >1 = <", MarkdownNotation.of(MarkdownParser.parse(text)));
    }

}
