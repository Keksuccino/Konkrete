package de.keksuccino.persephone.markdown;

import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MarkdownDocumentTest {

    /** The codecs of components need the registries. */
    @BeforeAll
    static void prepareRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** Fails if a real client would lose its connection because of the component. */
    private static Component sendToClient(Component component) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        ClientboundSystemChatPacket.STREAM_CODEC.encode(buffer, new ClientboundSystemChatPacket(component, false));
        return ClientboundSystemChatPacket.STREAM_CODEC.decode(buffer).content();
    }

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
    void clientsCanReadComponentsWithLinks() {
        Component component = MarkdownParser.parse("[http](http://example.com) [https](https://example.com/ä?b=c) [mail](mailto:a@example.com)").toComponent();
        assertEquals(component, sendToClient(component));
        for (String link : List.of("http", "https")) assertInstanceOf(ClickEvent.OpenUrl.class, styleOf(component, link).getClickEvent());
        assertEquals(Style.EMPTY, styleOf(component, "mail"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "[*write* me](mailto:a@example.com?subject=Hi) or not | write me (a@example.com) or not",
            "[++write++ ~~me~~](mailto:a@example.com) [++and++ ~~me~~](mailto:b@example.com) | write me (a@example.com) and me (b@example.com)",
            "[A@example.com](mailto:a@example.com) | A@example.com",
            "[aa@example.com](mailto:a@example.com) | aa@example.com (a@example.com)",
            "![image](a.png) | image",
            "[![image](a.png)](mailto:a@example.com) | image (a@example.com)",
            "[write me](mailto:?subject=Hi&To=a%40example.com) | write me (a@example.com)",
            "[write me](mailto:?subject=a%26to=b@example.com&to=a@example.com) | write me (a@example.com)",
            "[write me](mailto:?subject=Hi) | write me",
            "[a@example.com](mailto:%20a@example.com) | a@example.com",
            "[.](mailto:a%0A%C2%A7cb@example.com) | . (acb@example.com)"
    })
    void mailLinksShowTheirAddressOnce(String markdown, String expected) {
        assertEquals(expected, MarkdownParser.parse(markdown).toComponent().getString());
    }

    /** One text in a packet can't have more than 65535 bytes. */
    @ParameterizedTest
    @ValueSource(strings = {"%s", "![%s](a.png)", "[%s](https://example.com)", "[a](mailto:%s@example.com)", "%s. a", "%%!!%s%%a%%!!%%"})
    void clientsCanReadVeryLongTexts(String markdown) {
        Component component = MarkdownParser.parse(markdown.formatted("1".repeat(70_000))).toComponent();
        assertEquals(component, sendToClient(component));
    }

    /** Escaping makes such links up to 9 times longer. */
    @Test
    void clientsCanReadVeryLongLinks() {
        for (int length : new int[]{2_000, 8_000}) {
            Component component = MarkdownParser.parse("[a](https://example.com/" + "界".repeat(length) + ")").toComponent();
            assertEquals(component, sendToClient(component));
            assertEquals("a", component.getString());
            assertEquals(length == 2_000, styleOf(component, "a").getClickEvent() != null);
        }
    }

    /** The letter moves the emojis by one character, so a cut at a fixed length would be in the middle of one of them in one of the texts. */
    @ParameterizedTest
    @ValueSource(strings = {"", "a"})
    void longTextsKeepTheirEmojis(String start) {
        String text = start + "🙂".repeat(35_000);
        Component component = sendToClient(MarkdownParser.parse(text).toComponent());
        assertEquals(text, component.getString());
        assertEquals(Optional.empty(), component.visit((style, part) -> Character.isLowSurrogate(part.charAt(0)) ? Optional.of(part) : Optional.empty(), Style.EMPTY, Style.EMPTY));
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
