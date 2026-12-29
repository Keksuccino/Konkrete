package de.keksuccino.persephone.media.video.opus.silk;

import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.nio.ByteBuffer;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SilkDecoderTest {

    private static final int[] SAMPLE_RATES = {8000, 12000, 16000};
    private static final int[] FRAME_SIZES = {480, 960, 1920, 2880};
    private static final int MAX_FRAME_SIZE = 2880;
    /** 20 ms. */
    private static final int LONG_FRAME = 960;
    private static final int SECOND = 48000;

    private final RangeDecoder range = new RangeDecoder();
    private final List<byte[]> speech = SilkSample.packets(SilkSample.SPEECH);
    private final List<byte[]> noise = SilkSample.packets(SilkSample.NOISE);

    /**
     * The hashes are from the output of libopus. SILK is integer arithmetic, so everything has to be exactly the same.
     */
    @ParameterizedTest
    @CsvSource({"1, 9796cdd2a66a4f17e5ca190ecb46ef51", "2, 847e9447856650f185406e0c0e420828"})
    void speechMatchesReferenceDecoder(int channels, String hash) throws NoSuchAlgorithmException {
        assertEquals(hash, this.hash(new SilkDecoder(channels), channels, this.speech));
    }

    /**
     * Random packets use the rare values of all tables, and they have overflows that never happen in real ones.
     */
    @ParameterizedTest
    @CsvSource({"1, da47c526cb4f1caf97955d8fd99792ab", "2, 9ddb257d06fea0aeb69ab83dea8f8b13"})
    void randomPacketsMatchReferenceDecoder(int channels, String hash) throws NoSuchAlgorithmException {
        // With this seed, a stereo weight overflows, and some frames reach the limits for the prediction coefficients and for the stabilization of the frequencies
        Random random = new Random(1757L);
        List<byte[]> packets = new ArrayList<>();
        SilkDecoder decoder = new SilkDecoder(1);
        while (packets.size() < 500) {
            int configuration = random.nextInt(12);
            byte[] packet = new byte[4 + random.nextInt((14 * FRAME_SIZES[configuration & 3]) / 480)];
            random.nextBytes(packet);
            packet[0] = (byte) ((configuration << 3) | (random.nextInt(2) << 2));
            // With 17 or more bits left at the end, there would also be a redundant CELT frame, which libopus would mix into the samples
            this.decode(decoder, List.of(packet), new float[1][MAX_FRAME_SIZE], 0);
            if (((this.range.getSize() * 8) - this.range.getUsedBits()) < 17) packets.add(packet);
        }
        assertEquals(hash, this.hash(new SilkDecoder(channels), channels, packets));
    }

    @Test
    void resetForgetsAllFrames() throws NoSuchAlgorithmException {
        SilkDecoder decoder = new SilkDecoder(2);
        for (int start = 0; start < this.speech.size(); start += 7) {
            List<byte[]> packets = this.speech.subList(start, this.speech.size());
            String expected = this.hash(new SilkDecoder(2), 2, packets);
            this.decode(decoder, this.speech.subList(0, start + 1), new float[2][(start + 1) * MAX_FRAME_SIZE], 0);
            decoder.conceal(120, new float[2][120], 0);
            decoder.reset();
            assertEquals(expected, this.hash(decoder, 2, packets));
        }
        decoder.reset();
        float[][] output = new float[2][LONG_FRAME];
        for (float[] channel : output) Arrays.fill(channel, 1.0F);
        decoder.conceal(LONG_FRAME, output, 0);
        assertArrayEquals(new float[2][LONG_FRAME], output);
    }

    @Test
    void gapsFadeOutWithoutClicks() {
        float[][] output = new float[1][(this.speech.size() * MAX_FRAME_SIZE) + SECOND];
        float[] samples = output[0];
        for (int count = 3; count < this.speech.size(); count++) {
            SilkDecoder decoder = new SilkDecoder(1);
            int start = this.decode(decoder, this.speech.subList(0, count), output, 0);
            decoder.conceal(SECOND, output, start);
            int end = start + SECOND;
            int nextEnd = this.decode(decoder, this.speech.subList(count, count + 1), output, end);

            String message = "Gap after " + count + " packets";
            assertTrue(level(samples, start, start + LONG_FRAME) <= (2.5D * level(samples, start - LONG_FRAME, start)), message);
            assertTrue(largestStep(samples, start, start + LONG_FRAME) <= ((1.5F * largestStep(samples, start - LONG_FRAME, start)) + 2.0F), message);
            assertEquals(0.0D, level(samples, end - LONG_FRAME, end), 1.0D, message);
            assertTrue(largestStep(samples, end, end + 48) <= ((1.5F * largestStep(samples, end + 48, nextEnd)) + 2.0F), message);
        }
    }

    /**
     * Encoders leave out frames while nobody speaks, but the background noise has to stay.
     */
    @Test
    void backgroundNoiseContinuesInShortGaps() {
        float[][] output = new float[1][2 * SECOND];
        SilkDecoder decoder = new SilkDecoder(1);
        int start = this.decode(decoder, this.noise, output, 0);
        double level = level(output[0], start / 2, start);
        assertTrue(level > 30.0D);
        decoder.conceal(SECOND, output, start);
        int pause = (SECOND * 4) / 10;
        for (int part = start; part < (start + pause); part += pause / 4) assertEquals(1.0D, level(output[0], part, part + (pause / 4)) / level, 0.3D);
        assertEquals(0.0D, level(output[0], (start + SECOND) - LONG_FRAME, start + SECOND), 1.0D);
    }

    @Test
    void gapsAreTheSameInSmallParts() {
        for (int count = 1; count < this.speech.size(); count += 6) {
            float[][] whole = this.conceal(count, LONG_FRAME * 3);
            assertArrayEquals(whole, this.conceal(count, LONG_FRAME));
            assertArrayEquals(whole, this.conceal(count, 120));
        }
    }

    private float[][] conceal(int packets, int partSize) {
        SilkDecoder decoder = new SilkDecoder(2);
        this.decode(decoder, this.speech.subList(0, packets), new float[2][packets * MAX_FRAME_SIZE], 0);
        float[][] output = new float[2][LONG_FRAME * 3];
        for (int position = 0; position < output[0].length; position += partSize) decoder.conceal(partSize, output, position);
        return output;
    }

    private static double level(float[] samples, int start, int end) {
        double energy = 0.0D;
        for (int i = start; i < end; i++) energy += samples[i] * samples[i];
        return Math.sqrt(energy / (end - start));
    }

    private static float largestStep(float[] samples, int start, int end) {
        float largest = 0.0F;
        for (int i = start; i < end; i++) largest = Math.max(largest, Math.abs(samples[i] - samples[i - 1]));
        return largest;
    }

    /**
     * @return Where the samples of the last packet end.
     */
    private int decode(SilkDecoder decoder, List<byte[]> packets, float[][] output, int outputOffset) {
        int position = outputOffset;
        for (byte[] packet : packets) {
            int configuration = packet[0] >> 3;
            int samples = FRAME_SIZES[configuration & 3];
            this.range.start(packet, 1, packet.length - 1);
            decoder.decode(this.range, ((packet[0] & 4) != 0) ? 2 : 1, SAMPLE_RATES[configuration >> 2], samples, output, position);
            position += samples;
        }
        return position;
    }

    /**
     * Contains the samples and the final range of every packet.
     */
    private String hash(SilkDecoder decoder, int channels, List<byte[]> packets) throws NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("MD5");
        float[][] output = new float[channels][MAX_FRAME_SIZE];
        for (byte[] packet : packets) {
            int samples = this.decode(decoder, List.of(packet), output, 0);
            ByteBuffer data = ByteBuffer.allocate((samples * channels * 2) + 4);
            for (int i = 0; i < samples; i++) {
                for (float[] channel : output) data.putShort((short) channel[i]);
            }
            digest.update(data.putInt(this.range.getFinalRange()).array());
        }
        return HexFormat.of().formatHex(digest.digest());
    }

}
