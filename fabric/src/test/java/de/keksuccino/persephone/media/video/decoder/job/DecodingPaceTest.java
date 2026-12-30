package de.keksuccino.persephone.media.video.decoder.job;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DecodingPaceTest {

    private final DecodingPace pace = new DecodingPace();

    @Test
    void timeLeftIsTheTimeUntilThePictureAppearsWithoutTheReserve() {
        assertFalse(this.pace.isSet());
        // Clocks can have any value, also close to an overflow
        long now = Long.MAX_VALUE - 1_000_000L;
        this.pace.set(2_000_000L, now, 500.0D, 30_000_000L);
        assertTrue(this.pace.isSet());
        assertEquals(20_000_000.0D, this.pace.getTimeLeft(2_100_000L, now), 1.0D);
        assertEquals(15_000_000.0D, this.pace.getTimeLeft(2_100_000L, now + 5_000_000L), 1.0D);
        assertEquals(-30_000_000.0D, this.pace.getTimeLeft(2_000_000L, now), 1.0D);
    }

    /** The player uses the smallest possible timestamp for pictures that nobody gets to see. They are always late. */
    @Test
    void timestampsCanHaveAnyValue() {
        this.pace.set(5L, 0L, 1000.0D, 0L);
        assertTrue(this.pace.getTimeLeft(Long.MIN_VALUE, 0L) < 0.0D);
        assertTrue(this.pace.getTimeLeft(Long.MAX_VALUE, 0L) > 0.0D);
    }

    @Test
    void onlyFramesAfterAnotherOneHaveADuration() {
        assertEquals(-1L, this.pace.addFrame(100L));
        this.pace.set(0L, 0L, 1.0D, 0L);
        assertEquals(-1L, this.pace.addFrame(200L));
        assertEquals(50L, this.pace.addFrame(250L));
        assertEquals(0L, this.pace.addFrame(250L));
        // Some files have times that go back
        assertEquals(0L, this.pace.addFrame(100L));
        // A jump is no duration
        this.pace.clear();
        assertFalse(this.pace.isSet());
        assertEquals(-1L, this.pace.addFrame(5000L));
        this.pace.set(0L, 0L, 1.0D, 0L);
        assertEquals(-1L, this.pace.addFrame(5050L));
    }

}
