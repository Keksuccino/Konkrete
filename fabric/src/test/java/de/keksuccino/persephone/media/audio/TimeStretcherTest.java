package de.keksuccino.persephone.media.audio;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TimeStretcherTest {

    private static final int RATE = 48_000;
    private static final int PIECE = 1200;
    /** What the documentation promises, and the time of one fade, in which the position still moves away. */
    private static final double MAX_DRIFT = RATE * 0.027D;

    /**
     * Two tones that never repeat together, so a jump can't always find a perfect place.
     */
    private static short @NotNull [] createTones(int frames, int channels) {
        short[] samples = new short[frames * channels];
        for (int i = 0; i < samples.length; i++) {
            double time = (i / channels) / (double) RATE;
            // Every channel has another phase
            double phase = (i % channels) * 0.7D;
            samples[i] = (short) Math.round((9000.0D * Math.sin((2.0D * Math.PI * 220.0D * time) + phase)) + (5000.0D * Math.sin((2.0D * Math.PI * 523.25D * time) + phase)));
        }
        return samples;
    }

    /**
     * Stretches everything in pieces, and only gives the stretcher what it asks for.
     */
    private static short @NotNull [] stretch(@NotNull TimeStretcher stretcher, short @NotNull [] samples, int channels) {
        int frames = samples.length / channels;
        short[] result = new short[0];
        short[] piece = new short[PIECE * channels];
        int position = 0;
        while (true) {
            int missing = stretcher.getMissingFrames(PIECE);
            int added = Math.min(missing, frames - position);
            stretcher.write(samples, position, added);
            position += added;
            int count = stretcher.read(piece, 0, PIECE, added < missing);
            if (added == missing) assertEquals(PIECE, count, "There was not enough input");
            if (count == 0) return result;
            int length = result.length;
            result = Arrays.copyOf(result, length + (count * channels));
            System.arraycopy(piece, 0, result, length, count * channels);
        }
    }

    /**
     * How strong a tone is, on average for all tenths of a second. Jumps move the vibrations of a tone a bit, so over a longer time, they would seem to be another one.
     */
    private static double measure(short @NotNull [] samples, double frequency) {
        int length = RATE / 10;
        double sum = 0.0D;
        for (int start = 0; (start + length) <= samples.length; start += length) {
            double real = 0.0D;
            double imaginary = 0.0D;
            for (int i = start; i < (start + length); i++) {
                double angle = (2.0D * Math.PI * frequency * i) / RATE;
                real += samples[i] * Math.cos(angle);
                imaginary += samples[i] * Math.sin(angle);
            }
            sum += (2.0D * Math.hypot(real, imaginary)) / length;
        }
        return sum / (samples.length / length);
    }

    /**
     * The loudness in every 10 milliseconds.
     */
    private static double @NotNull [] getLevels(short @NotNull [] samples) {
        double[] levels = new double[samples.length / 480];
        for (int i = 0; i < (levels.length * 480); i++) levels[i / 480] += (samples[i] * (double) samples[i]) / 480.0D;
        return Arrays.stream(levels).map(Math::sqrt).toArray();
    }

    @ParameterizedTest(name = "speed: {0}")
    @ValueSource(doubles = {0.25D, 0.5D, 0.93D, 1.07D, 1.5D, 2.0D})
    void theLengthChangesButThePitchDoesNot(double speed) {
        TimeStretcher stretcher = new TimeStretcher(RATE, 1);
        stretcher.setSpeed(speed);
        short[] samples = createTones(RATE * 4, 1);
        short[] result = stretch(stretcher, samples, 1);
        assertEquals(samples.length / speed, result.length, 1.0D);
        assertTrue(measure(result, 220.0D) > 6000.0D, "Low tone: " + measure(result, 220.0D));
        assertTrue(measure(result, 523.25D) > 2500.0D, "High tone: " + measure(result, 523.25D));
        assertTrue(measure(result, 220.0D * speed) < ((Math.abs(speed - 1.0D) > 0.1D) ? 1000.0D : 20_000.0D), "The pitch changed");
    }

    @ParameterizedTest(name = "speed: {0}")
    @ValueSource(doubles = {0.25D, 0.5D, 1.25D, 2.0D})
    void jumpsNeverClickOrChangeTheLoudness(double speed) {
        TimeStretcher stretcher = new TimeStretcher(RATE, 1);
        stretcher.setSpeed(speed);
        short[] samples = createTones(RATE * 2, 1);
        short[] result = stretch(stretcher, samples, 1);
        int steepest = 0;
        for (int i = 1; i < samples.length; i++) steepest = Math.max(steepest, Math.abs(samples[i] - samples[i - 1]));
        // The last sample comes right before the end
        for (int i = 1; i < (result.length - RATE / 20); i++) assertTrue(Math.abs(result[i] - result[i - 1]) <= (steepest * 1.2D), "Click at sample " + i);
        double[] original = getLevels(samples);
        double quietest = Arrays.stream(original).min().orElseThrow();
        double loudest = Arrays.stream(original).max().orElseThrow();
        double[] levels = getLevels(result);
        for (int i = 0; i < (levels.length - 5); i++) {
            assertTrue((levels[i] > (quietest * 0.75D)) && (levels[i] < (loudest * 1.25D)), "Level " + levels[i] + " at " + (i * 10) + " ms, but the original has " + quietest + " to " + loudest);
        }
    }

    /**
     * Noise is never similar to itself, so without a correction, every fade would be quieter.
     */
    @Test
    void noiseKeepsItsLoudness() {
        Random random = new Random(1234L);
        short[] samples = new short[RATE * 4];
        for (int i = 0; i < samples.length; i++) samples[i] = (short) Math.max(-32_000, Math.min(32_000, random.nextGaussian() * 6000.0D));
        TimeStretcher stretcher = new TimeStretcher(RATE, 1);
        stretcher.setSpeed(1.9D);
        double average = Arrays.stream(getLevels(stretch(stretcher, samples, 1))).average().orElseThrow();
        assertEquals(6000.0D, average, 200.0D);
    }

    @Test
    void normalSpeedChangesNothing() {
        short[] samples = createTones(RATE, 2);
        assertArrayEquals(samples, stretch(new TimeStretcher(RATE, 2), samples, 2));
        // It also needs nothing in advance then
        assertEquals(PIECE, new TimeStretcher(RATE, 2).getMissingFrames(PIECE));
    }

    /**
     * Every sample tells where it comes from.
     */
    @Test
    void theSoundIsAlwaysCloseToWhereItShouldBe() {
        Random random = new Random(99L);
        for (int run = 0; run < 40; run++) {
            TimeStretcher stretcher = new TimeStretcher(RATE, 1);
            short[] input = new short[8192];
            short[] output = new short[4000];
            long written = 0L;
            for (int i = 0; i < 200; i++) {
                if (random.nextInt(8) == 0) stretcher.setSpeed((random.nextInt(5) == 0) ? 1.0D : (0.25D + (random.nextDouble() * 1.75D)));
                int frames = 1 + random.nextInt(output.length);
                int missing = stretcher.getMissingFrames(frames);
                if (input.length < missing) input = new short[missing];
                for (int j = 0; j < missing; j++) input[j] = (short) ((written + j) % 30_000L);
                stretcher.write(input, 0, missing);
                written += missing;
                double position = stretcher.getPosition();
                assertEquals(frames, stretcher.read(output, 0, frames, false));
                assertEquals(position + (frames * stretcher.getSpeed()), stretcher.getPosition(), 0.01D);
                for (int j = 0; j < frames; j += 7) {
                    double expected = position + (j * stretcher.getSpeed());
                    double difference = Math.abs(((output[j] - (expected % 30_000.0D)) + 45_000.0D) % 30_000.0D - 15_000.0D);
                    // Close to where the numbers start again, a fade mixes very different ones
                    if (((expected % 30_000.0D) > 3000.0D) && ((expected % 30_000.0D) < 27_000.0D)) assertTrue(difference <= MAX_DRIFT, "The sound is " + difference + " samples away");
                }
            }
        }
    }

    @Test
    void allChannelsJumpTogether() {
        short[] left = createTones(RATE * 2, 1);
        short[] both = new short[left.length * 2];
        for (int i = 0; i < left.length; i++) {
            both[i * 2] = left[i];
            // Mixed together, both channels would be silent
            both[(i * 2) + 1] = (short) -left[i];
        }
        TimeStretcher stretcher = new TimeStretcher(RATE, 2);
        stretcher.setSpeed(1.4D);
        short[] result = stretch(stretcher, both, 2);
        for (int i = 0; i < result.length; i += 2) assertEquals(-result[i], result[i + 1], 1.0D);
        assertTrue(getLevels(result)[20] > 5000.0D);
    }

    @Test
    void theSoundGoesOnAfterAnEndThatWasNotOne() {
        TimeStretcher stretcher = new TimeStretcher(RATE, 1);
        stretcher.setSpeed(1.5D);
        short[] samples = createTones(RATE, 1);
        short[] first = stretch(stretcher, Arrays.copyOf(samples, RATE / 2), 1);
        short[] second = stretch(stretcher, Arrays.copyOfRange(samples, RATE / 2, RATE), 1);
        assertEquals(RATE / 1.5D, first.length + second.length, 1.0D);
        assertEquals(RATE, stretcher.getPosition(), 2.0D);
        stretcher.reset();
        assertEquals(0.0D, stretcher.getPosition());
        assertEquals(1.5D, stretcher.getSpeed());
        assertArrayEquals(first, stretch(stretcher, Arrays.copyOf(samples, RATE / 2), 1));
    }

    @Test
    void lowSampleRatesAndSilenceWork() {
        for (int rate : new int[]{100, 8000, 11_025, 192_000}) {
            TimeStretcher stretcher = new TimeStretcher(rate, 2);
            stretcher.setSpeed(0.5D);
            assertEquals(rate * 2.0D, stretch(stretcher, new short[rate * 2], 2).length / 2.0D, 2.0D);
        }
    }

    @Test
    void theSpeedHasLimits() {
        TimeStretcher stretcher = new TimeStretcher(RATE, 1);
        stretcher.setSpeed(100.0D);
        assertEquals(TimeStretcher.MAX_SPEED, stretcher.getSpeed());
        stretcher.setSpeed(-1.0D);
        assertEquals(TimeStretcher.MIN_SPEED, stretcher.getSpeed());
        stretcher.setSpeed(Double.NaN);
        assertEquals(1.0D, stretcher.getSpeed());
    }

}
