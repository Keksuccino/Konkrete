package de.keksuccino.persephone.media.video.opus;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.audio.Speaker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class OpusHeaderTest {

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void normalHeaders(int channels) throws VideoFormatException {
        OpusHeader header = new OpusHeader(header(channels, 0));
        assertArrayEquals(Speaker.getDefaults(channels), header.speakers);
        assertStreams(header, 1, channels - 1, IntStream.range(0, channels).toArray());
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
            assertEquals((size < 10) ? 2 : 1, header.speakers.length);
            assertEquals(1.0F, header.gain);
        }
        assertStreams(new OpusHeader(header(0, 0)), 1, 1, 0, 1);
        assertStreams(new OpusHeader(new byte[40]), 1, 1, 0, 1);
        // The mapping is missing
        assertStreams(new OpusHeader(header(2, 1)), 1, 1, 0, 1);
    }

    @Test
    void onlyOtherMajorVersionsAreUnknown() throws VideoFormatException {
        byte[] data = Arrays.copyOf(header(2, 0), 30);
        for (int version = 0; version < 256; version++) {
            data[8] = (byte) version;
            if (version < 16) {
                assertEquals(2, new OpusHeader(data).speakers.length);
            } else {
                assertProblem(Problem.BROKEN_DATA, data);
            }
        }
    }

    @Test
    void surroundSoundHasSeveralStreams() throws VideoFormatException {
        OpusHeader header = new OpusHeader(header(6, 1, 4, 2, 0, 4, 1, 2, 3, 5));
        assertStreams(header, 4, 2, 0, 4, 1, 2, 3, 5);
        assertArrayEquals(Speaker.getVorbisDefaults(6), header.speakers);
        // Channels without a meaning have the usual order of other formats
        header = new OpusHeader(header(6, 255, 6, 0, 0, 1, 2, 3, 4, 5));
        assertStreams(header, 6, 0, 0, 1, 2, 3, 4, 5);
        assertArrayEquals(Speaker.getDefaults(6), header.speakers);
    }

    @Test
    void unusualMappingsArePossible() throws VideoFormatException {
        // One stream for several channels, swapped channels, silent ones, and streams that nobody hears
        assertStreams(new OpusHeader(header(2, 1, 1, 0, 0, 0)), 1, 0, 0, 0);
        assertStreams(new OpusHeader(header(2, 255, 1, 1, 1, 0)), 1, 1, 1, 0);
        assertStreams(new OpusHeader(header(2, 1, 1, 0, 0, 255)), 1, 0, 0, OpusHeader.SILENT);
        assertStreams(new OpusHeader(header(1, 1, 3, 1, 3)), 3, 1, 3);
        int[] mapping = new int[257];
        mapping[0] = 255;
        assertEquals(255, new OpusHeader(header(255, 255, mapping)).streams);
    }

    @Test
    void impossibleMappingsAreBroken() {
        // No stream, more stereo streams than streams, more than 255 decoded channels, and a decoded channel that doesn't exist
        assertProblem(Problem.BROKEN_DATA, header(2, 1, 0, 0, 0, 0));
        assertProblem(Problem.BROKEN_DATA, header(2, 1, 1, 2, 0, 1));
        assertProblem(Problem.BROKEN_DATA, header(2, 1, 200, 56, 0, 1));
        assertProblem(Problem.BROKEN_DATA, header(2, 1, 1, 1, 0, 2));
        // Nobody knows how surround sound is stored without a mapping
        for (int size = 19; size < 27; size++) assertProblem(Problem.BROKEN_DATA, Arrays.copyOf(header(6, 1, 4, 2, 0, 4, 1, 2, 3, 5), size));
    }

    @Test
    void tooManyChannelsForTheMappingFamily() {
        for (int family : new int[] { 0, 2, 3, 254 }) {
            assertArrayEquals(new Object[] { 3 }, assertProblem(Problem.AUDIO_CHANNELS, header(3, family, 2, 1, 0, 1, 2)).getDetails());
        }
        assertArrayEquals(new Object[] { 9 }, assertProblem(Problem.AUDIO_CHANNELS, header(9, 1, 9, 0, 0, 1, 2, 3, 4, 5, 6, 7, 8)).getDetails());
    }

    private static void assertStreams(OpusHeader header, int streams, int stereoStreams, int... mapping) {
        assertEquals(streams, header.streams);
        assertEquals(stereoStreams, header.stereoStreams);
        assertArrayEquals(mapping, header.mapping);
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
