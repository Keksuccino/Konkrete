package de.keksuccino.persephone.media.subtitle.vtt.file;

import de.keksuccino.persephone.media.subtitle.vtt.file.CueNode.Type;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CueTextParserTest {

    /**
     * Writes a tree as text, with the tags in round brackets.
     */
    private static String print(CueNode node) {
        StringBuilder text = new StringBuilder();
        for (CueNode child : node.getChildren()) {
            if (child.getType() == Type.TEXT) {
                text.append(child.getValue());
            } else if (child.getType() == Type.TIMESTAMP) {
                text.append('@');
            } else {
                text.append('(').append(child.getType().getTag());
                child.getClasses().forEach(name -> text.append('.').append(name));
                if (!child.getValue().isEmpty()) text.append('=').append(child.getValue());
                if (child.getType() == Type.LANGUAGE) text.append('=').append(child.getLanguage());
                text.append(' ').append(print(child)).append(')');
            }
        }
        return text.toString();
    }

    private static String parse(String text) {
        return print(CueTextParser.parse(text, "en"));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '#', ignoreLeadingAndTrailingWhitespace = false, value = {
            "a <b>b<i>c</i></b><u>d</u>#a (b b(i c))(u d)",
            "<c.red.big>x</c><c>y</c>#(c.red.big x)(c y)",
            "<v.loud Bob  Smith >hi</v>#(v.loud=Bob Smith hi)",
            "<lang en-GB>x</lang><lang>y</lang>#(lang=en-GB x)(lang= y)",
            "<ruby>a<rt>b</rt>c</ruby>d#(ruby a(rt b)c)d",
            "<ruby>a<rt>b</ruby>c#(ruby a(rt b))c",
            "<rt>x</rt>#x",
            "<b>never closed#(b never closed)",
            "a</b>b</i><i>c</b>d</i>#ab(i cd)",
            "<x>a</x><B>b</B><1>c#abc",
            "a < b#a ",
            "<b.>x</b>#(b x)",
            "x<b foo bar>y</b>#x(b y)",
            "<00:01.000>a<00:00:02.000>b<00:01>c#@a@bc",
    })
    void buildsTheTree(String text, String expected) {
        assertEquals(expected, parse(text));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '#', ignoreLeadingAndTrailingWhitespace = false, value = {
            "&amp;&lt;&gt;#&<>",
            "a&nbsp;b#a\u00A0b",
            "&lrm;&rlm;x#\u200E\u200Fx",
            "&copy;&copy x#\u00A9\u00A9 x",
            "&foo; & &; x&#&foo; & &; x&",
            "<v A&amp;B>x</v>#(v=A&B x)",
    })
    void replacesReferences(String text, String expected) {
        assertEquals(expected, parse(text));
    }

    @Test
    void replacesNumericReferences() {
        assertEquals("AA\uD83D\uDE00", parse("&#65;&#x41;&#x1F600;"));
        assertEquals("\uFFFD\uFFFD\uFFFD\u20AC", parse("&#0;&#xD800;&#x110000;&#128;"));
    }

    @Test
    void limitsTheSizeOfTheTree() {
        CueNode node = CueTextParser.parse("<b>".repeat(100_000) + "x", "");
        int depth = 0;
        while (!node.getChildren().isEmpty()) {
            node = node.getChildren().get(0);
            depth++;
        }
        assertTrue(depth < 100);
        assertEquals("x", node.getValue());
        assertTrue(CueTextParser.parse("<b></b>".repeat(100_000), "").getChildren().size() < 10_000);
    }

    @Test
    void knowsWhatIsInThePast() {
        CueNode root = CueTextParser.parse("<b>a</b><00:02.000><i>b</i><00:04.000><u>c</u>", "");
        CueNode first = root.getChildren().get(0);
        CueNode second = root.getChildren().get(2);
        CueNode third = root.getChildren().get(4);
        assertFalse(first.isPast(1000L));
        assertTrue(second.isFuture(1999L));
        assertFalse(second.isFuture(2000L));
        assertTrue(first.isPast(2001L));
        assertFalse(second.isPast(3000L));
        assertTrue(second.isPast(4001L));
        assertTrue(third.isFuture(3999L));
        assertFalse(third.isPast(100_000L));
        assertEquals(2000L, root.getNextChange(0L));
        assertEquals(4000L, root.getNextChange(3000L));
        assertEquals(Long.MAX_VALUE, root.getNextChange(5000L));
    }

}
