package de.keksuccino.persephone.media.subtitle.pgs;

import java.util.Arrays;

/**
 * Scales one direction of an image: tells for every pixel of the target which pixels of the source it consists of, and how much of each. The filter is the cubic one of Catmull and Rom, which keeps text sharp. For smaller images, it
 * gets wider, so every pixel of the source counts and thin lines don't flicker.<br><br>
 *
 * The source is a part of a larger frame. Everything around it in the frame is transparent, but behind the edges of the frame, its last pixels go on, so images that fill it have no soft edges there.
 */
final class FilterAxis {

    /** The weights are whole numbers with this many bits behind the point. All weights of a pixel together are {@code 1 << WEIGHT_BITS} if nothing around it is transparent. */
    static final int WEIGHT_BITS = 14;
    /** How far the filter reaches, in pixels of the smaller image. */
    private static final double RADIUS = 2.0;

    /** Number of target pixels. */
    int size;
    /** Source pixels per target pixel. All of them exist. */
    int taps;
    /** The first source pixel of every target pixel. Never gets smaller from one to the next. */
    int[] starts = new int[0];
    /** The weights of the first target pixel, then the ones of the next. */
    int[] weights = new int[0];
    private double[] exactWeights = new double[8];

    /**
     * Returns the first pixel on the canvas that shows something of a source. The filter makes a source a bit larger than it is. But only the inner half of the filter counts here, because its outer half
     * has negative weights. A pixel that only gets those stays transparent.
     *
     * @param offset Where the frame starts on the canvas.
     * @param scale How many pixels of the canvas one pixel of the frame is large.
     * @param start Where the source starts in the frame.
     */
    static int getTargetStart(int offset, double scale, int start) {
        return offset + (int) Math.floor((start - getStretch(scale) + 0.5) * scale - 0.5) + 1;
    }

    /**
     * Returns the pixel behind the last one on the canvas that shows something of a source, see {@link #getTargetStart}.
     *
     * @param end Where the source ends in the frame.
     */
    static int getTargetEnd(int offset, double scale, int end) {
        return offset + (int) Math.ceil((end - 0.5 + getStretch(scale)) * scale - 0.5);
    }

    /**
     * By which factor the filter gets wider, so that every pixel of the source counts. That's only needed if the image gets smaller, otherwise it's 1.
     */
    private static double getStretch(double scale) {
        return Math.max(1.0, 1.0 / scale);
    }

    /**
     * Calculates the weights.
     *
     * @param offset Where the frame starts on the canvas.
     * @param targetStart First pixel of the target on the canvas.
     * @param sourceStart First pixel of the source in the frame.
     */
    void set(int offset, double scale, int frameSize, int targetStart, int targetEnd, int sourceStart, int sourceEnd) {
        double stretch = getStretch(scale);
        int reach = (int) Math.ceil(RADIUS * stretch) * 2;
        int sourceSize = sourceEnd - sourceStart;
        this.size = targetEnd - targetStart;
        this.taps = Math.min(reach, sourceSize);
        if (this.starts.length < this.size) this.starts = new int[this.size];
        if (this.weights.length < this.size * this.taps) this.weights = new int[this.size * this.taps];
        Arrays.fill(this.weights, 0, this.size * this.taps, 0);
        if (this.exactWeights.length < reach) this.exactWeights = new double[reach];
        for (int i = 0; i < this.size; i++) {
            // Position of the center of the target pixel, where whole numbers are the centers of source pixels
            double center = (targetStart + i + 0.5 - offset) / scale - 0.5;
            int first = (int) Math.floor(center) + 1 - reach / 2;
            double sum = 0.0;
            for (int tap = 0; tap < reach; tap++) {
                double weight = getWeight(Math.abs(first + tap - center) / stretch);
                this.exactWeights[tap] = weight;
                sum += weight;
            }
            int start = Math.max(0, Math.min(sourceSize - this.taps, first - sourceStart));
            this.starts[i] = start;
            // Rounds the sums instead of the weights, so the errors don't add up
            double exact = 0.0;
            int rounded = 0;
            for (int tap = 0; tap < reach; tap++) {
                exact += this.exactWeights[tap];
                int next = (int) Math.round(exact / sum * (1 << WEIGHT_BITS));
                int source = Math.max(0, Math.min(frameSize - 1, first + tap)) - sourceStart;
                if (source >= 0 && source < sourceSize) this.weights[i * this.taps + source - start] += next - rounded;
                rounded = next;
            }
        }
    }

    /**
     * The filter at a distance from its center.
     */
    private static double getWeight(double x) {
        if (x < 1.0) return (1.5 * x - 2.5) * x * x + 1.0;
        if (x < RADIUS) return ((-0.5 * x + 2.5) * x - 4.0) * x + 2.0;
        return 0.0;
    }

}
