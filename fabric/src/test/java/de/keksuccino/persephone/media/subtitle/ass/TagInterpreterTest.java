package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.script.AssEvent;
import de.keksuccino.persephone.media.subtitle.ass.script.AssParser;
import de.keksuccino.persephone.media.subtitle.ass.script.AssScript;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TagInterpreterTest {

    /**
     * The state of an event that is visible from second 10 to 20.
     *
     * @param time In milliseconds since the start of the event.
     */
    private static EventState evaluate(String text, long time) {
        String file = "[Script Info]\nPlayResX: 640\nPlayResY: 360\n[V4+ Styles]\nFormat: Name, Fontname, Fontsize, PrimaryColour, OutlineColour, Outline, Shadow, Alignment, ScaleX, ScaleY\nStyle: Default,Noto Sans,40,&H40FFFFFF,&H00102030,2,3,2,100,100\nStyle: Other,Noto Sans,20,&H000000FF,&H00000000,1,0,7,50,100\n[Events]\nFormat: Start, End, Style, Text\nDialogue: 0:00:10.00,0:00:20.00,Default," + text + "\n";
        AssScript script = AssParser.parse(file.getBytes(StandardCharsets.UTF_8));
        AssEvent event = script.getEvents().getVisible(10000).get(0);
        EventState state = new EventState();
        new TagInterpreter().evaluate(event, 10000 + time, new ScreenGeometry(AssScene.SCREEN, script, false), state);
        return state;
    }

    private static TextStyle getStyle(String text, long time) {
        return evaluate(text, time).runs[0].style;
    }

    @Test
    void tagsOnlyCountForTheTextBehindThem() {
        EventState state = evaluate("a{\\fs50\\bord5}b{\\fs\\bord}c{\\rOther}d{\\r}e", 0);
        assertEquals(5, state.runCount);
        double[] sizes = {40, 50, 40, 20, 40};
        double[] borders = {2, 5, 2, 1, 2};
        for (int i = 0; i < sizes.length; i++) {
            assertEquals(sizes[i], state.runs[i].style.fontSize);
            assertEquals(borders[i], state.runs[i].style.borderX);
        }
    }

    @ParameterizedTest
    @CsvSource({"0, 40", "999, 40", "1000, 40", "2000, 60", "3000, 80", "9999, 80"})
    void animationsChangeValuesStepByStep(long time, double size) {
        assertEquals(size, getStyle("{\\t(1000,3000,\\fs80)}a", time).fontSize);
    }

    @Test
    void accelerationBendsAnimations() {
        assertEquals(2.0 + (8.0 * 0.25), getStyle("{\\t(0,1000,2,\\bord10)}a", 500).borderX, 1.0e-9);
        // Without times, animations last as long as the event
        assertEquals(6.0, getStyle("{\\t(\\bord10)}a", 5000).borderX, 1.0e-9);
        assertEquals(2.0 + (8.0 * Math.sqrt(0.5)), getStyle("{\\t(0.5,\\bord10)}a", 5000).borderX, 1.0e-9);
    }

    @Test
    void colorsAndAlphasAreIndependent() {
        assertEquals(0x400000FF, getStyle("{\\c&H0000FF&}a", 0).primaryColor);
        assertEquals(0x80FFFFFF, getStyle("{\\1a&H80&}a", 0).primaryColor);
        // Half of the way from white to black, with the fractions cut off
        assertEquals(0x407F7F7F, getStyle("{\\t(0,1000,\\c&H000000&)}a", 500).primaryColor);
        assertEquals(0x9FFFFFFF, getStyle("{\\t(0,1000,\\1a&HFF&)}a", 500).primaryColor);
        assertEquals(0x40FFFFFF, getStyle("{\\c&H0000FF&\\alpha&HFF&\\c\\alpha}a", 0).primaryColor);
    }

    @ParameterizedTest
    @CsvSource({"0, 255", "250, 127", "500, 0", "8999, 0", "9500, 127"})
    void fadesAddAlpha(long time, int alpha) {
        assertEquals(alpha, evaluate("{\\fad(500,1000)}a", time).runs[0].fade);
    }

    @Test
    void complexFadesHaveThreeAlphas() {
        String text = "{\\fade(200,20,100,1000,2000,3000,4000)}a";
        long[] times = {0, 1000, 1500, 2500, 3500, 5000};
        int[] alphas = {200, 200, 110, 20, 60, 100};
        for (int i = 0; i < times.length; i++) assertEquals(alphas[i], evaluate(text, times[i]).runs[0].fade);
    }

    @ParameterizedTest
    @CsvSource({"0, 100, 50", "1000, 100, 50", "2000, 200, 100", "3000, 300, 150", "5000, 300, 150"})
    void movementsHaveAStartAndAnEnd(long time, double x, double y) {
        EventState state = evaluate("{\\move(100,50,300,150,1000,3000)}a", time);
        assertEquals(x, state.positionX);
        assertEquals(y, state.positionY);
        assertFalse(state.avoidsCollisions);
    }

    @Test
    void statesTellHowLongTheyAreValid() {
        EventState still = evaluate("{\\pos(1,2)}a", 0);
        assertTrue(still.isValidAt(Long.MIN_VALUE) && still.isValidAt(Long.MAX_VALUE - 1));

        String text = "{\\fad(1000,2000)\\t(3000,4000,\\fs80)}a";
        assertFalse(evaluate(text, 500).isValidAt(10500));
        EventState before = evaluate(text, 1500);
        assertEquals(11000, before.validFrom);
        assertEquals(13000, before.validUntil);
        assertFalse(evaluate(text, 3500).isValidAt(13500));
        EventState after = evaluate(text, 5000);
        assertEquals(14000, after.validFrom);
        assertEquals(18000, after.validUntil);
    }

    /**
     * What a state says about its range has to be true for every time in it.
     */
    @ParameterizedTest
    @ValueSource(strings = {"{\\fade(255,0,255,200,700,3000,3500)\\move(0,0,100,100,500,1500)\\t(2000,2500,\\frz90)\\t(4000,3000,\\bord9)}a", "{\\move(0,0,100,100,500,500)}a"})
    void validStatesReallyStayTheSame(String text) {
        for (long time = 0; time < 10000; time += 77) {
            EventState state = evaluate(text, time);
            for (long other = 0; other < 10000; other += 50) {
                if (!state.isValidAt(10000 + other)) continue;
                EventState same = evaluate(text, other);
                assertEquals(state.runs[0].fade, same.runs[0].fade);
                assertEquals(state.positionX, same.positionX);
                assertTrue(state.runs[0].style.looksLike(same.runs[0].style));
            }
        }
    }

    @Test
    void brokenNumbersDoNotCauseBrokenValues() {
        TextStyle style = getStyle("{\\bord-5\\blur1000\\be1000\\fscx-10\\t(0,1000,-3,\\fs1e300\\c&H123456&)\\fsp1e308}a", 1);
        assertEquals(0.0, style.borderX);
        assertEquals(100.0, style.blur);
        assertEquals(127, style.edgeBlur);
        assertEquals(0.0, style.scaleX);
    }

}
