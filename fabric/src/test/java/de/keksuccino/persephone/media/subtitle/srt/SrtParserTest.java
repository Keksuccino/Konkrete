package de.keksuccino.persephone.media.subtitle.srt;

import de.keksuccino.persephone.media.subtitle.ass.script.AssEvent;
import de.keksuccino.persephone.media.subtitle.ass.script.AssEvents;
import de.keksuccino.persephone.media.subtitle.ass.script.AssItem;
import de.keksuccino.persephone.media.subtitle.ass.script.AssScript;
import de.keksuccino.persephone.media.subtitle.ass.script.AssStyle;
import de.keksuccino.persephone.media.subtitle.ass.script.AssTag;
import de.keksuccino.persephone.media.subtitle.ass.script.AssText;
import de.keksuccino.persephone.media.subtitle.ass.script.ColorMatrix;
import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SrtParserTest {

    private static final SrtParser PARSER = new SrtParser(SubtitleStyle.DEFAULT);

    /**
     * All subtitles with their times and texts. Line breaks are slashes.
     */
    private static List<String> parse(String text) {
        AssEvents events = PARSER.parse(text.getBytes(StandardCharsets.UTF_8)).getEvents();
        Set<AssEvent> found = new LinkedHashSet<>();
        for (long time = events.getNextChange(Long.MIN_VALUE); time != Long.MAX_VALUE; time = events.getNextChange(time)) found.addAll(events.getVisible(time));
        List<String> result = new ArrayList<>();
        for (AssEvent event : found) result.add(event.getStart() + "-" + (event.getStart() + event.getDuration()) + " " + getText(event));
        return result;
    }

    private static String getText(AssEvent event) {
        int[] characters = event.getLine().getCharacters();
        return new String(characters, 0, characters.length).replace('\n', '/');
    }

    private static String convert(String text) {
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        return new String(MarkupConverter.convert(data, 0, data.length, "", 20.0), StandardCharsets.UTF_8);
    }

    @Test
    void readsFiles() {
        String file = "1\n00:00:01,000 --> 00:00:02,500\nOne\nline\n\n2\n01:00:03,040 --> 01:00:04,000\nTwo\n";
        List<String> expected = List.of("1000-2500 One/line", "3603040-3604000 Two");
        for (String lineBreak : new String[] {"\n", "\r\n", "\r"}) assertEquals(expected, parse(file.replace("\n", lineBreak)));
        assertEquals(expected, parse("\uFEFF" + file));
        assertEquals(expected, parse("\uFEFF" + file.substring(2)));
        assertEquals(List.of(), parse(""));
        assertEquals(List.of(), parse("no subtitles\nat all"));
    }

    @Test
    void readsBrokenFiles() {
        // A number without anything else, a line that looks a bit like times, and the same text again
        assertEquals(List.of("1000-2000 12", "3000-4000 01:30 -> 02:30", "5000-6000 12"), parse("00:00:01,000 --> 00:00:02,000\n12\n\n00:00:03,000 --> 00:00:04,000\n01:30 -> 02:30\n\n00:00:05,000 --> 00:00:06,000\n12\n\n"));
        // Missing numbers and empty lines, empty lines in texts, numbers in texts, and an empty subtitle
        assertEquals(List.of("1000-2000 a/b", "3000-4000 12/c", "5000-6000 7"), parse("00:00:01,000 --> 00:00:02,000\na\n\n \nb\n2\n00:00:03,000 --> 00:00:04,000\n12\nc\n\n3\n00:00:04,000 --> 00:00:05,000\n\n00:00:05,000 --> 00:00:06,000\n7\n\n9\n00:00:06,000 --> 00:00:07,000\n"));
    }

    @Test
    void findsNumbersWithEmptyLinesAroundThem() {
        // Two carriage returns in every line break look like an empty line after every line
        String file = "1\n00:00:01,000 --> 00:00:02,000\na\nb\n\n2\n00:00:03,000 --> 00:00:04,000\n1984\n\n3\n00:00:05,000 --> 00:00:06,000\nc\n";
        assertEquals(List.of("1000-2000 a/b", "3000-4000 1984", "5000-6000 c"), parse(file.replace("\n", "\r\r\n")));
        assertEquals(List.of("1000-2000 a/b", "3000-4000 1984", "5000-6000 c"), parse(file.replace("\n", "\n\n")));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            00:00:01.000 --> 00:00:02.000                  | 1000-2000
            0:0:1,5-->0:0:2,50                             | 1005-2050
            00:01,000 --> 00:02,000                        | 1000-2000
            00:00:01 -> 00:00:02                           | 1000-2000
            00: 00: 01, 000 --> 00: 00: 02, 000            | 1000-2000
            00:00:01:000 --> 00:00:02:000                  | 1000-2000
            00:00:01,0001 --> 00:00:02,0009 align:start    | 1000-2000
            -00:00:01,500 --> 00:00:02,000                 | -1500-2000
            00:00:-1,-500 --> 00:00:02,000                 | -1500-2000
            -00:00:03,000 --> -00:00:02,000                | -3000--2000
            """)
    void readsTimes(String line, String expected) {
        assertEquals(List.of(expected + " x"), parse(line + "\nx"));
    }

    @Test
    void continuesUntilTheNextOneWithWrongTimes() {
        assertEquals(List.of("5000-9000 a", "9000-10000 b"), parse("1\n00:00:05,000 --> x\na\n\n2\n00:00:09,000 --> 00:00:10,000\nb\n"));
        assertEquals(List.of("5000-9000 a", "9000-10000 b"), parse("1\n00:00:05,000 --> 00:00:04,000\na\n\n2\n00:00:09,000 --> 00:00:10,000\nb\n"));
    }

    @Test
    void readsCoordinates() {
        AssEvents events = PARSER.parse("00:00:01,000 --> 00:00:02,000  X1:100 X2:200 Y1:050 Y2:080\nx".getBytes(StandardCharsets.UTF_8)).getEvents();
        AssItem[] items = events.getVisible(1000L).get(0).getLine().getItems();
        assertEquals(List.of(5.0, 80.0, 39.0), List.of(((AssTag) items[0]).getValue(), ((AssTag) items[1]).getValue(0), ((AssTag) items[1]).getValue(1)));
        assertTrue(items[2] instanceof AssText);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            <b>a</b> <I>b</I> <u >c</ u> <s>d</s>             | {\\b1}a{\\b} {\\i1}b{\\i} {\\u1}c{\\u} {\\s1}d{\\s}
            <b><i>a</b>b</i>c                                 | {\\b1}{\\i1}a{\\b}b{\\i}c
            <i>a<i>b</i>c</i>d</i>                            | {\\i1}a{\\i1}bc{\\i}d
            <strong>a</strong><em>b</em>                      | {\\b1}a{\\b}{\\i1}b{\\i}
            <font color="#FF8000">a</font>b                   | {\\c&H0080FF&}a{\\c}b
            <font color=red>a<font color='Blue'>b</font>c</font>   | {\\c&H0000FF&}a{\\c&HFF0000&}b{\\c&H0000FF&}c{\\c}
            <font face="My Font" size=30>a</font>             | {\\fs30}{\\fnMy Font}a{\\fs}{\\fn}
            <font size="+2">a</font><font size="1">b</font>   | {\\fs30.0}a{\\fs}{\\fs12.5}b{\\fs}
            <font color="nothing">a</font>                    | a
            <font color=#f80>a</font>                         | {\\c&H0088FF&}a{\\c}
            <font color="0xFF8000">a</font>                   | {\\c&H0080FF&}a{\\c}
            <font color="#ff800080">a</font>                  | {\\c&H0080FF&}a{\\c}
            a<br>b<br/>c                                      | a\\Nb\\Nc
            <x>a</x><v Bob>b<p>                               | ab
            I <3 you, 1 < 2 > 0, a@<b@c.d>, a < b and c > d   | I <3 you, 1 < 2 > 0, a@<b@c.d>, a < b and c > d
            <i                                                | <i
            {\\an8}a{\\i1}b                                   | {\\an8}a{\\i1}b
            {y:i}a{c:$0000FF}b{}                              | ab
            {laughs} {                                        | \\{laughs} \\{
            {<i>a                                             | \\{{\\i1}a
            &lt;i&gt; &amp;amp; &#39;&#x41;&unknown; &        | <i> &amp; 'A&unknown; &
            it&#146;s &#x80;5                                 | it\u2019s \u20AC5
            a\\Nb\\hc                                         | a\\Nb\\hc
            """)
    void convertsMarkup(String text, String expected) {
        assertEquals(expected.replace("\\\\", "\\"), convert(text.replace("\\\\", "\\")));
    }

    @Test
    void keepsBackslashesAwayFromTags() {
        // Without something between them, the brace would be a part of the text
        AssScript script = PARSER.createScript();
        byte[] text = "a\\<i>b</i>".getBytes(StandardCharsets.UTF_8);
        PARSER.addPacket(script, text, 0, text.length, 0L, 1000L);
        AssEvent event = script.getEvents().getVisible(0L).get(0);
        assertEquals(4, event.getLine().getItems().length);
        assertEquals("a\\\u2060b", getText(event));
    }

    @Test
    void readsPackets() {
        AssScript script = PARSER.createScript();
        byte[] first = "xx<i>first</i>\r\nline\r\n".getBytes(StandardCharsets.UTF_8);
        byte[] second = "second".getBytes(StandardCharsets.UTF_8);
        PARSER.addPacket(script, second, 0, second.length, 3000L, 0L);
        PARSER.addPacket(script, first, 2, first.length - 2, 1000L, 5000L);
        PARSER.addPacket(script, second, 0, second.length, 3000L, 0L);
        PARSER.addPacket(script, new byte[0], 0, 0, 3000L, 1000L);
        assertEquals(2, script.getEvents().size());
        assertEquals(List.of("first/line", "second"), script.getEvents().getVisible(4000L).stream().map(SrtParserTest::getText).toList());
    }

    @Test
    void usesTheStyle() {
        AssScript script = new SrtParser(new SubtitleStyle("Font", 50.0F, 0x80FF8000, 0xFF000001, 5.0F, 0x00000000, 2.5F, 25, true)).createScript();
        assertTrue(script.isPlainText());
        assertTrue(script.isBorderScaled());
        // The colors must never get the correction for old scripts
        assertEquals(ColorMatrix.NONE, script.getColorMatrix());
        byte[] text = "x".getBytes(StandardCharsets.UTF_8);
        PARSER.addPacket(script, text, 0, 1, 0L, 1L);
        AssStyle style = script.getEvents().getVisible(0L).get(0).getStyle();
        assertEquals(new AssStyle("Default", SubtitleFonts.ofOptions("Font"), 20.0, 0x7F0080FF, 0x7F0080FF, 0x00010000, 0xFF000000, 700, false, false, false, 1.0, 1.0, 0.0, 0.0, 1, 2.0, 1.0, 2, 10, 10, 10, -1), style);
    }

}
