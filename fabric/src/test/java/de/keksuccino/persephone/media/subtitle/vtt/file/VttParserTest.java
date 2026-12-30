package de.keksuccino.persephone.media.subtitle.vtt.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VttParserTest {

    private static final String TIMES = "00:01.000 --> 00:02.000";

    private static VttFile parse(String text) {
        return VttFile.parse(text.getBytes(StandardCharsets.UTF_8), null);
    }

    /**
     * All cues that are visible at 1.5 seconds, as "ID=text".
     */
    private static List<String> getCues(String text) {
        return parse(text).getActive(1500L).stream().map(cue -> cue.getId() + "=" + cue.getRoot().getChildren().stream().map(CueNode::getValue).collect(Collectors.joining("|"))).toList();
    }

    private static boolean isWebVtt(String text) {
        return VttFile.isWebVtt(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void theFirstWordDecidesAboutTheFormat() {
        for (String text : new String[] {"WEBVTT", "\uFEFFWEBVTT\n", "WEBVTT x", "WEBVTT\tx", "WEBVTT\r\n"}) assertTrue(isWebVtt(text), text);
        for (String text : new String[] {"", "WEBVT", "webvtt", " WEBVTT", "WEBVTTx", "\n\nWEBVTT", "WEBVTT-x"}) assertFalse(isWebVtt(text), text);
    }

    @Test
    void readsCues() {
        String text = "WEBVTT\n\nfirst\n" + TIMES + "\nHello\nWorld\n\n\n" + TIMES + "\nx\n\nempty\n" + TIMES;
        assertEquals(List.of("first=Hello\nWorld", "=x", "empty="), getCues(text));
        assertEquals(getCues(text), getCues(text.replace("\n", "\r\n")));
        assertEquals(getCues(text), getCues(text.replace("\n", "\r")));
        assertEquals(getCues(text), getCues("\uFEFF" + text));
    }

    @Test
    void theHeaderEndsAtTheFirstCue() {
        assertEquals(List.of("=x"), getCues("WEBVTT\n" + TIMES + "\nx"));
        // The line before the times still belongs to the header
        assertEquals(List.of("=x"), getCues("WEBVTT title\nX-TIMESTAMP-MAP=LOCAL:00:00:00.000,MPEGTS:900000\n" + TIMES + "\nx"));
        assertEquals(List.of(), getCues("WEBVTT\nfoo: bar\n\nfoo"));
    }

    @Test
    void timesInsideOfACueStartANewOne() {
        assertEquals(List.of("a=x\ny", "=z"), getCues("WEBVTT\n\na\n" + TIMES + "\nx\ny\n" + TIMES + "\nz"));
        // Two lines without times are no ID anymore
        assertEquals(List.of("=x"), getCues("WEBVTT\n\na\nb\n" + TIMES + "\nx"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"00:01.000->00:02.000", "0:01.000 --> 00:02.000", "00:01.00 --> 00:02.000", "00:01,000 --> 00:02,000", "00:60.000 --> 02:00.000", "00:01 --> 00:02", "-00:01.000 --> 00:02.000", "00:02.000 --> 00:01.000", "00:01.000 --> 00:01.000", "00:01.000 -->", "NOTE x"})
    void leavesOutWrongTimes(String times) {
        assertEquals(List.of("=x"), getCues("WEBVTT\n\n" + times + "\ny\n\n" + TIMES + "\nx"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"00:01.000 --> 00:02.000", "00:01.000-->00:02.000", " \t00:01.000\t-->\t00:02.000", "00:00:01.000 --> 000:00:02.000", "00:01.000 --> 00:02.000foo", "00:01.000 --> 100:00:02.000"})
    void acceptsAllValidTimes(String times) {
        VttFile file = parse("WEBVTT\n\n" + times + "\nx");
        assertEquals(1, file.size());
        assertEquals(1000L, file.getNextChange(0L));
        assertEquals(1, file.getActive(1999L).size());
    }

    @Test
    void leavesOutComments() {
        assertEquals(List.of("=x"), getCues("WEBVTT\n\nNOTE hello\n\nNOTE\nseveral\nlines\n\n" + TIMES + "\nx\n\nNOTE the end"));
    }

    @Test
    void readsStyleSheets() {
        String text = "WEBVTT\n\nSTYLE\n::cue {\n  color: red\n}\n\nSTYLE \t\n::cue(b) {}\n\nSTYLEx\n::cue(i) {}\n\n" + TIMES + "\nx\n\nSTYLE\n::cue(u) {}";
        // Nothing after the first cue counts
        assertEquals(List.of("::cue {\n  color: red\n}", "::cue(b) {}"), parse(text).getStyleSheets().stream().map(String::trim).toList());
        assertEquals(List.of("=x"), getCues(text));
    }

    @Test
    void readsRegions() {
        String start = "WEBVTT\n\nREGION\nid:one\nwidth:40.5% lines:5\nregionanchor:0%,100%\nviewportanchor:10%,90%\nscroll:up\n\nREGION\nid:two\nwidth:101%\nlines:-1\nregionanchor:5%\nscroll:down\n\n";
        List<VttCue> cues = parse(start + TIMES + " region:one\nx\n\n" + TIMES + " region:two\nx\n\n" + TIMES + " region:three\nx\n\n" + TIMES + " region:one size:50%\nx").getActive(1500L);
        assertEquals(new VttRegion("one", 40.5, 5, 0.0, 100.0, 10.0, 90.0, true), cues.get(0).getSettings().region());
        assertEquals(new VttRegion("two", 100.0, 3, 0.0, 100.0, 0.0, 100.0, false), cues.get(1).getSettings().region());
        assertEquals(CueSettings.DEFAULT, cues.get(2).getSettings());
        // A size doesn't fit to a region
        assertEquals(50.0, cues.get(3).getSettings().size());
        assertNull(cues.get(3).getSettings().region());
    }

}
