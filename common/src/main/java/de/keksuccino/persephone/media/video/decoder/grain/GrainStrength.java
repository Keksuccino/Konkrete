package de.keksuccino.persephone.media.video.decoder.grain;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * How strong the noise of a pixel is, depending on a value from 0 to the largest pixel value (sections 7.18.3.4 and 7.18.3.5 of the specification, scaling lookup). The parameters have some points, and
 * there are straight lines between them.<br><br>
 *
 * Looking up the strengths in a table makes adding the grain about a third slower, because processors can only do that one by one. But in most videos, the function is a single straight line, and then a
 * multiplication gives the same numbers for many pixels at once, see {@link #straight}.
 */
final class GrainStrength {

    /** The strength for every value of a pixel, from 0 to 255. */
    final int[] table;
    /**
     * The strengths for every pair of pixels, for 8-bit video whose strengths aren't {@link #straight}. The lower 8 bits of the index and of the entry belong to the first pixel. Looking up two pixels at once is a lot faster,
     * and only a small part of the table is really needed, because neighboring pixels are similar. NULL if no picture needed it so far.
     */
    char @Nullable [] pairs;
    /** If {@code (((value + rounding) >> extraBits) * slope + start) >> 16} gives exactly the same strength as the table for every value. */
    boolean straight;
    /** How many bits pixels have more than the 8 that the points are made for. */
    final int extraBits;
    int rounding;
    int slope;
    int start;
    /** The strengths for all values with 8 bits. The last one is there twice. */
    private int[] points = new int[257];
    private int[] lastPoints = new int[257];

    GrainStrength(int bitDepth) {
        this.table = new int[1 << bitDepth];
        this.extraBits = bitDepth - 8;
        // Nothing is prepared yet, and no strength is negative
        this.points[0] = -1;
    }

    /**
     * Prepares everything for the function of a picture. Most pictures have the same one as the picture before, then there is nothing to do.
     *
     * @param count Number of points. Without points, all strengths are 0.
     * @param values The values of the points, with 8 bits and in ascending order.
     * @param strengths The strengths of the points.
     */
    void prepare(int count, int @NotNull [] values, int @NotNull [] strengths) {
        int[] lastPoints = this.points;
        this.points = this.lastPoints;
        this.lastPoints = lastPoints;
        this.fillPoints(count, values, strengths);
        if (Arrays.equals(this.points, lastPoints)) return;
        int extraBits = this.extraBits;
        int fractions = (1 << extraBits) - 1;
        int half = (1 << extraBits) >> 1;
        for (int value = 0; value < this.table.length; value++) {
            int left = this.points[value >> extraBits];
            int right = this.points[(value >> extraBits) + 1];
            this.table[value] = left + ((((right - left) * (value & fractions)) + half) >> extraBits);
        }
        this.slope = (count > 1) ? getSlope(values, strengths, 0) : 0;
        this.start = (count > 0) ? ((strengths[0] << 16) - (values[0] * this.slope) + 32768) : 0;
        // Values in the middle between two steps go up. On a falling line, that's the step to the left
        this.rounding = (this.slope < 0) ? Math.max(0, half - 1) : half;
        this.straight = this.isStraight();
        if (!this.straight && (extraBits == 0)) this.fillPairs();
    }

    /**
     * Scaling lookup initialization process: straight lines between the points, and the values of the first and the last point outside of them.
     */
    private void fillPoints(int count, int[] values, int[] strengths) {
        int[] points = this.points;
        if (count == 0) {
            Arrays.fill(points, 0);
            return;
        }
        Arrays.fill(points, 0, values[0], strengths[0]);
        for (int i = 0; i < count - 1; i++) {
            int slope = getSlope(values, strengths, i);
            for (int x = 0; x < values[i + 1] - values[i]; x++) points[values[i] + x] = strengths[i] + (((x * slope) + 32768) >> 16);
        }
        Arrays.fill(points, values[count - 1], points.length, strengths[count - 1]);
    }

    private void fillPairs() {
        if (this.pairs == null) this.pairs = new char[1 << 16];
        for (int second = 0; second < 256; second++) {
            int upper = this.table[second] << 8;
            for (int first = 0; first < 256; first++) this.pairs[(second << 8) | first] = (char) (upper | this.table[first]);
        }
    }

    /**
     * How much the strength changes from one 8-bit value to the next one between two points, with 16 bits behind the point.
     */
    private static int getSlope(int[] values, int[] strengths, int point) {
        int distance = values[point + 1] - values[point];
        return (strengths[point + 1] - strengths[point]) * ((65536 + (distance >> 1)) / distance);
    }

    /**
     * Just tries all values. Most functions with more than two points aren't a line. And with more than 8 bits, the formula rounds the largest values up to 256, where the table stays at the strength of 255,
     * so it's wrong for lines that go up or down by 128 or more.
     */
    private boolean isStraight() {
        for (int value = 0; value < this.table.length; value++) {
            if (this.table[value] != ((((value + this.rounding) >> this.extraBits) * this.slope) + this.start) >> 16) return false;
        }
        return true;
    }

}
