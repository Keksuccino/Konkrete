package de.keksuccino.persephone.media.video.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Arrays;
import java.util.EnumSet;

import static de.keksuccino.persephone.media.video.audio.Speaker.*;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class SpeakerTest {

    @Test
    void masksUseTheBitsOfWaveFiles() {
        // The numbers are from RFC 9639, section 8.6.2
        assertSpeakers(fromMask(3, 1 | (1 << 1) | (1 << 3)), FRONT_LEFT, FRONT_RIGHT, LOW_FREQUENCY);
        assertSpeakers(fromMask(4, (1 << 2) | (1 << 4) | (1 << 5) | (1 << 8)), FRONT_CENTER, BACK_LEFT, BACK_RIGHT, BACK_CENTER);
        assertSpeakers(fromMask(4, (1 << 6) | (1 << 7) | (1 << 9) | (1 << 10)), FRONT_LEFT_OF_CENTER, FRONT_RIGHT_OF_CENTER, SIDE_LEFT, SIDE_RIGHT);
        assertSpeakers(fromMask(7, 0x3F800), TOP_CENTER, TOP_FRONT_LEFT, TOP_FRONT_CENTER, TOP_FRONT_RIGHT, TOP_BACK_LEFT, TOP_BACK_CENTER, TOP_BACK_RIGHT);
    }

    @Test
    void incompleteMasks() {
        assertSpeakers(fromMask(4, 1 | (1 << 2)), FRONT_LEFT, FRONT_CENTER, UNKNOWN, UNKNOWN);
        assertSpeakers(fromMask(3, 0x3F), FRONT_LEFT, FRONT_RIGHT, FRONT_CENTER);
        // Without any known bit, the mask doesn't tell anything
        assertArrayEquals(getDefaults(6), fromMask(6, 0));
        assertArrayEquals(getDefaults(6), fromMask(6, 0xFFFC0000));
        assertSpeakers(fromMask(1, 1 << 3), FRONT_CENTER);
        assertSpeakers(fromMask(2, 0x30), FRONT_LEFT, FRONT_RIGHT);
    }

    /**
     * Both orders have the same speakers, only at other places.
     */
    @ParameterizedTest
    @CsvSource({"1", "2", "3", "4", "5", "6", "7", "8", "9", "20", "255"})
    void everyChannelHasASpeaker(int channels) {
        Speaker[] defaults = getDefaults(channels);
        Speaker[] vorbis = getVorbisDefaults(channels);
        assertEquals(channels, defaults.length);
        assertEquals(channels, vorbis.length);
        assertEquals(EnumSet.copyOf(Arrays.asList(defaults)), EnumSet.copyOf(Arrays.asList(vorbis)));
        assertEquals(Math.min(channels, 8), Arrays.stream(defaults).filter(speaker -> speaker != UNKNOWN).distinct().count());
    }

    @Test
    void surroundOrders() {
        assertSpeakers(getDefaults(6), FRONT_LEFT, FRONT_RIGHT, FRONT_CENTER, LOW_FREQUENCY, BACK_LEFT, BACK_RIGHT);
        assertSpeakers(getDefaults(8), FRONT_LEFT, FRONT_RIGHT, FRONT_CENTER, LOW_FREQUENCY, BACK_LEFT, BACK_RIGHT, SIDE_LEFT, SIDE_RIGHT);
        assertSpeakers(getVorbisDefaults(6), FRONT_LEFT, FRONT_CENTER, FRONT_RIGHT, BACK_LEFT, BACK_RIGHT, LOW_FREQUENCY);
        assertSpeakers(getVorbisDefaults(8), FRONT_LEFT, FRONT_CENTER, FRONT_RIGHT, SIDE_LEFT, SIDE_RIGHT, BACK_LEFT, BACK_RIGHT, LOW_FREQUENCY);
    }

    private static void assertSpeakers(Speaker[] actual, Speaker... expected) {
        assertArrayEquals(expected, actual);
    }

}
