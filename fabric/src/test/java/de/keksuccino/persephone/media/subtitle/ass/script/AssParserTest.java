package de.keksuccino.persephone.media.subtitle.ass.script;

import de.keksuccino.persephone.media.subtitle.font.FontSource;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AssParserTest {

    private static final String EVENTS = "[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n";

    private static AssScript parse(String... lines) {
        return AssParser.parse(String.join("\n", lines).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * The only event of a script with these lines.
     */
    private static AssEvent parseEvent(String... lines) {
        AssScript script = parse(lines);
        assertEquals(1, script.getEvents().size());
        return script.getEvents().getVisible(script.getEvents().getNextChange(Long.MIN_VALUE)).get(0);
    }

    private static String getText(AssEvent event) {
        int[] characters = event.getLine().getCharacters();
        return new String(characters, 0, characters.length);
    }

    @Test
    void readsTheHead() {
        AssScript script = parse("\uFEFF[script info]", "; comment", "PlayResX: 1920", "PlayResY:1080", "LayoutResX: 1280", "LayoutResY: 720", "WrapStyle: 2", "ScaledBorderAndShadow: Yes", "Kerning: 1", "YCbCr Matrix: TV.709 ", "Language: deutsch", "playresx: 5", "[Aegisub Project Garbage]", "Video Zoom: 6");
        assertEquals(List.of(1920, 1080, 1280, 720, 2), List.of(script.getWidth(), script.getHeight(), script.getLayoutWidth(), script.getLayoutHeight(), script.getWrapStyle()));
        assertTrue(script.isBorderScaled());
        assertTrue(script.isKerned());
        assertFalse(script.isPlainText());
        assertEquals("de", script.getLanguage());
        assertEquals(ColorMatrix.BT709_LIMITED, script.getColorMatrix());
    }

    @Test
    void completesTheResolution() {
        assertEquals("384x288", getResolution());
        assertEquals("1280x1024", getResolution("PlayResX: 1280"));
        assertEquals("1280x1024", getResolution("PlayResY: 1024"));
        assertEquals("640x480", getResolution("PlayResX: 640"));
        assertEquals("960x720", getResolution("PlayResX: -3", "PlayResY: 720"));
        assertEquals(0, parse("[Script Info]", "LayoutResX: 1280").getLayoutWidth());
    }

    private static String getResolution(String... lines) {
        AssScript script = parse("[Script Info]", String.join("\n", lines));
        return script.getWidth() + "x" + script.getHeight();
    }

    @Test
    void readsStyles() {
        AssScript script = parse("[V4+ Styles]", "Style: *Sign,My Font, 48.5,&H80112233,255,&hFF&,-1,-1,0,1,0,50,200,-3,12.5,3,4,-1,7,10,20,30,128", "Format: Alignment, Unknown, Name, Fontsize", "Style: 5,x,Short,20", "Style: 0,x");
        assertSame(AssStyle.DEFAULT, script.getStyles().get(0));
        // Negative widths don't exist, and all fields have the order of the specification without a format line
        assertEquals(new AssStyle("Sign", "My Font", 48.5, 0x80112233, 255, 255, -1, 700, false, true, false, 0.5, 2.0, 0.0, 12.5, 3, 4.0, 0.0, 7, 10, 20, 30, 128), script.getStyles().get(1));
        assertEquals(new AssStyle("Short", "Arial", 20.0, 0, 0, 0, 0, 400, false, false, false, 1.0, 1.0, 0.0, 0.0, 0, 0.0, 0.0, 5, 0, 0, 0, 0), script.getStyles().get(2));
        // A script with its own fields can only be made for renderers that scale borders
        assertTrue(script.isBorderScaled());
        assertEquals("Default", script.getStyles().get(3).name());
    }

    @Test
    void readsStylesOfTheOldFormat() {
        AssScript script = parse("[Script Info]", "ScriptType: v4.00", "[V4 Styles]", "Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, TertiaryColour, BackColour, Bold, Italic, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, AlphaLevel, Encoding", "Style: Old,Arial,20,16777215,65535,1,2,0,0,1,1,1,6,1,2,3,64,0", "Style: Quirk,Arial,20,0,0,0,0,0,0,1,1,1,8,1,2,3,0,0", "[Events]", "Format: Marked, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text", "Dialogue: Marked=0,0:00:01.00,0:00:02.00,Old,,0000,0000,0012,,Text");
        AssStyle style = script.getStyles().get(1);
        assertEquals(List.of(0x40FFFFFF, 0x4000FFFF, 0x40000002, 0x80000002, 8), List.of(style.primaryColor(), style.secondaryColor(), style.borderColor(), style.shadowColor(), style.alignment()));
        assertEquals(3, script.getStyles().get(2).alignment());
        assertFalse(script.isBorderScaled());
        AssEvent event = script.getEvents().getVisible(1000L).get(0);
        assertSame(style, event.getStyle());
        assertEquals(12, event.getMarginVertical());
        assertEquals(0, event.getLayer());
    }

    @Test
    void readsEvents() {
        AssEvent event = parseEvent("[V4+ Styles]", "Style: Sign,Arial,20", EVENTS + "Dialogue: 3, 0:01:02.50 ,0:01:04.0,Sign,Actor,5,-6,7,Scroll up;200;100;30, a, b,c \t\r");
        assertEquals(List.of(62500L, 1500L), List.of(event.getStart(), event.getDuration()));
        assertEquals(List.of(3, 5, -6, 7), List.of(event.getLayer(), event.getMarginLeft(), event.getMarginRight(), event.getMarginVertical()));
        assertEquals("Sign", event.getStyle().name());
        assertEquals(new AssEffect(AssEffect.Type.SCROLL_UP, 30, 100, 200), event.getEffect());
        // Spaces in front of the text belong to it, the ones behind it don't
        assertEquals(" a, b,c", getText(event));
        assertSame(event.getLine(), event.getLine());
    }

    @Test
    void readsEventsWithOtherFields() {
        // Any order, without a section for styles, and the text can have any number of commas
        AssEvent event = parseEvent("[Events]", "Format: End, Actor, Start, Text, Layer", "Dialogue: 0:00:02.00,Somebody,0:00:01.00,a,5");
        assertEquals(List.of(1000L, 1000L, 0), List.of(event.getStart(), event.getDuration(), event.getLayer()));
        assertEquals("a,5", getText(event));
        assertSame(AssStyle.DEFAULT, event.getStyle());
        assertEquals("x", getText(parseEvent("[Events]", "Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,x")));
        assertEquals("x", getText(parseEvent("[Events]", "Format: Start, End, Text", "Dialogue: 0:00:01.00,0:00:02.00,x", "Format: Start, Text", "Dialogue: 0:00:01.00,y", "Format: Start, End", "Dialogue: 0:00:01.00,0:00:02.00")));
    }

    @Test
    void skipsBrokenEvents() {
        AssScript script = parse(EVENTS, "Comment: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,x", "Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0", "Dialogue:", "Dialogue: 0,0:00:02.00,0:00:01.00,Default,,0,0,0,,x", "Dialogue: 0,0:00:01,0:00:00.00,Default,,0,0,0,,x", "dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,x");
        assertEquals(0, script.getEvents().size());
        assertEquals(Long.MAX_VALUE, script.getEvents().getNextChange(0L));
    }

    @Test
    void readsTimes() {
        assertEquals(3723450L, parseTime("1:02:03.45"));
        // The last number always counts hundredths
        assertEquals(1050L, parseTime("0:00:01.5"));
        assertEquals(6000L, parseTime("0:00:01.500"));
        assertEquals(2100L, parseTime(" 0: 00:+2.10x"));
        assertEquals(-1000L, parseTime("0:00:-1.00"));
        assertEquals(0L, parseTime("0:00:01:00"));
        assertEquals(0L, parseTime("0:00:01"));
    }

    private static long parseTime(String text) {
        byte[] data = text.getBytes(StandardCharsets.US_ASCII);
        return EventFormat.parseTime(data, 0, data.length);
    }

    @Test
    void findsStylesOfEvents() {
        String styles = "[V4+ Styles]\nStyle: Sign,A,20\nStyle: Sign,B,20\nStyle: Default,C,20\n";
        assertEquals("B", getFont(styles, "*Sign"));
        assertEquals("C", getFont(styles, "DEFAULT"));
        assertEquals("C", getFont(styles, "sign"));
        assertEquals("C", getFont(styles, ""));
        AssScript changed = parse("[V4+ Styles]", "Style: Sign,A,20", "[Events]", "Dialogue: 0,0:00:01.00,0:00:02.00,Sign,,0,0,0,,x", "[V4+ Styles]", "Style: Sign,B,20", "[Events]", "Dialogue: 0,0:00:01.00,0:00:02.00,Sign,,0,0,0,,y");
        assertEquals(List.of("A", "B"), changed.getEvents().getVisible(1000L).stream().map(event -> event.getStyle().fontName()).toList());
        // Styles only count for what comes after them
        assertSame(AssStyle.DEFAULT, parseEvent(EVENTS + "Dialogue: 0,0:00:01.00,0:00:02.00,Sign,,0,0,0,,x", styles).getStyle());
    }

    private static String getFont(String styles, String name) {
        return parseEvent(styles + EVENTS + "Dialogue: 0,0:00:01.00,0:00:02.00," + name + ",,0,0,0,,x").getStyle().fontName();
    }

    @Test
    void knowsWhichScriptsHaveScaledBorders() {
        String head = "[Script Info]\n; Script generated by FFmpeg/Lavc58.1\nScriptType: v4.00+\nPlayResX: 384\nPlayResY: 288\n[V4+ Styles]\nStyle: Default,Arial,16\n";
        String format = "[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text\n";
        assertTrue(parse(head + format).isBorderScaled());
        // Somebody edited these after the conversion, or tells it
        assertFalse(parse(head + "Style: Sign,Arial,16\n" + format).isBorderScaled());
        assertFalse(parse("[Script Info]\nWrapStyle: 1\n" + head + format).isBorderScaled());
        assertFalse(parse("[Script Info]\nScaledBorderAndShadow: no\n" + head + format).isBorderScaled());
    }

    @Test
    void acceptsAllLineBreaks() {
        String script = "[Events]\nDialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,x\n\nDialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,y";
        for (String lineBreak : new String[] {"\n", "\r\n", "\r"}) assertEquals(2, parse(script.replace("\n", lineBreak)).getEvents().size());
    }

    @Test
    void readsEffects() {
        assertEquals(new AssEffect(AssEffect.Type.BANNER_TO_LEFT, 20, 0, 0), parseEffect("Banner;20"));
        assertEquals(new AssEffect(AssEffect.Type.BANNER_TO_RIGHT, 0, 0, 0), parseEffect("Banner;x;1;50"));
        assertEquals(new AssEffect(AssEffect.Type.SCROLL_DOWN, 5, 0, 100), parseEffect("Scroll down;0;100;5;10"));
        assertNull(parseEffect("Scroll up;1;2"));
        assertNull(parseEffect("banner;20"));
        assertNull(parseEffect("Karaoke"));
    }

    private static AssEffect parseEffect(String text) {
        byte[] data = text.getBytes(StandardCharsets.US_ASCII);
        return AssEffect.parse(data, 0, data.length);
    }

    @Test
    void decodesFonts() throws IOException {
        byte[] data = new byte[302];
        for (int i = 0; i < data.length; i++) data[i] = (byte) (i * 91);
        // The third font is damaged, and the unknown section must not become a part of the second one
        AssScript script = parse("[Fonts]", "fontname: one_0.ttf", encode(data, 300), "fontname: two.otf", encode(data, 302), "[Graphics]", "filename: x.png", "ABCD", "[Fonts]", "fontname: three.ttf", "ABCDE", "[Events]", "Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,x");
        List<FontSource> fonts = script.getFonts();
        assertEquals(List.of("one_0.ttf", "two.otf", "three.ttf"), fonts.stream().map(FontSource::getName).toList());
        assertArrayEquals(Arrays.copyOf(data, 300), fonts.get(0).read(0L, 300));
        assertArrayEquals(data, fonts.get(1).read(0L, 302));
        assertEquals(302L, fonts.get(1).getSize());
        assertEquals(0L, fonts.get(2).getSize());
        assertEquals(1, script.getEvents().size());
    }

    private static String encode(byte[] data, int size) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < size; i += 3) {
            int bits = ((data[i] & 0xFF) << 16) | ((((i + 1) < size) ? (data[i + 1] & 0xFF) : 0) << 8) | (((i + 2) < size) ? (data[i + 2] & 0xFF) : 0);
            for (int j = 0; j < Math.min(4, size - i + 1); j++) text.append((char) (((bits >> (18 - (j * 6))) & 63) + 33));
            if ((text.length() % 81) == 80) text.append('\n');
        }
        return text.toString();
    }

    @Test
    void readsPackets() {
        AssScript script = AssParser.parseHeader("[V4+ Styles]\nStyle: Sign,Arial,20\n".getBytes(StandardCharsets.UTF_8));
        addPacket(script, "2,1,Sign,,0,0,9,,later {\\b1}event\0rest", 500L, 2000L);
        addPacket(script, "1,1,Default,,0,0,0,,first event", 1000L, 1000L);
        // The same again, broken, and without any fields
        addPacket(script, "2,1,Sign,,0,0,9,,later {\\b1}event", 500L, 2000L);
        addPacket(script, "3,1,Sign", 500L, 2000L);
        addPacket(script, "", 500L, 2000L);
        assertEquals(2, script.getEvents().size());
        List<AssEvent> events = script.getEvents().getVisible(1500L);
        assertEquals(List.of("first event", "later event"), events.stream().map(AssParserTest::getText).toList());
        assertEquals(List.of(500L, 2000L), List.of(events.get(1).getStart(), events.get(1).getDuration()));
        assertEquals("Sign", events.get(1).getStyle().name());
        assertEquals(9, events.get(1).getMarginVertical());
    }

    private static void addPacket(AssScript script, String text, long time, long duration) {
        byte[] data = ("ab" + text + "c").getBytes(StandardCharsets.UTF_8);
        script.addPacket(data, 2, data.length - 3, time, duration);
    }

    @Test
    void endsPacketsWithoutDurationAtTheNextOne() {
        AssScript script = AssParser.parseHeader(new byte[0]);
        addPacket(script, "0,0,Default,,0,0,0,,a", 1000L, 0L);
        AssEvents events = script.getEvents();
        AssEvent open = events.getVisible(5000L).get(0);
        addPacket(script, "2,0,Default,,0,0,0,,c", 4000L, 1000L);
        assertEquals(4000L, events.getNextChange(2000L));
        // After a seek, something can get added between them
        addPacket(script, "1,0,Default,,0,0,0,,b", 3000L, 0L);
        assertEquals(3000L, events.getNextChange(2000L));
        assertEquals(2000L, events.getVisible(2000L).get(0).getDuration());
        assertEquals("b", getText(events.getVisible(3500L).get(0)));
        assertEquals(4000L, events.getNextChange(3500L));
        assertTrue(open.getDuration() > 1_000_000L);
    }

}
