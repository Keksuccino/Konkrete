package de.keksuccino.persephone.media.subtitle.tx3g;

import de.keksuccino.persephone.media.subtitle.tx3g.TextPlacement.Area;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Map;

import static de.keksuccino.persephone.media.subtitle.tx3g.TimedTextScene.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * The script is twice as large as the video in these tests.
 */
class TextPlacementTest {

    private static final int BLACK = 0x000000FF;
    private static final int BLUE = 0x0000FF80;
    private static final double TOLERANCE = 1.0e-6;

    private static void assertArea(int left, int top, int right, int bottom, Area area) {
        assertNotNull(area);
        assertArrayEquals(new double[] {left, top, right, bottom}, new double[] {area.left(), area.top(), area.right(), area.bottom()}, TOLERANCE);
    }

    private static SampleEntry entry(int flags, int horizontal, int vertical, int background, TextBox box) {
        return new SampleEntry(false, flags, horizontal, vertical, background, box, new StyleRecord(0, 0, 1, 0, 18, WHITE), Map.of());
    }

    private static TextPlacement find(TextRegion region, SampleEntry entry, TextBox sampleBox) {
        return TextPlacement.find(region, entry, sampleBox, 2 * WIDTH, 2 * HEIGHT);
    }

    /**
     * What common programs write if nobody chooses a place. The last number is the alignment like on the number pad.
     */
    @ParameterizedTest
    @CsvSource({
            // No size at all, with a black background
            "0, 0, 0, 0,   0, 0, 0, 0,   1, -1, 0x000000FF, 2",
            // The whole video
            "0, 0, 640, 360,   0, 0, 360, 640,   1, -1, 0, 2", "0, 0, 640, 360,   0, 0, 0, 0,   1, -1, 0, 2", "0, 0, 640, 360,   0, 0, 360, 640,   0, 0, 0, 7", "0, 0, 640, 360,   0, 0, 360, 640,   -1, 1, 0, 6",
            // The lower edge, no matter where the text is in there
            "0, 306, 640, 54,   0, 0, 54, 640,   1, -1, 0x000000FF, 2", "0, 306, 640, 54,   0, 0, 54, 640,   1, 0, 0, 2", "80, 290, 480, 60,   0, 0, 60, 480,   1, 1, 0, 2",
            // The upper edge
            "0, 5, 640, 60,   0, 0, 60, 640,   1, -1, 0, 8", "0, 0, 640, 360,   10, 0, 70, 640,   1, -1, 0, 8",
            // Written before the program knew the size of the video
            "0, 0, 400, 60,   0, 0, 60, 400,   1, -1, 0, 2",
            // Below, above and next to the video
            "0, 360, 640, 60,   0, 0, 60, 640,   1, 0, 0x0000FFFF, 2", "0, -80, 640, 60,   0, 0, 60, 640,   1, 0, 0x0000FFFF, 8", "700, 0, 100, 360,   0, 0, 360, 100,   1, 1, 0, 5"})
    void placesThatNobodyHasChosenAreNormal(int x, int y, int width, int height, int top, int left, int bottom, int right, int horizontal, int vertical, String background, int alignment) {
        TextPlacement placement = find(region(x, y, width, height), entry(0, horizontal, vertical, Long.decode(background).intValue(), new TextBox(top, left, bottom, right)), null);
        assertEquals(new TextPlacement(alignment, null, null, 0.0), placement);
    }

    @Test
    void keepsPlacesInTheMiddleOfTheVideo() {
        TextRegion region = region(100, 100, 200, 80);
        TextBox box = new TextBox(10, 20, 70, 180);
        TextPlacement placement = find(region, entry(0, 0, 1, 0, box), null);
        assertArea(240, 220, 560, 340, placement.box());
        assertNull(placement.background());
        assertEquals(4, placement.alignment());
        assertEquals(2.0, placement.unit(), TOLERANCE);
        // The box of a sample counts more
        assertArea(200, 200, 240, 220, find(region, entry(0, 0, 1, 0, box), new TextBox(0, 0, 10, 20)).box());
        assertEquals(placement, find(region, entry(0, 0, 1, 0, box), NO_BOX));
        // Text in the corner of a narrow box can't be a normal subtitle in the middle
        assertNotNull(find(WHOLE_VIDEO, entry(0, 0, -1, 0, new TextBox(300, 200, 360, 440)), null).box());
    }

    @Test
    void aColoredBackgroundWasChosenBySomebody() {
        TextBox box = new TextBox(10, 0, 50, 640);
        TextRegion region = region(0, 300, 640, 60);
        assertArea(0, 620, 1280, 700, find(region, entry(0, 1, -1, BLUE, box), null).background());
        assertArea(0, 600, 1280, 720, find(region, entry(SampleEntry.FILL_REGION, 1, -1, BLUE, box), null).background());
        assertNull(find(region, entry(0, 1, -1, BLACK, box), null).background());
        // Without any place, there is nothing to fill
        assertNull(find(region(0, 0, 0, 0), entry(0, 1, -1, BLUE, NO_BOX), null).background());
        // A black one can be real too
        assertArea(200, 200, 400, 300, find(region(100, 100, 100, 50), entry(0, 1, -1, BLACK, NO_BOX), null).background());
    }

    @Test
    void theTrackCanBeScaledAndPartlyOutside() {
        TextRegion region = new TextRegion(-100.0, 120.0, 2.0, 0.5, 400.0, 200.0, WIDTH, HEIGHT);
        TextPlacement placement = find(region, entry(0, 1, 1, BLUE, NO_BOX), null);
        assertArea(0, 240, 1280, 440, placement.box());
        assertEquals(1.0, placement.unit(), TOLERANCE);
    }

    @Test
    void movingAndVerticalTextAlwaysHasABox() {
        for (int flags : new int[] {SampleEntry.SCROLL_IN, SampleEntry.SCROLL_OUT, SampleEntry.VERTICAL_TEXT}) {
            assertArea(0, 0, 1280, 720, find(WHOLE_VIDEO, entry(flags, 1, -1, 0, NO_BOX), null).box());
            assertNotNull(find(region(0, 0, 0, 0), entry(flags, 1, -1, 0, NO_BOX), null).box());
        }
    }

}
