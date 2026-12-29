package de.keksuccino.persephone.media.video.vp9.header;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

class CodecPrivateTest {

    @Test
    void acceptsSupportedAndUnknownData() {
        byte[] supported = create(0, 8, 1);
        for (int size = 0; size <= supported.length; size++) {
            byte[] cutOff = Arrays.copyOf(supported, size);
            assertDoesNotThrow(() -> CodecPrivate.check(cutOff));
        }
        assertDoesNotThrow(() -> CodecPrivate.check(create(0, 8, 0)));
        assertDoesNotThrow(() -> CodecPrivate.check(new byte[]{1, 0, 0, 0, 0, 31, -128, 2, 2, 2, 0, 0}));
    }

    @ParameterizedTest
    @CsvSource({"1, 8, 2, CHROMA_FORMAT, 4:2:2", "1, 8, 3, CHROMA_FORMAT, 4:4:4", "1, 8, 4, CHROMA_FORMAT, 4:4:0", "2, 10, 1, BIT_DEPTH, 10", "2, 12, 1, BIT_DEPTH, 12"})
    void unsupportedVideosSayWhy(int profile, int bitDepth, int chroma, Problem problem, String detail) {
        VideoFormatException exception = assertThrows(VideoFormatException.class, () -> CodecPrivate.check(create(profile, bitDepth, chroma)));
        assertSame(problem, exception.getProblem());
        assertEquals(detail, exception.getDetails()[0].toString());
    }

    /** Every feature has an id, a length and its value. The second one is level 3.1. */
    private static byte[] create(int profile, int bitDepth, int chroma) {
        return new byte[]{1, 1, (byte) profile, 2, 1, 31, 3, 1, (byte) bitDepth, 4, 1, (byte) chroma};
    }

}
