package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.AssScene.Box;
import de.keksuccino.persephone.media.subtitle.ass.AssScene.Frame;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static de.keksuccino.persephone.media.subtitle.ass.AssScene.BOX;
import static de.keksuccino.persephone.media.subtitle.ass.AssScene.WHITE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Sung parts are white, all others are red. The syllables are boxes with a width of 100 next to each other.
 */
class KaraokeTimerTest {

    private static final int RED = 0xFF0000FF;

    private static AssScene createScene(String first, String second, String third) {
        return new AssScene().event("{" + first + "}" + BOX + "{" + second + "}" + BOX + "{" + third + "}" + BOX);
    }

    @ParameterizedTest
    @CsvSource({"0, 100", "999, 100", "1000, 200", "2499, 200", "2500, 300", "9000, 300"})
    void syllablesSwitchWhenTheirTimeComes(long time, int sung) {
        Frame frame = createScene("\\k100", "\\k150", "\\k50").render(time);
        assertEquals(new Box(0, 0, sung, 50), frame.getBox(WHITE));
        assertEquals((sung == 300) ? Box.EMPTY : new Box(sung, 0, 300, 50), frame.getBox(RED));
    }

    @ParameterizedTest
    @CsvSource({"250, 25", "1000, 100", "1500, 150", "3000, 250", "4000, 300"})
    void syllablesGetFilledFromTheLeft(long time, int sung) {
        Frame frame = createScene("\\kf100", "\\K100", "\\kf200").render(time);
        assertEquals(new Box(0, 0, sung, 50), frame.getBox(WHITE));
        assertEquals((sung == 300) ? Box.EMPTY : new Box(sung, 0, 300, 50), frame.getBox(RED));
    }

    @Test
    void syllablesContinueInTheNextLine() {
        AssScene scene = new AssScene().event("{\\kf100}HHH\\NHHH");
        Frame half = scene.render(500);
        // The first line uses the whole time, and the second one follows at its end
        assertTrue((half.getBox(WHITE).width() > 0) && (half.getBox(RED).width() > 0));
        assertTrue(half.getBox(WHITE).bottom() <= 40);
        assertEquals(half.getBoxBetween(40, 80).width(), half.getBox(RED).width(), 1.0);
        assertEquals(Box.EMPTY, scene.render(1000).getBox(RED));
    }

    @Test
    void timesCanStartAgain() {
        AssScene scene = createScene("\\k100", "\\kt300\\k100", "\\k100");
        assertEquals(new Box(0, 0, 100, 50), scene.render(2900).getBox(WHITE));
        assertEquals(new Box(0, 0, 200, 50), scene.render(3000).getBox(WHITE));
        assertEquals(new Box(0, 0, 300, 50), scene.render(4000).getBox(WHITE));
    }

    @Test
    void emptySyllablesDelayTheNextOne() {
        AssScene scene = new AssScene().event("{\\k100}{\\k50}" + BOX);
        assertEquals(RED, scene.render(990).get(50, 20));
        assertEquals(WHITE, scene.render(1000).get(50, 20));
    }

    /**
     * Such a time doesn't fit into 32 bits. Scripts got made with renderers where it's over at once then.
     */
    @Test
    void absurdlyLongSyllablesAreOver() {
        assertEquals(new Box(0, 0, 300, 50), createScene("\\kf999999999", "\\k0", "\\k0").render(0).getBox(WHITE));
    }

    @Test
    void syllablesWithoutALengthOnlyDelayTheNextOne() {
        // The second one becomes a part of the first one
        AssScene scene = new AssScene().event("{\\k100}HH{\\k50\\k0}HH{\\k100}H");
        int first = scene.render(0).getBox(WHITE).width();
        assertEquals(first, scene.render(1490).getBox(WHITE).width());
        assertTrue(scene.render(1500).getBox(WHITE).width() > first);
        assertEquals(Box.EMPTY, scene.render(1500).getBox(RED));
    }

    @Test
    void bordersAppearTogetherWithTheirSyllable() {
        AssScene scene = new AssScene().style("Border", 1, 5, 0, 7, 20).event(0, 0, 9000, "Border", "", "{\\ko100}" + BOX + "{\\ko100}" + BOX);
        assertEquals(new Box(15, 15, 220, 75), scene.render(500).getBox());
        assertEquals(new Box(15, 15, 225, 75), scene.render(1500).getBox());
    }

    @Test
    void textThatIsUpsideDownGetsFilledFromTheOtherSide() {
        Frame frame = new AssScene().event("{\\an5\\pos(300,100)\\frz180\\kf100}" + BOX).render(300);
        assertEquals(new Box(320, 75, 350, 125), frame.getBox(WHITE));
        assertEquals(new Box(250, 75, 320, 125), frame.getBox(RED));
    }

}
