package de.keksuccino.persephone.media.video.decoder.job;

import org.junit.jupiter.api.Test;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrameCostsTest {

    private final FrameCosts costs = new FrameCosts();
    private final Random random = new Random(5L);

    private static long getNanos(int dataSize) {
        return 2_000_000L + Math.round(30_000.0D * Math.sqrt(dataSize));
    }

    private void learn(int frames, double factor) {
        for (int i = 0; i < frames; i++) {
            int dataSize = this.random.nextInt(50_000);
            this.costs.learn(dataSize, Math.round(getNanos(dataSize) * factor));
        }
    }

    @Test
    void thereIsAnEstimateBeforeTheFirstFrame() {
        assertTrue(this.costs.estimateNanos(1000) > 0.0D);
    }

    @Test
    void findsBothPartsOfTheCosts() {
        this.learn(20, 1.0D);
        // Also for sizes that it never saw, like the first large key frame
        for (int dataSize : new int[]{0, 100, 40_000, 1_000_000}) assertEquals(getNanos(dataSize), this.costs.estimateNanos(dataSize), getNanos(dataSize) * 0.01D);
    }

    @Test
    void followsChanges() {
        this.learn(500, 1.0D);
        this.learn(200, 3.0D);
        assertEquals(getNanos(10_000) * 3.0D, this.costs.estimateNanos(10_000), getNanos(10_000) * 0.1D);
    }

    @Test
    void framesWithTheSameSizeGiveTheAverage() {
        for (int i = 0; i < 1000; i++) this.costs.learn(5000, ((i & 1) == 0) ? 2_000_000L : 4_000_000L);
        assertEquals(3_000_000.0D, this.costs.estimateNanos(5000), 50_000.0D);
        assertEquals(3_000_000.0D, this.costs.estimateNanos(50_000), 50_000.0D);
    }

    /** Large frames can be faster than small ones for a while. Everything negative would confuse the plan. */
    @Test
    void estimatesAreNeverNegative() {
        for (int i = 0; i < 50; i++) this.costs.learn(1000 * i, 50_000_000L - (1_000_000L * i));
        for (int dataSize : new int[]{0, 10_000, 100_000_000}) assertTrue(this.costs.estimateNanos(dataSize) >= 0.0D);
    }

    @Test
    void hiddenFramesCountForTheLoad() {
        assertEquals(0.0D, this.costs.getLoad());
        for (int i = 0; i < 300; i++) {
            this.costs.addPacedFrame(6_000_000L, 0L);
            this.costs.addPacedFrame(2_000_000L, 40_000L);
        }
        // Both frames of a picture together, for each microsecond of the video
        assertEquals(200.0D, this.costs.getLoad(), 4.0D);
    }

}
