package de.keksuccino.persephone.media.video.opus;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OpusHeaderTest {

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void normalHeaders(int channels) throws VideoFormatException {
        OpusHeader header = new OpusHeader(header(channels, 0));
        assertEquals(channels, header.channels);
        assertEquals(1.0F, header.gain);
    }

    @Test
    void gainIsInDecibels() throws VideoFormatException {
        byte[] data = header(2, 0);
        data[17] = 20;
        assertEquals(10.0F, new OpusHeader(data).gain, 0.00001F);
        data[16] = 0x7F;
        data[17] = -7;
        assertEquals((float) Math.pow(10.0D, (-6.0D - (129.0D / 256.0D)) / 20.0D), new OpusHeader(data).gain, 0.00001F);
    }

    @Test
    void missingPartsStandForStereo() throws VideoFormatException {
        byte[] mono = header(1, 0);
        for (int size = 0; size < mono.length; size++) {
            OpusHeader header = new OpusHeader(Arrays.copyOf(mono, size));
            assertEquals((size < 10) ? 2 : 1, header.channels);
            assertEquals(1.0F, header.gain);
        }
        assertEquals(2, new OpusHeader(header(0, 0)).channels);
        assertEquals(2, new OpusHeader(new byte[40]).channels);
    }

    @Test
    void onlyOtherMajorVersionsAreUnknown() throws VideoFormatException {
        byte[] data = Arrays.copyOf(header(2, 0), 30);
        for (int version = 0; version < 256; version++) {
            data[8] = (byte) version;
            if (version < 16) {
                assertEquals(2, new OpusHeader(data).channels);
            } else {
                assertProblem(Problem.BROKEN_DATA, data);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {3, 6, 255})
    void moreThanTwoChannelsAreNotSupported(int channels) {
        // Also if the rest of the header is missing
        assertArrayEquals(new Object[] { channels }, assertProblem(Problem.AUDIO_CHANNELS, header(channels, 1, 2, 1)).getDetails());
        assertArrayEquals(new Object[] { channels }, assertProblem(Problem.AUDIO_CHANNELS, Arrays.copyOf(header(channels, 1), 10)).getDetails());
    }

    @Test
    void mappingsWithOneStreamWork() throws VideoFormatException {
        assertEquals(1, new OpusHeader(header(1, 1, 1, 0, 0)).channels);
        assertEquals(2, new OpusHeader(header(2, 1, 1, 1, 0, 1)).channels);
        assertEquals(2, new OpusHeader(header(2, 255, 1, 1, 0, 1)).channels);
        // The same mono stream for both channels
        assertEquals(1, new OpusHeader(header(2, 1, 1, 0, 0, 0)).channels);
        // The mapping is missing
        assertEquals(2, new OpusHeader(header(2, 1)).channels);
    }

    @Test
    void otherMappingsAreNotSupported() {
        assertProblem(Problem.AUDIO_CODEC, header(2, 255, 2, 0, 0, 1));
        assertProblem(Problem.AUDIO_CODEC, header(1, 1, 2, 0, 0));
        // Swapped channels, a silent one, and only one of two
        assertProblem(Problem.AUDIO_CODEC, header(2, 1, 1, 1, 1, 0));
        assertProblem(Problem.AUDIO_CODEC, header(2, 1, 1, 0, 0, 255));
        assertProblem(Problem.AUDIO_CODEC, header(1, 1, 1, 1, 0));
    }

    /**
     * @param mapping The number of streams, the number of stereo streams, and the index for every channel. Empty if the header ends before.
     */
    private static byte[] header(int channels, int family, int... mapping) {
        byte[] header = Arrays.copyOf(OpusSample.codecPrivate(), 19 + mapping.length);
        header[9] = (byte) channels;
        header[18] = (byte) family;
        for (int i = 0; i < mapping.length; i++) header[19 + i] = (byte) mapping[i];
        return header;
    }

    private static VideoFormatException assertProblem(Problem problem, byte[] header) {
        VideoFormatException exception = assertThrows(VideoFormatException.class, () -> new OpusHeader(header));
        assertEquals(problem, exception.getProblem());
        return exception;
    }

}
