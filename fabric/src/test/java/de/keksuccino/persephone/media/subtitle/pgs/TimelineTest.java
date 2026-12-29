package de.keksuccino.persephone.media.subtitle.pgs;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class TimelineTest {

    @Test
    void sortsPacketsInAnyOrder() {
        List<Integer> times = new ArrayList<>();
        for (int i = 0; i < 1000; i++) times.add(i);
        Collections.shuffle(times, new Random(1));
        Timeline timeline = new Timeline();
        for (int time : times) timeline.add(set(time * 10L, 0, 0));
        assertEquals(1000, timeline.size());
        for (int i = 0; i < 1000; i++) {
            assertEquals(i * 10L, timeline.get(i).time);
            assertEquals(i - 1, timeline.find(i * 10L - 1));
            assertEquals(i, timeline.find(i * 10L));
            assertEquals(i, timeline.find(i * 10L + 9));
        }
        assertEquals(-1, new Timeline().find(5));
    }

    @Test
    void ignoresPacketsThatItHasAlready() {
        Timeline timeline = new Timeline();
        assertEquals(0, timeline.add(set(10, 1, 0)));
        assertEquals(1, timeline.add(set(20, 2, 0)));
        assertEquals(-1, timeline.add(set(10, 1, 0)));
        assertEquals(-1, timeline.add(set(20, 2, 0)));
        // Another one at the same time
        assertEquals(1, timeline.add(set(10, 5, 0)));
        assertEquals(-1, timeline.add(set(10, 1, 0)));
        assertEquals(3, timeline.size());
    }

    @Test
    void numbersDecideAboutEqualTimes() {
        Timeline timeline = new Timeline();
        DisplaySet text = set(10, 8, 0);
        DisplaySet clear = set(10, 7, 0);
        timeline.add(text);
        assertEquals(0, timeline.add(clear));
        assertSame(text, timeline.get(timeline.find(10)));
    }

    @Test
    void newEpochsComeLastBecauseTheirNumbersCanStartAgain() {
        DisplaySet clear = set(10, 90, PgsWriter.NORMAL);
        DisplaySet text = set(10, 0, PgsWriter.EPOCH_START);
        for (List<DisplaySet> order : List.of(List.of(clear, text), List.of(text, clear))) {
            Timeline timeline = new Timeline();
            for (DisplaySet set : order) timeline.add(set);
            assertSame(text, timeline.get(timeline.find(10)));
        }
    }

    @Test
    void findsWhereDecodingCanStart() {
        Timeline timeline = new Timeline();
        int[] states = {PgsWriter.NORMAL, PgsWriter.EPOCH_START, PgsWriter.NORMAL, PgsWriter.ACQUISITION_POINT, PgsWriter.NORMAL, PgsWriter.NORMAL};
        for (int i = 0; i < states.length; i++) timeline.add(set(i, i, states[i]));
        assertEquals(3, timeline.findState(5, Composition.ACQUISITION_POINT));
        assertEquals(1, timeline.findState(5, Composition.EPOCH_START));
        assertEquals(1, timeline.findState(2, Composition.ACQUISITION_POINT));
        assertEquals(0, timeline.findState(0, Composition.ACQUISITION_POINT));
    }

    @Test
    void removesWhatIsInFrontOfAnIndex() {
        Timeline timeline = new Timeline();
        for (int i = 0; i < 10; i++) timeline.add(set(i, i, 0));
        timeline.removeBefore(0);
        assertEquals(10, timeline.size());
        timeline.removeBefore(7);
        assertEquals(3, timeline.size());
        assertEquals(7, timeline.get(0).time);
        assertEquals(-1, timeline.find(6));
        assertEquals(2, timeline.find(20));
        assertEquals(0, timeline.add(set(6, 6, 0)));
        assertEquals(4, timeline.add(set(10, 10, 0)));
    }

    private static DisplaySet set(long time, int number, int state) {
        return DisplaySet.ofPacket(new PgsWriter(0).numberedComposition(number, 1920, 1080, state, 0).end().toPacket(), time, 0);
    }

}
