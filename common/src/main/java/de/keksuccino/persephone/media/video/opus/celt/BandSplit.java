package de.keksuccino.persephone.media.video.opus.celt;

import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * The angle between the two parts of a vector that is too large for a single codebook (RFC 6716, section 4.3.4.4), or between the mid and the side channel. Its cosine and sine are the lengths of both
 * parts. The angle also decides how many bits they get, so everything that leads to that uses integers.<br><br>
 *
 * The text of the specification only explains the idea of the splits. The number of steps, the probabilities of the angles and the way to split the bits are only in its code, but they are part of the format too.
 */
final class BandSplit {

    /** The right angle, so all of the energy is in the second part. */
    static final int RIGHT_ANGLE = 16384;
    private static final int BIT = Bands.BIT_FRACTIONS;
    /** 1 as a cosine. */
    private static final float COSINE_ONE = 32768.0F;
    private static final int MAX_RESOLUTION_BITS = 8;
    /** 16384 multiplied with 2 to the power of 0, 1/8, 2/8... */
    private static final int[] EIGHTH_POWERS = new int[BIT];

    static {
        for (int i = 0; i < EIGHTH_POWERS.length; i++) EIGHTH_POWERS[i] = (int) (16384.0D * Math.pow(2.0D, i / (double) BIT));
    }

    /** 0 to {@link #RIGHT_ANGLE}. */
    int angle;
    /** How many bits (in eighths) the angle needed. */
    int cost;
    float firstGain;
    float secondGain;
    /** How many more bits (in eighths) the second part needs than the first one. */
    int bitDifference;
    /** The side channel is negated. That's only possible without an angle. */
    boolean inverted;

    /**
     * @param size Length of one part.
     * @param bits Available bits (in eighths) for both parts and the angle.
     * @param freeBits The same for everything that is left in the frame.
     * @param uniform All angles have the same probability, because the parts are different points in time.
     * @param stereo The parts are the mid and the side channel.
     * @param intensity The band only has one shape for both channels.
     * @param bandLogarithm {@link Bands#logarithm(long)} of the bins in the band, for the current split level.
     */
    void read(@NotNull RangeDecoder range, int size, int bits, int freeBits, boolean uniform, boolean stereo, boolean intensity, int bandLogarithm) {
        int steps = intensity ? 1 : getSteps(size, bits, bandLogarithm, stereo);
        int usedBefore = range.getUsedBitFractions();
        this.inverted = false;
        int angle = 0;
        if (steps > 1) {
            int step;
            if (stereo && (size > 2)) {
                step = readStep(range, steps);
            } else if (stereo || uniform) {
                step = range.readUniform(steps + 1);
            } else {
                step = readTriangular(range, steps);
            }
            angle = (step * RIGHT_ANGLE) / steps;
        } else if (stereo && (bits > (2 * BIT)) && (freeBits > (2 * BIT))) {
            this.inverted = range.readFlag(2);
        }
        this.cost = range.getUsedBitFractions() - usedBefore;
        this.angle = angle;
        if (angle == 0) {
            this.firstGain = 32767.0F / COSINE_ONE;
            this.secondGain = 0.0F;
            this.bitDifference = -RIGHT_ANGLE;
        } else if (angle == RIGHT_ANGLE) {
            this.firstGain = 0.0F;
            this.secondGain = 32767.0F / COSINE_ONE;
            this.bitDifference = RIGHT_ANGLE;
        } else {
            int cos = getCosine(angle);
            int sin = getCosine(RIGHT_ANGLE - angle);
            this.firstGain = cos / COSINE_ONE;
            this.secondGain = sin / COSINE_ONE;
            // This minimizes the squared error of both parts together
            this.bitDifference = multiply((size - 1) << 7, getTangentLogarithm(sin, cos));
        }
    }

    /**
     * How many steps the right angle gets divided into. It's always 1 or an even number.
     */
    private static int getSteps(int size, int bits, int bandLogarithm, boolean stereo) {
        boolean twoPhases = stereo && (size == 2);
        int offset = (bandLogarithm >> 1) - (twoPhases ? 16 : 4);
        int dimensions = (2 * size) - (twoPhases ? 2 : 1);
        int resolution = (bits + (dimensions * offset)) / dimensions;
        // Enough bits for at least one pulse have to stay
        resolution = Math.min(Math.min(resolution, bits - bandLogarithm - (4 * BIT)), MAX_RESOLUTION_BITS * BIT);
        if (resolution < (BIT / 2)) return 1;
        int steps = EIGHTH_POWERS[resolution % BIT] >> (14 - (resolution / BIT));
        return ((steps + 1) >> 1) << 1;
    }

    /**
     * The distribution for stereo: angles up to 45 degrees have the triple probability.
     */
    private static int readStep(@NotNull RangeDecoder range, int steps) {
        int likely = (steps / 2) + 1;
        int total = (3 * likely) + (steps / 2);
        int code = range.readFrequency(total);
        int step;
        if (code < (3 * likely)) {
            step = code / 3;
            range.skip(3 * step, (3 * step) + 3, total);
        } else {
            step = code - (2 * likely);
            range.skip(code, code + 1, total);
        }
        return step;
    }

    /**
     * The distribution for two parts of the same block: a triangle with its highest probability at 45 degrees.
     */
    private static int readTriangular(@NotNull RangeDecoder range, int steps) {
        int half = steps >> 1;
        int total = (half + 1) * (half + 1);
        int code = range.readFrequency(total);
        int step;
        int low;
        int frequency;
        if (code < ((half * (half + 1)) >> 1)) {
            step = ((int) Math.sqrt((8 * code) + 1) - 1) >> 1;
            frequency = step + 1;
            low = (step * (step + 1)) >> 1;
        } else {
            step = ((2 * (steps + 1)) - (int) Math.sqrt((8 * (total - code - 1)) + 1)) >> 1;
            frequency = steps + 1 - step;
            low = total - ((frequency * (frequency + 1)) >> 1);
        }
        range.skip(low, low + frequency, total);
        return step;
    }

    /**
     * The cosine of an angle between 0 and {@link #RIGHT_ANGLE}, multiplied with 32768. It has to be calculated exactly like this.
     */
    private static int getCosine(int angle) {
        int square = ((angle * angle) + 4096) >> 13;
        return 1 + (32767 - square) + multiply(square, -7651 + multiply(square, 8277 + multiply(-626, square)));
    }

    /**
     * The logarithm to the base of 2 of a tangent, multiplied with 2048. It has to be calculated exactly like this.
     */
    private static int getTangentLogarithm(int sin, int cos) {
        int sinBits = 32 - Integer.numberOfLeadingZeros(sin);
        int cosBits = 32 - Integer.numberOfLeadingZeros(cos);
        int sinMantissa = sin << (15 - sinBits);
        int cosMantissa = cos << (15 - cosBits);
        int sinPart = multiply(sinMantissa, multiply(sinMantissa, -2597) + 7932);
        int cosPart = multiply(cosMantissa, multiply(cosMantissa, -2597) + 7932);
        return ((sinBits - cosBits) * 2048) + sinPart - cosPart;
    }

    /**
     * Multiplies two numbers with 15 fractional bits.
     */
    private static int multiply(int first, int second) {
        return ((first * second) + 16384) >> 15;
    }

}
