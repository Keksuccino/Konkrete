package de.keksuccino.persephone.debug.video;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class VideoTextsTest {

    @Test
    void timesHaveMilliseconds() {
        assertEquals("0:00.000", VideoTexts.formatTime(0.0D));
        assertEquals("1:05.250", VideoTexts.formatTime(65.25D));
        assertEquals("1:02:05.250", VideoTexts.formatTime(3725.25D));
        assertEquals("-0:01.500", VideoTexts.formatTime(-1.5D));
    }

    @Test
    void roundingGoesOnInTheNextUnit() {
        assertEquals("1:00.000", VideoTexts.formatTime(59.9996D));
        assertEquals("1:00:00.000", VideoTexts.formatTime(3599.9999D));
        assertEquals("0:00.000", VideoTexts.formatTime(-0.0001D));
    }

    @Test
    void invalidTimesDontBreakAnything() {
        assertEquals("?", VideoTexts.formatTime(Double.NaN));
    }

}
