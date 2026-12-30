package de.keksuccino.persephone.media.video.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PcmSamplesTest {

    @ParameterizedTest
    @CsvSource({"0.49, 0", "0.5, 1", "-0.5, 0", "-0.51, -1", "32767.4, 32767", "32768, 32767", "-32768.4, -32768", "-40000, -32768", "Infinity, 32767", "-Infinity, -32768", "NaN, 0"})
    void fractionsGetRounded(float value, int expected) {
        assertEquals(expected, PcmSamples.toSample(value));
    }

    @Test
    void wholeNumbersWith16BitsStayTheSame() {
        for (int value = Short.MIN_VALUE; value <= Short.MAX_VALUE; value++) assertEquals(value, PcmSamples.toSample(value, 16));
    }

    @ParameterizedTest
    @CsvSource({
            "7, 4, 28672", "-8, 4, -32768", "-1, 8, -256", "127, 8, 32512",
            "127, 24, 0", "128, 24, 1", "-128, 24, 0", "-129, 24, -1", "8388607, 24, 32767", "-8388608, 24, -32768", "3, 17, 2",
            "32767, 32, 0", "32768, 32, 1", "2147483647, 32, 32767", "-2147483648, 32, -32768"
    })
    void otherSizesGetConverted(int value, int bits, int expected) {
        assertEquals(expected, PcmSamples.toSample(value, bits));
    }

    @ParameterizedTest
    @CsvSource({"9, 4, 28672", "-2147483648, 4, -32768", "70000, 16, 32767", "8388608, 24, 32767", "2147483647, 24, 32767", "-2147483648, 24, -32768"})
    void impossibleValuesGetCutOff(int value, int bits, int expected) {
        assertEquals(expected, PcmSamples.toSample(value, bits));
    }

}
