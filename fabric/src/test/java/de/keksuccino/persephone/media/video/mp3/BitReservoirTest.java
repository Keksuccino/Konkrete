package de.keksuccino.persephone.media.video.mp3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.junit.jupiter.api.Test;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BitReservoirTest {

    /** A continuous stream of main data. The tests cut it into frames. */
    private final byte[] stream = new byte[6000];
    private final BitReservoir reservoir = new BitReservoir();
    private final PacketBitReader reader = new PacketBitReader();

    BitReservoirTest() {
        new Random(1L).nextBytes(this.stream);
    }

    @Test
    void dataCanStartInEarlierFrames() {
        // Frames that are shorter than the distance, longer than the reservoir, and without any main data
        int[] ends = { 100, 180, 180, 1500, 1530, 4530 };
        int[] distances = { 0, 100, 180, 60, 511, 400 };
        int start = 0;
        for (int i = 0; i < ends.length; i++) {
            this.check(start, ends[i], distances[i]);
            this.reservoir.add(this.stream, start, ends[i]);
            start = ends[i];
        }
    }

    @Test
    void missingDataIsNoticed() {
        assertFalse(this.reservoir.read(this.reader, 1, this.stream, 0, 100));
        this.reservoir.add(this.stream, 0, 100);
        assertFalse(this.reservoir.read(this.reader, 101, this.stream, 100, 200));
        this.reservoir.clear();
        assertFalse(this.reservoir.read(this.reader, 1, this.stream, 100, 200));
        this.check(100, 200, 0);
    }

    /**
     * Frames never share data. If it looks like that, another frame is missing between them.
     */
    @Test
    void usedDataIsGone() {
        // The first frame leaves 40 bytes, and the second one doesn't even need all of them
        this.reservoir.add(this.stream, 0, 200, 0, 160);
        assertFalse(this.reservoir.read(this.reader, 41, this.stream, 200, 300));
        this.check(200, 300, 40);
        this.reservoir.add(this.stream, 200, 300, 40, 10);
        assertFalse(this.reservoir.read(this.reader, 131, this.stream, 300, 400));
        this.check(300, 400, 130);
        // Impossible numbers don't make anything worse
        this.reservoir.add(this.stream, 300, 400, 130, 231);
        this.check(400, 500, 230);
    }

    private void check(int start, int end, int distance) {
        assertTrue(this.reservoir.read(this.reader, distance, this.stream, start, end));
        // A frame never needs more than 2048 bytes behind its start
        int size = distance + Math.min(end - start, 2048);
        assertEquals(size, this.reader.size);
        for (int i = 0; i < size; i++) assertEquals(this.stream[(start - distance) + i], (byte) this.reader.read(8), "Byte " + i);
    }

}
