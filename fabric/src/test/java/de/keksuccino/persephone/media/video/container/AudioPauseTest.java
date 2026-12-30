package de.keksuccino.persephone.media.video.container;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AudioPauseTest {

    private static final long NANOS_PER_MILLI = 1_000_000L;
    private static final int FRAME_MILLIS = 40;

    private final AudioPause pause = new AudioPause();

    /**
     * Some files store the audio a bit later than the video. That must never look like a pause.
     *
     * @param distance How much video is between two audio packets.
     */
    @ParameterizedTest
    @CsvSource({"0, 40", "0, 3000", "7000, 3000"})
    void audioThatComesRegularlyHasNoPauses(int start, int distance) {
        for (int time = start; time < (start + 60_000); time += FRAME_MILLIS) {
            if (((time - start) % distance) == 0) this.pause.addAudio((time - 5000) * NANOS_PER_MILLI);
            assertNull(this.pause.addVideo(time * NANOS_PER_MILLI));
        }
    }

    /**
     * Others store 10 seconds of audio at once, and then the video for it.
     */
    @Test
    void audioInAdvanceIsNoPause() {
        this.pause.addAudio(10_000L * NANOS_PER_MILLI);
        Packet packet = null;
        for (int time = 0; packet == null; time += FRAME_MILLIS) packet = this.pause.addVideo(time * NANOS_PER_MILLI);
        assertEquals(10_000L + FRAME_MILLIS, packet.timestampNanos() / NANOS_PER_MILLI);
    }

    @Test
    void pausesGrowWithTheVideo() {
        long last = -1L;
        for (int time = 10_000; time < 20_000; time += FRAME_MILLIS) {
            Packet packet = this.pause.addVideo(time * NANOS_PER_MILLI);
            if (packet == null) {
                assertEquals(-1L, last, "Gap at " + time);
                continue;
            }
            assertEquals(TrackType.AUDIO, packet.track());
            assertEquals(0, packet.size());
            // The first one begins right behind the last audio
            assertEquals((last < 0L) ? (10_000L + FRAME_MILLIS) : (last + FRAME_MILLIS), packet.timestampNanos() / NANOS_PER_MILLI);
            last = packet.timestampNanos() / NANOS_PER_MILLI;
        }
        assertEquals(20_000L - (2 * FRAME_MILLIS) - 3000L, last);
        this.pause.reset();
        assertNull(this.pause.addVideo(20_000L * NANOS_PER_MILLI));
    }

    @Test
    void aSingleWrongTimeIsNoPause() {
        assertNull(this.pause.addVideo(0L));
        assertNull(this.pause.addVideo(40L * NANOS_PER_MILLI));
        assertNull(this.pause.addVideo(3_600_000L * NANOS_PER_MILLI));
        assertNull(this.pause.addVideo(80L * NANOS_PER_MILLI));
    }

}
