package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.decoder.Degradation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class DegradationControllerTest {

    private static final long MILLISECOND = 1_000_000L;
    private static final long SECOND = 1000L * MILLISECOND;
    /** One packet every 40 milliseconds. */
    private static final long INTERVAL = 40L * MILLISECOND;
    /** How long before its picture appears a packet gets submitted. */
    private static final long TIME_LEFT = 400L * MILLISECOND;
    private static final double LOW_LOAD = 0.3D;

    private final DegradationController controller = new DegradationController();
    /** The clock of the computer can have negative values. */
    private long now = -3L * SECOND;

    private void update(long neededMillis, double load, boolean keyFrame) {
        this.controller.update(TIME_LEFT, neededMillis * MILLISECOND, load, keyFrame, this.now);
        this.now += INTERVAL;
    }

    /**
     * Submits packets without a key frame until the level changes.
     *
     * @return How long that took, or -1 if it didn't change.
     */
    private long runUntilChange(long neededMillis, double load, long maxNanos) {
        Degradation before = this.controller.getLevel();
        long start = this.now;
        while ((this.now - start) <= maxNanos) {
            long time = this.now;
            this.update(neededMillis, load, false);
            if (this.controller.getLevel() != before) return time - start;
        }
        return -1L;
    }

    @Test
    void waitingPicturesHideHardFrames() {
        for (int i = 0; i < 100; i++) this.update(((i % 10) == 0) ? 260L : 20L, 0.95D, (i % 10) == 0);
        assertSame(Degradation.NONE, this.controller.getLevel());
    }

    @Test
    void filtersGoBeforeThePictureIsLate() {
        this.update(280L, LOW_LOAD, false);
        assertSame(Degradation.SKIP_FILTERS, this.controller.getLevel());
    }

    @Test
    void picturesOnlyGetLeftOutIfTheyAreTooLateForAWhile() {
        this.update(500L, 1.2D, false);
        for (int i = 0; i < 50; i++) {
            for (int j = 0; j < 10; j++) this.update(500L, 1.2D, false);
            this.update(390L, 1.2D, false);
        }
        assertSame(Degradation.SKIP_FILTERS, this.controller.getLevel());
        assertEquals(520L * MILLISECOND, this.runUntilChange(500L, 1.2D, SECOND));
        assertSame(Degradation.SKIP_FRAMES, this.controller.getLevel());
        assertEquals(-1L, this.runUntilChange(5000L, 3.0D, 100L * SECOND));
    }

    @Test
    void fullQualityComesBackAtAKeyFrame() {
        this.update(300L, LOW_LOAD, false);
        // Too early
        this.update(20L, LOW_LOAD, true);
        assertEquals(-1L, this.runUntilChange(20L, LOW_LOAD, 3L * SECOND));
        this.update(20L, LOW_LOAD, true);
        assertSame(Degradation.NONE, this.controller.getLevel());
    }

    @Test
    void fullQualityComesBackLaterWithoutKeyFrames() {
        this.update(300L, LOW_LOAD, false);
        assertEquals(DegradationController.MIN_CALM_NANOS + DegradationController.KEY_FRAME_NANOS, this.runUntilChange(20L, LOW_LOAD, 100L * SECOND));
        assertSame(Degradation.NONE, this.controller.getLevel());
    }

    @Test
    void aComputerThatIsBusyKeepsTheLevel() {
        this.update(300L, 0.9D, false);
        for (int i = 0; i < 1000; i++) this.update(20L, 0.75D, true);
        assertSame(Degradation.SKIP_FILTERS, this.controller.getLevel());
        // One hard frame starts the calm time again
        for (int i = 0; i < 1000; i++) this.update(((i % 40) == 0) ? 300L : 20L, LOW_LOAD, true);
        assertSame(Degradation.SKIP_FILTERS, this.controller.getLevel());
    }

    @Test
    void allFramesComeBackBeforeTheFilters() {
        this.runUntilChange(500L, 1.2D, SECOND);
        this.runUntilChange(500L, 1.2D, SECOND);
        assertSame(Degradation.SKIP_FRAMES, this.controller.getLevel());
        // Without half of the frames, the load looks lower than it really is
        assertEquals(-1L, this.runUntilChange(20L, 0.6D, 100L * SECOND));
        assertEquals(DegradationController.MIN_CALM_NANOS, this.runUntilChange(20L, LOW_LOAD, 100L * SECOND));
        assertSame(Degradation.SKIP_FILTERS, this.controller.getLevel());
    }

    /** Otherwise, the quality would jump back and forth all the time on a computer that is just a bit too slow. */
    @Test
    void failedAttemptsTakeLongerAndLonger() {
        long expected = DegradationController.MIN_CALM_NANOS;
        for (int i = 0; i < 8; i++) {
            this.update(300L, 0.9D, false);
            assertSame(Degradation.SKIP_FILTERS, this.controller.getLevel());
            assertEquals(expected + DegradationController.KEY_FRAME_NANOS, this.runUntilChange(20L, LOW_LOAD, 200L * SECOND));
            expected = Math.min(expected * 2L, DegradationController.MAX_CALM_NANOS);
        }
        // An attempt that worked for a long time didn't fail
        this.runUntilChange(20L, LOW_LOAD, 200L * SECOND);
        this.update(300L, 0.9D, false);
        assertEquals(DegradationController.MIN_CALM_NANOS + DegradationController.KEY_FRAME_NANOS, this.runUntilChange(20L, LOW_LOAD, 200L * SECOND));
    }

}
