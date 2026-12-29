package de.keksuccino.persephone.media.video.mp4;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class CheckpointsTest {

    /**
     * Very long lists have fewer checkpoints per entry, but all of them still have to be right.
     */
    @ParameterizedTest
    @CsvSource({"1, 10, 1", "1, 512, 1", "1, 513, 2", "1, 5000, 16", "256, 300000, 4"})
    void staysRightWhenTheListGetsLonger(int distance, int entries, int largestDistance) {
        Checkpoints checkpoints = new Checkpoints(distance);
        for (int i = 0; i < entries; i++) checkpoints.add(i, i * 3L, i * 7L);

        for (int i = 0; i < entries; i += Math.max(1, entries / 1000)) {
            int checkpoint = checkpoints.findByStart(i * 3L);
            assertEquals(checkpoint, checkpoints.findByValue(i * 7L));
            int entry = checkpoints.getEntry(checkpoint);
            assertTrue(entry <= i && i < entry + largestDistance * Math.max(1, distance));
            assertEquals(entry * 3L, checkpoints.getStart(checkpoint));
            assertEquals(entry * 7L, checkpoints.getValue(checkpoint));
        }
        assertEquals(-1, checkpoints.findByStart(-1));
    }

}
