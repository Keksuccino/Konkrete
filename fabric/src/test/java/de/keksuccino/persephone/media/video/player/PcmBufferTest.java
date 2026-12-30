package de.keksuccino.persephone.media.video.player;

import org.junit.jupiter.api.Test;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PcmBufferTest {

    private static final int CAPACITY = 1000;
    private static final int HISTORY = 400;

    /**
     * Every sample tells its own number, so wrong ones get noticed.
     */
    @Test
    void theLastFramesCanGetReadAgain() {
        PcmBuffer buffer = new PcmBuffer(48_000, 2, CAPACITY, HISTORY);
        Random random = new Random(5L);
        short[] samples = new short[CAPACITY * 2];
        int written = 0;
        for (int i = 0; i < 5000; i++) {
            int count = Math.min(random.nextInt(300), buffer.getFree());
            for (int j = 0; j < (count * 2); j++) samples[j] = (short) ((written * 2) + j);
            assertEquals(count, buffer.write(samples, 0, count));
            written += count;
            if (random.nextInt(4) == 0) {
                long frame = Math.max(0L, buffer.getReadFrame() - random.nextInt(HISTORY + 1));
                // After going back once, the frames before that aren't safe anymore
                if (buffer.canGoBackTo(frame)) buffer.goBackTo(frame);
            }
            int start = (int) buffer.getReadFrame();
            int read = buffer.read(samples, 0, random.nextInt(300));
            for (int j = 0; j < (read * 2); j++) assertEquals((short) ((start * 2) + j), samples[j]);
            assertTrue(buffer.getFree() >= 0);
        }
    }

    @Test
    void theHistoryNeverGetsOverwritten() {
        PcmBuffer buffer = new PcmBuffer(48_000, 1, CAPACITY, HISTORY);
        assertEquals(CAPACITY, buffer.getFree());
        assertEquals(CAPACITY, buffer.write(new short[2000], 0, 2000));
        assertEquals(600, buffer.read(new short[600], 0, 600));
        assertEquals(600, buffer.write(new short[2000], 0, 2000));
        assertTrue(buffer.canGoBackTo(200L));
        assertFalse(buffer.canGoBackTo(199L));
        assertFalse(buffer.canGoBackTo(601L));
        assertThrows(IllegalArgumentException.class, () -> buffer.goBackTo(199L));
        buffer.goBackTo(200L);
        assertEquals(0, buffer.getFree());
        assertEquals(1400, buffer.getSize());
        buffer.reset(0L);
        assertFalse(buffer.canGoBackTo(-1L));
        assertEquals(CAPACITY, buffer.getFree());
    }

}
