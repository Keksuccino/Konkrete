package de.keksuccino.persephone.media.video.audio;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;
import java.util.Random;

import static de.keksuccino.persephone.media.video.audio.Speaker.*;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChannelMixerTest {

    private static final int RATE = 48000;

    @Test
    void monoAndStereoOnlyGetRounded() {
        for (int channels = 1; channels <= 2; channels++) {
            ChannelMixer mixer = new ChannelMixer(RATE, Speaker.getDefaults(channels));
            assertEquals(channels, mixer.getOutputChannels());
            // Also sound that is too loud. The limiter would change everything around it
            float[][] samples = createNoise(channels, 1000, 40000.0F);
            int[][] wholeSamples = new int[channels][1000];
            short[] expected = new short[1000 * channels];
            for (int i = 0; i < expected.length; i++) {
                int channel = i % channels;
                expected[i] = PcmSamples.toSample(samples[channel][i / channels]);
                wholeSamples[channel][i / channels] = expected[i];
            }
            short[] output = new short[expected.length];
            assertEquals(1000, mixer.write(samples, 0, 1000, output, 0));
            assertArrayEquals(expected, output);
            Arrays.fill(output, (short) 0);
            assertEquals(1000, mixer.write(wholeSamples, 16, 0, 1000, output, 0));
            assertArrayEquals(expected, output);
        }
    }

    @Test
    void everySpeakerHasItsFactors() {
        assertFactors(1.0D, 0.0D, FRONT_LEFT, FRONT_LEFT_OF_CENTER, TOP_FRONT_LEFT);
        assertFactors(0.0D, 1.0D, FRONT_RIGHT, FRONT_RIGHT_OF_CENTER, TOP_FRONT_RIGHT);
        assertFactors(0.70711D, 0.70711D, FRONT_CENTER, TOP_FRONT_CENTER);
        assertFactors(0.70711D, 0.0D, SIDE_LEFT, BACK_LEFT, TOP_BACK_LEFT);
        assertFactors(0.0D, 0.70711D, SIDE_RIGHT, BACK_RIGHT, TOP_BACK_RIGHT);
        assertFactors(0.5D, 0.5D, BACK_CENTER, TOP_CENTER, TOP_BACK_CENTER);
        assertFactors(0.0D, 0.0D, LOW_FREQUENCY, UNKNOWN);
    }

    private static void assertFactors(double left, double right, Speaker... speakers) {
        for (Speaker speaker : speakers) {
            ChannelMixer mixer = new ChannelMixer(RATE, FRONT_LEFT, FRONT_RIGHT, speaker);
            assertArrayEquals(new double[] { left, right }, getFactors(mixer, 3, 2), 0.0001D, speaker.name());
        }
    }

    /**
     * Returns the factors of one input channel for all outputs.
     */
    private static double[] getFactors(ChannelMixer mixer, int channels, int channel) {
        float[][] samples = new float[channels][1];
        samples[channel][0] = 20000.0F;
        short[] output = new short[mixer.getOutputChannels()];
        mixer.write(samples, 0, 1, output, 0);
        double[] factors = new double[output.length];
        for (int i = 0; i < factors.length; i++) factors[i] = output[i] / 20000.0D;
        return factors;
    }

    @Test
    void codecsCanChangeTheLevels() {
        ChannelMixer mixer = new ChannelMixer(RATE, FRONT_LEFT, FRONT_CENTER, FRONT_RIGHT, BACK_CENTER, SIDE_RIGHT, LOW_FREQUENCY);
        mixer.setLevels(0.5F, 0.0F, 0.0F);
        assertArrayEquals(new double[] { 1.0D, 0.0D }, getFactors(mixer, 6, 0));
        assertArrayEquals(new double[] { 0.5D, 0.5D }, getFactors(mixer, 6, 1));
        assertArrayEquals(new double[] { 0.0D, 0.0D }, getFactors(mixer, 6, 3));
        assertArrayEquals(new double[] { 0.0D, 0.0D }, getFactors(mixer, 6, 5));
        mixer.setLevels(0.5F, 0.6F, 0.3F);
        assertArrayEquals(new double[] { 0.42426D, 0.42426D }, getFactors(mixer, 6, 3), 0.0001D);
        assertArrayEquals(new double[] { 0.0D, 0.6D }, getFactors(mixer, 6, 4), 0.0001D);
        assertArrayEquals(new double[] { 0.3D, 0.3D }, getFactors(mixer, 6, 5), 0.0001D);
    }

    @ParameterizedTest
    @ValueSource(ints = {8, 16, 24, 32})
    void wholeNumbersGetMixedLikeFractions(int bits) {
        Random random = new Random(3L);
        int[][] whole = new int[6][500];
        float[][] fractions = new float[6][500];
        for (int channel = 0; channel < 6; channel++) {
            for (int i = 0; i < 500; i++) {
                whole[channel][i] = random.nextInt() >> (32 - bits);
                fractions[channel][i] = (float) Math.scalb((double) whole[channel][i], 16 - bits);
            }
        }
        short[] expected = new short[1000];
        short[] output = new short[1000];
        new ChannelMixer(RATE, Speaker.getDefaults(6)).write(fractions, 0, 500, expected, 0);
        new ChannelMixer(RATE, Speaker.getDefaults(6)).write(whole, bits, 0, 500, output, 0);
        for (int i = 0; i < expected.length; i++) assertEquals(expected[i], output[i], 1.0D);
    }

    @Test
    void onlyTheGivenPartIsUsed() {
        float[][] samples = createNoise(3, 100, 9000.0F);
        float[][] part = Arrays.stream(samples).map(channel -> Arrays.copyOfRange(channel, 40, 70)).toArray(float[][]::new);
        short[] expected = new short[60];
        new ChannelMixer(RATE, Speaker.getDefaults(3)).write(part, 0, 30, expected, 0);
        short[] output = new short[80];
        Arrays.fill(output, (short) 7);
        float[][] before = Arrays.stream(samples).map(float[]::clone).toArray(float[][]::new);
        ChannelMixer mixer = new ChannelMixer(RATE, Speaker.getDefaults(3));
        // The first call is longer, so its samples are still in the memory of the mixer
        mixer.write(samples, 0, 100, new short[200], 0);
        assertEquals(30, mixer.write(samples, 40, 30, output, 10));
        assertArrayEquals(expected, Arrays.copyOfRange(output, 10, 70));
        for (int i = 0; i < 10; i++) assertTrue((output[i] == 7) && (output[70 + i] == 7));
        assertArrayEquals(before, samples);
    }

    @Test
    void aSingleAudibleChannelIsMono() {
        ChannelMixer mixer = new ChannelMixer(RATE, FRONT_CENTER, LOW_FREQUENCY);
        assertEquals(1, mixer.getOutputChannels());
        assertArrayEquals(new double[] { 1.0D }, getFactors(mixer, 2, 0), 0.0001D);
        assertArrayEquals(new double[] { 0.0D }, getFactors(mixer, 2, 1));
        assertEquals(1, new ChannelMixer(RATE, UNKNOWN, UNKNOWN, UNKNOWN).getOutputChannels());
    }

    /**
     * The player asks a decoder only once for the number of channels.
     */
    @Test
    void outputKeepsItsChannels() {
        ChannelMixer stereo = new ChannelMixer(RATE, FRONT_LEFT, FRONT_RIGHT);
        stereo.setFormat(RATE, FRONT_CENTER);
        assertEquals(2, stereo.getOutputChannels());
        assertArrayEquals(new double[] { 0.70711D, 0.70711D }, getFactors(stereo, 1, 0), 0.0001D);
        stereo.setFormat(RATE, FRONT_LEFT, FRONT_RIGHT);
        assertArrayEquals(new double[] { 1.0D, 0.0D }, getFactors(stereo, 2, 0));

        ChannelMixer mono = new ChannelMixer(RATE, FRONT_CENTER);
        mono.setFormat(RATE, Speaker.getDefaults(6));
        assertEquals(1, mono.getOutputChannels());
        // The line for mono in the table of ITU-R BS.775
        double[] expected = { 0.70711D, 0.70711D, 1.0D, 0.0D, 0.5D, 0.5D };
        for (int channel = 0; channel < 6; channel++) assertEquals(expected[channel], getFactors(mono, 6, channel)[0], 0.0001D);
    }

    /**
     * Files that got joined can change their sample rate, but the player asks a decoder only once for it.
     */
    @Test
    void outputKeepsItsSampleRate() {
        ChannelMixer mixer = new ChannelMixer(RATE, FRONT_LEFT, FRONT_RIGHT);
        assertEquals(1152, mixer.getMaxFrames(1152, RATE));
        assertEquals(1152, mixer.getMaxFrames(1152, 2 * RATE));
        int maxFrames = mixer.getMaxFrames(1152, 32000);
        assertEquals(1728, maxFrames);
        float[][] samples = new float[2][1152];
        Arrays.fill(samples[0], 1000.0F);
        Arrays.fill(samples[1], -3000.0F);
        short[] output = new short[maxFrames * 2];
        for (int rate : new int[] { 32000, 44100, RATE, 44100, 96000 }) {
            mixer.setFormat(rate, FRONT_LEFT, FRONT_RIGHT);
            int count = 0;
            for (int i = 0; i < 50; i++) {
                int frames = mixer.write(samples, 0, 1152, output, 0);
                assertTrue(frames <= maxFrames);
                count += frames;
            }
            assertEquals(Math.ceil((50.0D * 1152.0D * RATE) / rate), count);
            assertEquals(1000, output[0]);
            assertEquals(-3000, output[1]);
        }
    }

    /**
     * Sound cards can't play extremely high rates, so the output only has a part of them. All others stay like they are.
     */
    @ParameterizedTest
    @CsvSource({"8000, 8000", "192000, 192000", "192001, 96000", "352800, 176400", "705600, 176400", "768000, 192000", "1000000, 166666"})
    void outputNeverHasAnExtremeSampleRate(int inputRate, int outputRate) {
        ChannelMixer mixer = new ChannelMixer(inputRate, FRONT_LEFT, FRONT_RIGHT);
        assertEquals(outputRate, mixer.getSampleRate());
        float[][] samples = new float[2][4096];
        Arrays.fill(samples[0], 1000.0F);
        Arrays.fill(samples[1], -3000.0F);
        short[] output = new short[2 * mixer.getMaxFrames(4096, inputRate)];
        int count = 0;
        for (int i = 0; i < 10; i++) count += mixer.write(samples, 0, 4096, output, 0);
        assertEquals((40960.0D * outputRate) / inputRate, count, 1.0D);
        assertEquals(1000, output[0]);
        assertEquals(-3000, output[1]);
    }

    @Test
    void loudSoundDoesNotGetCutOff() {
        ChannelMixer mixer = new ChannelMixer(RATE, Speaker.getDefaults(6));
        float[][] samples = new float[6][RATE / 2];
        // All channels have the same wave, so together it's 2.4 times as loud as allowed
        for (float[] channel : samples) {
            for (int i = 0; i < channel.length; i++) channel[i] = (float) (32000.0D * Math.sin(i * 0.01D));
        }
        short[] output = new short[RATE];
        for (int start = 0; start < samples[0].length; start += 1000) mixer.write(samples, start, 1000, output, start * 2);
        double factor = 32767.0D / (32000.0D * (1.0D + Math.sqrt(2.0D)));
        for (int i = 4000; i < output.length; i++) assertEquals(samples[0][i / 2] * (1.0D + Math.sqrt(2.0D)) * factor, output[i], 3.0D);
    }

    @Test
    void resetForgetsLoudSound() {
        ChannelMixer mixer = new ChannelMixer(RATE, Speaker.getDefaults(6));
        float[][] quiet = createNoise(6, 500, 1000.0F);
        short[] expected = new short[1000];
        mixer.write(quiet, 0, 500, expected, 0);
        short[] output = new short[1000];
        mixer.write(createNoise(6, 500, 32000.0F), 0, 500, output, 0);
        mixer.reset();
        mixer.write(quiet, 0, 500, output, 0);
        assertArrayEquals(expected, output);
    }

    private static float[][] createNoise(int channels, int length, float level) {
        Random random = new Random(1L);
        float[][] noise = new float[channels][length];
        for (float[] channel : noise) {
            for (int i = 0; i < length; i++) channel[i] = (random.nextFloat() - 0.5F) * 2.0F * level;
        }
        return noise;
    }

}
