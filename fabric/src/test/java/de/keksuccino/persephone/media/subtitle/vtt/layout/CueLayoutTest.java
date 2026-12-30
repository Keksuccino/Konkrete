package de.keksuccino.persephone.media.subtitle.vtt.layout;

import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import de.keksuccino.persephone.media.subtitle.vtt.css.NormalStyle;
import de.keksuccino.persephone.media.subtitle.vtt.css.StyleResolver;
import de.keksuccino.persephone.media.subtitle.vtt.css.StyleSheet;
import de.keksuccino.persephone.media.subtitle.vtt.css.Viewport;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttCue;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttFile;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * All sizes are for "Noto Sans" with 36 pixels: 38 pixels above the baseline, 11 below it.
 */
class CueLayoutTest {

    private static final Viewport VIEWPORT = new Viewport(1000.0, 720.0);
    private static final int LINE = 49;
    private static CueLayout layout;

    @BeforeAll
    static void loadFonts() {
        layout = new CueLayout(new SubtitleFonts(false));
    }

    private static CueBox layout(String css, String settings, String text) {
        VttCue cue = VttFile.parse(("WEBVTT\n\n00:00.000 --> 00:01.000 " + settings + "\n" + text).getBytes(StandardCharsets.UTF_8), null).getActive(0L).get(0);
        StyleResolver styles = new StyleResolver(new StyleSheet(List.of(css)), VIEWPORT, NormalStyle.ofBrowser(VIEWPORT));
        return layout.layout(cue, styles.resolve(cue, null, 0L), VIEWPORT).getBox();
    }

    /**
     * The areas behind the complete text of every line.
     */
    private static List<ElementBox> getLines(CueBox box) {
        return box.getElementBoxes().stream().filter(area -> area.element().getParent() == null).toList();
    }

    private static double getWidth(CueBox box, int line) {
        ElementBox area = getLines(box).get(line);
        return area.right() - area.left();
    }

    private static double getWidth(String text) {
        return getWidth(layout("", "", text), 0);
    }

    @ParameterizedTest
    @CsvSource({"'', 0, 1000", "size:40%, 300, 400", "position:10% size:50%, 0, 200", "position:20% align:left, 200, 800", "position:80%#line-right size:30%, 500, 300", "position:50%#line-left size:10%, 500, 100", "align:right size:25%, 750, 250", "align:start, 500, 500", "align:end, 0, 500"})
    void cuesHaveTheRightPlaceAndWidth(String settings, int left, int width) {
        VttCue cue = VttFile.parse(("WEBVTT\n\n00:00.000 --> 00:01.000 " + settings.replace('#', ',') + "\nx").getBytes(StandardCharsets.UTF_8), null).getActive(0L).get(0);
        PlacedCue placed = layout.layout(cue, new StyleResolver(new StyleSheet(List.of()), VIEWPORT, NormalStyle.ofBrowser(VIEWPORT)).resolve(cue, null, 0L), VIEWPORT);
        assertEquals(left, placed.getX());
        assertEquals(width, placed.getBox().getWidth());
        assertEquals(LINE, placed.getBox().getHeight());
    }

    @Test
    void alignsEveryLine() {
        double width = getWidth("xx");
        for (String align : new String[] {"left", "center", "right", "start", "end"}) {
            ElementBox line = getLines(layout("", "position:50%,center align:" + align, "xx\nxxxx")).get(0);
            double expected = switch (align) {
                case "left", "start" -> 0.0;
                case "center" -> (1000.0 - width) / 2.0;
                default -> 1000.0 - width;
            };
            assertEquals(expected, line.left(), 0.01, align);
        }
        // Every line has the direction of its first letter
        List<ElementBox> lines = getLines(layout("", "position:50%,center align:start", "xx\n\u05D0\u05D0"));
        assertEquals(0.0, lines.get(0).left(), 0.01);
        assertEquals(1000.0, lines.get(1).right(), 0.01);
    }

    @Test
    void wrapsLongLinesWithTheSameLength() {
        CueBox box = layout("", "size:50%", "xxxx xxxx xxxx xxxx xxxx xxxx xxxx xxxx");
        // Seven words fit into 500 pixels, so filling the first line would leave a single one for the second one
        assertEquals(2, box.getLines().size());
        assertEquals(getWidth(box, 0), getWidth(box, 1), 0.01);
        assertEquals(getWidth("xxxx xxxx xxxx xxxx"), getWidth(box, 0), 0.01);
        // Fixed line breaks stay
        assertEquals(3, layout("", "size:50%", "x\nxxxx xxxx xxxx xxxx xxxx xxxx xxxx xxxx").getLines().size());
    }

    @Test
    void linesEndWhereTheLanguageAllowsIt() {
        // Both lines would have the same length if the time could get split
        CueBox time = layout("", "size:16%", "xx 12:30 xx");
        assertEquals(2, time.getLines().size());
        assertEquals(getWidth("xx 12:30"), getWidth(time, 0), 0.01);
        // The last character of a ruby decides, so the point can't get away from it
        CueBox ruby = layout("", "size:13%", "\u6F22<ruby>\u6771\u4EAC<rt>x</rt></ruby>\u3002");
        assertEquals(2, ruby.getLines().size());
        assertEquals(getWidth("\u6F22"), getWidth(ruby, 0), 0.01);
    }

    @Test
    void splitsWordsThatAreTooLong() {
        CueBox box = layout("", "size:10%", "x".repeat(30));
        assertTrue(box.getLines().size() > 4);
        for (int i = 0; i < box.getLines().size(); i++) assertTrue(getWidth(box, i) <= 100.01);
        assertEquals(1, layout("::cue { white-space: nowrap }", "size:10%", "x x x x x x x x x x x x").getLines().size());
    }

    @Test
    void removesSpacesThatDontCount() {
        assertEquals(getWidth("x y"), getWidth(" x \t  y  "), 0.01);
        assertEquals(getWidth("x y"), getWidth("<b> </b>x <i> </i>y"), 0.01);
        assertEquals(getWidth("x"), getWidth(layout("", "", "x  \n  y"), 0), 0.01);
        double space = getWidth("x y") - getWidth("x") - getWidth("y");
        assertEquals(getWidth("x y") + (3.0 * space), getWidth(layout("::cue { white-space: pre }", "", "x    y"), 0), 0.01);
        assertEquals(1, layout("::cue { white-space: normal }", "", "x\ny").getLines().size());
        assertTrue(layout("", "", " ").isEmpty());
        assertTrue(layout("", "", "").isEmpty());
        // A break at the end adds nothing
        assertEquals(1, layout("", "", "x\n ").getLines().size());
    }

    @Test
    void lineHeights() {
        assertEquals(new LineBox(0, 0, LINE, 38), layout("", "", "x").getLines().get(0));
        // The area behind the text keeps its height
        CueBox box = layout("::cue { line-height: 2 }", "", "x\ny");
        assertEquals(new LineBox(1, 72, 72, 49), box.getLines().get(1));
        assertEquals(11, getLines(box).get(0).top());
        assertEquals(60, getLines(box).get(0).bottom());
        assertEquals(20, layout("::cue { line-height: 20px }", "", "x").getHeight());
        // A larger part makes the whole line larger, and all of them stand on the same baseline
        CueBox mixed = layout("::cue(b) { font-size: 2em }", "", "x<b>y</b>");
        assertEquals(98, mixed.getHeight());
        assertEquals(77 - 38, getLines(mixed).get(0).top());
        assertEquals(0, mixed.getElementBoxes().get(1).top());
    }

    @Test
    void sidewaysTextHasTheSameSizes() {
        for (String direction : new String[] {"rl", "lr"}) {
            CueBox box = layout("", "vertical:" + direction, "xx\nyyy");
            assertEquals(2 * LINE, box.getWidth());
            assertEquals(720, box.getHeight());
            assertEquals(getWidth("xx"), getWidth(box, 0), 0.01);
            assertEquals(direction.equals("rl") ? LINE : 0, box.getLineOffset(box.getLines().get(0)));
        }
    }

    @Test
    void chineseTextStandsUpright() {
        CueBox box = layout("", "vertical:rl", "x\u6F22\u5B57x");
        List<TextFragment> fragments = box.getFragments();
        assertEquals(List.of(false, true, false), fragments.stream().map(TextFragment::upright).toList());
        // Every character needs a square
        assertEquals(72.0, fragments.get(1).right() - fragments.get(1).left(), 0.2);
        // Several digits can share one
        CueBox combined = layout("::cue(b) { text-combine-upright: all }", "vertical:rl", "\u6F22<b>2024</b>\u5B57");
        assertEquals(108.0, getWidth(combined, 0), 0.2);
        assertTrue(combined.getFragments().get(1).scaleX() < 0.6);
    }

    @Test
    void textOfBothDirectionsIsInTheRightOrder() {
        CueBox box = layout("", "", "<b>a</b> <i>\u05D0</i> <u>\u05D1</u> <c>b</c>");
        List<Double> lefts = List.of("b", "u", "i", "c").stream().map(tag -> box.getElementBoxes().stream().filter(area -> tag.equals(area.element().getType().getTag())).findFirst().orElseThrow().left()).toList();
        assertEquals(lefts.stream().sorted().toList(), lefts);
    }

    @Test
    void rubiesAreAboveTheirText() {
        CueBox box = layout("", "", "x<ruby>\u6F22<rt>\u304B\u304B\u304B\u304B</rt></ruby>x");
        ElementBox small = box.getElementBoxes().stream().filter(area -> "rt".equals(area.element().getType().getTag())).findFirst().orElseThrow();
        ElementBox large = box.getElementBoxes().stream().filter(area -> "ruby".equals(area.element().getType().getTag())).findFirst().orElseThrow();
        assertEquals(large.top(), small.bottom());
        assertEquals(0, small.top());
        // The small text is twice as wide as the character, so that one gets more space
        assertEquals(72.0, large.right() - large.left(), 0.2);
        assertEquals(large.left(), small.left(), 0.01);
        ElementBox below = layout("::cue { ruby-position: under }", "", "<ruby>\u6F22<rt>\u304B</rt></ruby>").getElementBoxes().stream().filter(area -> "rt".equals(area.element().getType().getTag())).findFirst().orElseThrow();
        assertTrue(below.top() > 40);
    }

    @Test
    void neverSplitsCharactersThatBelongTogether() {
        // Letters with marks, and an emoji that consists of several ones
        CueBox box = layout("", "size:1%", "e\u0301".repeat(3) + "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67");
        assertEquals(4, box.getLines().size());
    }

}
