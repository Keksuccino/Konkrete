package de.keksuccino.persephone.media.video.pcm;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.audio.Speaker;
import de.keksuccino.persephone.media.video.pcm.PcmFormat.Encoding;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PcmDecoderTest {

    private static final int RATE = 44100;
    /** Left, right, left, right... */
    private static final short[] SAMPLES = {0, 1, -1, 32767, -32768, 12345, -12345, 256, -256, 255, 100, -100};

    /**
     * The same sound in all formats, after some bytes that don't belong to the packet. What the smaller formats can't store is cut off before.
     */
    @ParameterizedTest
    @CsvSource({"UNSIGNED, 1, 8", "SIGNED, 1, 8", "UNSIGNED, 2, 16", "SIGNED, 2, 16", "UNSIGNED, 3, 24", "SIGNED, 3, 24", "SIGNED, 3, 20", "UNSIGNED, 3, 20", "SIGNED, 4, 32", "UNSIGNED, 4, 32", "SIGNED, 4, 24", "FLOAT, 4, 32", "FLOAT, 8, 64"})
    void allFormatsGiveTheSameSamples(Encoding encoding, int bytes, int bits) throws VideoFormatException {
        short[] expected = SAMPLES.clone();
        if (bits == 8) for (int i = 0; i < expected.length; i++) expected[i] &= (short) 0xFF00;
        for (boolean bigEndian : new boolean[]{false, true}) {
            for (int channels = 1; channels <= 2; channels++) {
                PcmDecoder decoder = decoder(new PcmFormat(encoding, bigEndian, bytes, bits, RATE, List.of(Speaker.getDefaults(channels))));
                byte[] packet = write(expected, encoding, bigEndian, bytes, bits, 5);
                short[] output = new short[expected.length + 3];

                assertEquals(expected.length / channels, decoder.decode(packet, 5, packet.length - 5, output, 3));
                assertArrayEquals(expected, Arrays.copyOfRange(output, 3, output.length));
                assertEquals(List.of(channels, RATE), List.of(decoder.getChannels(), decoder.getSampleRate()));
            }
        }
    }

    /**
     * Unused bits above the sample can contain anything.
     */
    private static byte[] write(short[] samples, Encoding encoding, boolean bigEndian, int bytes, int bits, int offset) {
        byte[] data = new byte[offset + (samples.length * bytes)];
        for (int i = 0; i < samples.length; i++) {
            long value;
            if (encoding == Encoding.FLOAT) {
                value = (bytes == 4) ? Float.floatToIntBits(samples[i] / 32768.0F) : Double.doubleToLongBits(samples[i] / 32768.0D);
            } else {
                value = (bits >= 16) ? ((long) samples[i] << (bits - 16)) : (samples[i] >> (16 - bits));
                if (encoding == Encoding.UNSIGNED) value += 1L << (bits - 1);
                value = (value & ((1L << bits) - 1L)) | (0x5AL << bits);
            }
            byte[] sample = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(value).array();
            for (int j = 0; j < bytes; j++) data[offset + (i * bytes) + (bigEndian ? (bytes - 1 - j) : j)] = sample[j];
        }
        return data;
    }

    @Test
    void moreThan16BitsGetRounded() throws VideoFormatException {
        PcmDecoder decoder = decoder(PcmFormat.ofIntegers(Encoding.SIGNED, true, 3, RATE, Speaker.FRONT_CENTER));
        short[] output = new short[6];

        assertEquals(6, decoder.decode(new byte[]{0, 1, 0x7F, 0, 1, (byte) 0x81, 0x7F, -1, -1, -1, -1, 0x7F, -1, -1, (byte) 0x81, (byte) 0x80, 0, 0}, 0, 18, output, 0));
        assertArrayEquals(new short[]{1, 2, 32767, -1, 0, -32768}, output);
    }

    /**
     * Only finite numbers up to full scale are allowed, but files can have anything.
     */
    @Test
    void floatsOutsideOfTheRangeGetCutOff() throws VideoFormatException {
        PcmDecoder decoder = decoder(PcmFormat.ofFloats(true, 4, RATE, Speaker.FRONT_CENTER));
        ByteBuffer packet = ByteBuffer.allocate(20).putFloat(1.0F).putFloat(-7.0F).putFloat(Float.POSITIVE_INFINITY).putFloat(Float.NaN).putFloat(0.25F);
        short[] output = new short[5];

        assertEquals(5, decoder.decode(packet.array(), 0, 20, output, 0));
        assertArrayEquals(new short[]{32767, -32768, 32767, 0, 8192}, output);
    }

    @Test
    void surroundSoundGetsMixedToStereo() throws VideoFormatException {
        // Only the speakers on the right side, and the subwoofer
        short[] frame = {0, 1000, 0, 20000, 0, 2000};
        PcmDecoder decoder = decoder(PcmFormat.ofIntegers(Encoding.SIGNED, false, 2, RATE, Speaker.getDefaults(frame.length)));
        byte[] packet = write(frame, Encoding.SIGNED, false, 2, 16, 0);
        short[] output = new short[2];

        assertEquals(1, decoder.decode(packet, 0, packet.length, output, 0));
        assertArrayEquals(new short[]{0, (short) Math.round(1000.0D + (2000.0D * Math.sqrt(0.5D)))}, output);
        assertEquals(2, decoder.getChannels());
    }

    /**
     * The number of samples that come out is another one than the number that goes in then.
     */
    @Test
    void extremelyHighSampleRatesGetConverted() throws VideoFormatException {
        for (PcmFormat format : List.of(PcmFormat.ofIntegers(Encoding.SIGNED, false, 2, 768000, Speaker.FRONT_CENTER), PcmFormat.ofFloats(false, 4, 768000, Speaker.FRONT_CENTER))) {
            PcmDecoder decoder = decoder(format);
            assertEquals(192000, decoder.getSampleRate());
            assertEquals(1000, decoder.decode(new byte[4000 * format.bytes()], 0, 4000 * format.bytes(), new short[1000], 0));
        }
    }

    @Test
    void neverWritesMoreThanItSays() throws VideoFormatException {
        PcmDecoder decoder = decoder(PcmFormat.ofIntegers(Encoding.SIGNED, false, 2, RATE, Speaker.getDefaults(2)));
        int max = decoder.getMaxSamplesPerPacket();
        assertEquals(max, decoder.decode(new byte[(max + 1) * 4], 0, (max + 1) * 4, new short[max * 2], 0));
        // An incomplete frame at the end, and nothing else
        assertEquals(1, decoder.decode(new byte[7], 0, 7, new short[2], 0));
        assertEquals(0, decoder.decode(new byte[3], 0, 3, new short[0], 0));
    }

    @Test
    void refusesFormatsThatDoNotExist() {
        assertThrows(VideoFormatException.class, () -> new PcmDecoder(new byte[0]));
        assertThrows(VideoFormatException.class, () -> new PcmDecoder(new byte[]{9, 0, 2, 16, 0, 0, 1, 0, 0}));
        Speaker[] stereo = Speaker.getDefaults(2);
        for (PcmFormat format : List.of(PcmFormat.ofIntegers(Encoding.SIGNED, true, 5, RATE, stereo), PcmFormat.ofIntegers(Encoding.SIGNED, true, 0, RATE, stereo), PcmFormat.ofFloats(true, 2, RATE, stereo), PcmFormat.ofIntegers(Encoding.SIGNED, true, 2, 0, stereo), PcmFormat.ofIntegers(Encoding.SIGNED, true, 2, 10, stereo), PcmFormat.ofIntegers(Encoding.SIGNED, true, 2, RATE), PcmFormat.ofIntegers(Encoding.SIGNED, true, 2, RATE, Speaker.getDefaults(PcmFormat.MAX_CHANNELS + 1)))) {
            assertThrows(VideoFormatException.class, () -> new PcmDecoder(format.toCodecPrivate()), format::toString);
        }
    }

    private static PcmDecoder decoder(PcmFormat format) throws VideoFormatException {
        assertEquals(format, PcmFormat.fromCodecPrivate(format.toCodecPrivate()));
        return new PcmDecoder(format.toCodecPrivate());
    }

}
