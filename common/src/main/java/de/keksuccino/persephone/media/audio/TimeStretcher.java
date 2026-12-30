package de.keksuccino.persephone.media.audio;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Makes sound faster or slower without changing its pitch, so voices and music still sound normal. Works while the sound plays, with small pieces of 16-bit samples:
 *
 * <pre>{@code
 * TimeStretcher stretcher = new TimeStretcher(48_000, 2);
 * stretcher.setSpeed(1.5D);
 * // For every piece of the output
 * int missing = stretcher.getMissingFrames(output.length / 2);
 * int frames = source.read(input, missing);
 * stretcher.write(input, 0, frames);
 * int written = stretcher.read(output, 0, output.length / 2, frames < missing);
 * }</pre>
 *
 * <p>One frame has one sample for every channel, and all arrays are interleaved: left, right, left, right. The speed can change at any time. With a speed of 1, the samples stay exactly the same.</p>
 *
 * <p><b>How it works:</b> The output is a copy of the input, but its position moves away from where it should be, because it doesn't have the right speed. As soon as it's 15 milliseconds too early or too
 * late, it jumps to another position on the other side, and both positions fade into each other for a moment. The jump goes to the place that looks the most like the current one. In a voice or a tone,
 * that's a whole number of vibrations away, so nobody hears the jump. This method is known as WSOLA, and web browsers use it for their videos too.</p>
 *
 * <p>So the sound is never more than about 15 milliseconds away from where it should be. The slower the speed, the more often short sounds like drums get repeated, which makes very slow music sound a bit
 * rough. Not thread-safe.</p>
 */
public final class TimeStretcher {

    public static final double MIN_SPEED = 0.25D;
    /** Faster than that, there are so many jumps that it doesn't sound good anymore. */
    public static final double MAX_SPEED = 2.0D;

    /** How far the position can get away from where it should be. Longer jumps are rarer, and they need to be as long as one vibration of the lowest tones, which is 30 milliseconds here. */
    private static final double MAX_DRIFT_SECONDS = 0.015D;
    /** Jumps that are too short would find the current position itself as the best one, and then happen all the time. */
    private static final double MIN_JUMP_SECONDS = 0.005D;
    /** The sound behind both positions gets compared for the same time, because the rest of it never gets mixed. */
    private static final double FADE_SECONDS = 0.012D;
    /** Sample rate for the first, rough search. */
    private static final int SEARCH_RATE = 8000;
    /**
     * How much more similar a place has to be if the jump to it is the shortest possible one instead of the longest. The fewer jumps there are, the more of the sound stays completely original. That matters more
     * than a perfect match for every single one of them.
     */
    private static final double DISTANCE_BONUS = 0.35D;
    /** Average square of samples that are so quiet that their differences don't matter. */
    private static final double SILENCE = 16.0D;

    private final int channels;
    private final int maxDrift;
    private final int minJump;
    private final int searchStep;
    /** The volume of the new position for every frame of a fade. The one of the old position is the rest. */
    private final float[] fadeIn;
    private double speed = 1.0D;

    /** Input that is still needed. */
    private short[] input;
    /** Number of the first frame in the array, counted from the start of the sound. */
    private long inputStart;
    private int inputFrames;

    /** Where the next output frame should come from, in frames of the input. */
    private double time;
    /** Where it really comes from. */
    private long position;
    /** The position before the last jump. */
    private long oldPosition;
    /** How many frames are left until only the new position can be heard. */
    private int fadeLeft;
    /** How similar both positions are, 0 to 1. */
    private double similarity;

    // Only for the search, so it doesn't have to create them every time
    private float[] searchTarget = new float[0];
    private float[] searchArea = new float[0];

    public TimeStretcher(int sampleRate, int channels) {
        if ((sampleRate <= 0) || (channels <= 0)) throw new IllegalArgumentException("Invalid sample rate or number of channels: " + sampleRate + ", " + channels);
        this.channels = channels;
        this.maxDrift = toFrames(MAX_DRIFT_SECONDS, sampleRate);
        this.minJump = toFrames(MIN_JUMP_SECONDS, sampleRate);
        this.searchStep = Math.max(1, sampleRate / SEARCH_RATE);
        this.fadeIn = new float[toFrames(FADE_SECONDS, sampleRate)];
        for (int i = 0; i < this.fadeIn.length; i++) {
            double sine = Math.sin((Math.PI * (i + 0.5D)) / (2.0D * this.fadeIn.length));
            this.fadeIn[i] = (float) (sine * sine);
        }
        this.input = new short[4 * (this.maxDrift + this.fadeIn.length) * channels];
    }

    private static int toFrames(double seconds, int sampleRate) {
        return Math.max(1, (int) Math.round(seconds * sampleRate));
    }

    /**
     * @param speed {@link #MIN_SPEED} to {@link #MAX_SPEED}, 1 is normal. Other values get clamped.
     */
    public void setSpeed(double speed) {
        this.speed = Double.isNaN(speed) ? 1.0D : Math.max(MIN_SPEED, Math.min(MAX_SPEED, speed));
    }

    public double getSpeed() {
        return this.speed;
    }

    /**
     * Where the next output frame should come from, in frames of the input since the start or the last {@link #reset()}. That's how to find out which part of the input can be heard. The real position is up
     * to 15 milliseconds away from it.
     */
    public double getPosition() {
        return this.time;
    }

    /**
     * Forgets everything except for the speed, for sound that has nothing to do with the one before.
     */
    public void reset() {
        this.inputStart = 0L;
        this.inputFrames = 0;
        this.time = 0.0D;
        this.position = 0L;
        this.fadeLeft = 0;
    }

    /**
     * How many more frames have to get written so {@link #read(short[], int, int, boolean)} can return this many. It can need a bit less than that, because it only knows afterwards where it had to jump. With
     * a speed of 1, it's the exact number.
     *
     * @return 0 if there are enough already.
     */
    public int getMissingFrames(int frames) {
        long end = Math.max(this.position, (this.fadeLeft > 0) ? this.oldPosition : 0L) + frames;
        if (this.speed != 1.0D) {
            double drift = Math.max(this.maxDrift, Math.abs(this.position - this.time));
            end = (long) Math.ceil(this.time + (frames * this.speed) + drift) + (2L * this.fadeIn.length);
        }
        return (int) Math.max(0L, end - this.getInputEnd());
    }

    /**
     * Adds more input.
     *
     * @param samples Get copied, so the array can get used again.
     * @param firstFrame Where the input starts in the array, in frames.
     */
    public void write(short @NotNull [] samples, int firstFrame, int frames) {
        this.makeSpace(frames);
        System.arraycopy(samples, firstFrame * this.channels, this.input, this.inputFrames * this.channels, frames * this.channels);
        this.inputFrames += frames;
    }

    /**
     * Makes sure that this many frames fit behind the input.
     */
    private void makeSpace(int frames) {
        if (((this.inputFrames + frames) * this.channels) <= this.input.length) return;
        // Jumps can also go back
        long needed = Math.min(this.position, (this.fadeLeft > 0) ? this.oldPosition : Long.MAX_VALUE) - (3L * this.maxDrift);
        int unneeded = (int) Math.max(0L, Math.min(this.inputFrames, needed - this.inputStart));
        int left = this.inputFrames - unneeded;
        short[] target = this.input;
        if (((left + frames) * this.channels) > target.length) target = new short[Math.max((left + frames) * this.channels, target.length * 2)];
        System.arraycopy(this.input, unneeded * this.channels, target, 0, left * this.channels);
        this.input = target;
        this.inputStart += unneeded;
        this.inputFrames = left;
    }

    /**
     * Returns the next part of the output. Doesn't return more than what the input is enough for, see {@link #getMissingFrames(int)}.
     *
     * @param target Where the samples go.
     * @param firstFrame Where they start in the array, in frames.
     * @param frames How many frames should get returned.
     * @param endOfInput If there is no more input at the moment, for example because the sound is over. Then the output goes on until its end. If there is more input later, it follows without a gap.
     * @return How many frames got returned.
     */
    public int read(short @NotNull [] target, int firstFrame, int frames, boolean endOfInput) {
        int done = 0;
        while (done < frames) {
            if ((this.fadeLeft == 0) && (this.getFramesUntilJump() <= 0L) && !this.jump(endOfInput)) break;
            int count = (int) Math.min(frames - done, (this.fadeLeft > 0) ? this.fadeLeft : this.getFramesUntilJump());
            long last = Math.max(this.position, (this.fadeLeft > 0) ? this.oldPosition : 0L);
            if (endOfInput) {
                count = (int) Math.min(count, Math.ceil((this.getInputEnd() - this.time) / this.speed));
                if (count > 0) this.requireInput(last + count, true);
            } else {
                count = (int) Math.min(count, this.getInputEnd() - last);
            }
            if (count <= 0) break;
            int offset = (firstFrame + done) * this.channels;
            if (this.fadeLeft > 0) {
                this.fade(target, offset, count);
            } else {
                System.arraycopy(this.input, this.getIndex(this.position), target, offset, count * this.channels);
            }
            this.position += count;
            this.time += count * this.speed;
            done += count;
        }
        return done;
    }

    private long getInputEnd() {
        return this.inputStart + this.inputFrames;
    }

    private int getIndex(long frame) {
        return (int) (frame - this.inputStart) * this.channels;
    }

    /**
     * @param endOfInput If silence can replace what is missing.
     * @return If the input is there up to this frame.
     */
    private boolean requireInput(long end, boolean endOfInput) {
        int missing = (int) Math.max(0L, end - this.getInputEnd());
        if ((missing == 0) || !endOfInput) return missing == 0;
        this.makeSpace(missing);
        // Doesn't count as input, so real input can still replace it
        Arrays.fill(this.input, this.inputFrames * this.channels, (this.inputFrames + missing) * this.channels, (short) 0);
        return true;
    }

    private long getFramesUntilJump() {
        if (this.speed == 1.0D) return Long.MAX_VALUE;
        double drift = this.position - this.time;
        double left = (this.speed > 1.0D) ? (this.maxDrift + drift) : (this.maxDrift - drift);
        return (long) Math.ceil(left / Math.abs(this.speed - 1.0D));
    }

    /**
     * Goes to a position on the other side of where the output should be, and starts to fade to it.
     *
     * @return False if there isn't enough input for that.
     */
    private boolean jump(boolean endOfInput) {
        boolean forward = this.speed > 1.0D;
        int max = (int) (this.maxDrift + Math.abs(this.position - this.time));
        // At the very start, there isn't enough sound to go back to
        if (!forward) max = (int) Math.min(max, this.position - this.inputStart);
        // While both positions fade into each other, the position moves away again
        int min = Math.min(max, Math.max(this.minJump, (int) Math.ceil(this.fadeIn.length * Math.abs(this.speed - 1.0D))));
        if (!this.requireInput(this.position + (forward ? max : 0) + this.fadeIn.length + this.searchStep, endOfInput)) return false;
        this.oldPosition = this.position;
        this.position = this.findSimilarPosition(this.position + (forward ? min : -max), max - min, forward);
        this.fadeLeft = this.fadeIn.length;
        return true;
    }

    /**
     * Finds the place that looks the most like the current position, by comparing all channels together, so they all jump by the same time. The first search only uses the lower tones, which have most of the
     * energy, and looks at every few frames. The second one finds the exact frame.
     *
     * @param first The first frame that can be the result.
     * @param range How many frames behind it can be the result too.
     * @param forward If the last one of them is the longest jump, and not the first one.
     */
    private long findSimilarPosition(long first, int range, boolean forward) {
        int length = Math.max(1, this.fadeIn.length / this.searchStep);
        int candidates = (range / this.searchStep) + 1;
        this.searchTarget = this.reduce(this.position, length, this.searchTarget);
        this.searchArea = this.reduce(first, (candidates + length) - 1, this.searchArea);
        int size = length * this.channels;
        // Reducing the rate adds up some samples, so everything is larger
        double silence = SILENCE * this.searchStep * this.searchStep * size;
        double targetEnergy = silence;
        double energy = silence;
        for (int i = 0; i < size; i++) {
            targetEnergy += this.searchTarget[i] * (double) this.searchTarget[i];
            energy += this.searchArea[i] * (double) this.searchArea[i];
        }
        int best = 0;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < candidates; i++) {
            int offset = i * this.channels;
            float product = 0.0F;
            for (int j = 0; j < size; j++) product += this.searchTarget[j] * this.searchArea[offset + j];
            double distance = (candidates > 1) ? (i / (candidates - 1.0D)) : 0.0D;
            double score = ((product + silence) / Math.sqrt(targetEnergy * energy)) + (DISTANCE_BONUS * (forward ? distance : (1.0D - distance)));
            if (score > bestScore) {
                best = i;
                bestScore = score;
            }
            if ((i + 1) == candidates) break;
            for (int j = 0; j < this.channels; j++) {
                float added = this.searchArea[offset + size + j];
                float removed = this.searchArea[offset + j];
                energy += (added * (double) added) - (removed * (double) removed);
            }
        }
        long center = first + ((long) best * this.searchStep);
        long result = center;
        this.similarity = Double.NEGATIVE_INFINITY;
        for (long i = Math.max(first, center - this.searchStep); i <= Math.min(first + range, center + this.searchStep); i++) {
            double candidate = this.compare(i);
            if (candidate <= this.similarity) continue;
            this.similarity = candidate;
            result = i;
        }
        this.similarity = Math.max(0.0D, Math.min(1.0D, this.similarity));
        return result;
    }

    /**
     * Adds up every few frames, which is a simple way to reduce the sample rate and to remove the high tones.
     */
    private float @NotNull [] reduce(long first, int frames, float @NotNull [] target) {
        int size = frames * this.channels;
        if (target.length < size) target = new float[size];
        int index = this.getIndex(first);
        for (int i = 0; i < size; i += this.channels) {
            for (int channel = 0; channel < this.channels; channel++) {
                int sum = 0;
                for (int j = 0; j < this.searchStep; j++) sum += this.input[index + channel + (j * this.channels)];
                target[i + channel] = sum;
            }
            index += this.searchStep * this.channels;
        }
        return target;
    }

    /**
     * @return How similar the sound at this frame is to the one at the current position: 1 if it's the same, 0 if they have nothing in common, and -1 if it's upside down.
     */
    private double compare(long frame) {
        int a = this.getIndex(this.position);
        int b = this.getIndex(frame);
        int size = this.fadeIn.length * this.channels;
        long product = 0L;
        long energyA = 0L;
        long energyB = 0L;
        for (int i = 0; i < size; i++) {
            int sampleA = this.input[a + i];
            int sampleB = this.input[b + i];
            product += (long) sampleA * sampleB;
            energyA += (long) sampleA * sampleA;
            energyB += (long) sampleB * sampleB;
        }
        double silence = SILENCE * size;
        return (product + silence) / Math.sqrt((energyA + silence) * (energyB + silence));
    }

    private void fade(short @NotNull [] target, int offset, int frames) {
        int oldIndex = this.getIndex(this.oldPosition);
        int newIndex = this.getIndex(this.position);
        for (int i = 0; i < frames; i++) {
            float newVolume = this.fadeIn[(this.fadeIn.length - this.fadeLeft) + i];
            float oldVolume = 1.0F - newVolume;
            // Two different sounds, like noise, are quieter together than one of them alone. The same sound twice isn't
            float correction = (float) (1.0D / Math.sqrt((oldVolume * oldVolume) + (newVolume * newVolume) + (2.0D * oldVolume * newVolume * this.similarity)));
            for (int channel = 0; channel < this.channels; channel++) {
                float sample = ((this.input[oldIndex++] * oldVolume) + (this.input[newIndex++] * newVolume)) * correction;
                target[offset++] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(sample)));
            }
        }
        this.oldPosition += frames;
        this.fadeLeft -= frames;
    }

}
