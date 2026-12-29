package de.keksuccino.persephone.media.subtitle.raster;

/**
 * The numbers that a gaussian blur needs for one direction.<br><br>
 *
 * A strong blur doesn't have to look at hundreds of pixels. The image gets scaled down by half a few times, blurred with a small filter, and scaled up again. Scaling down uses the weights 1, 5, 10, 10, 5, 1, and scaling up is the exact
 * opposite of it. That's a blur too, so the small filter in the middle has to be calculated in a way that all steps together are as close to the gaussian function as possible.
 */
final class BlurKernel {

    /** The most pixels that the filter can have at each side of its center. */
    static final int MAX_RADIUS = 5;
    /** The largest variances for a filter with two, three, and so on, pixels at each side. With them, the result differs from the exact one by about one of 255 steps at most. */
    private static final double[] MAX_VARIANCES = {0.7, 1.6, 2.8, 4.5};
    /** Enough for deviations of a few thousand pixels. */
    private static final int MAX_LEVEL = 10;
    private static final double MAX_VARIANCE = 1.0E7;
    /** What scaling down and up does together, seen from the small image: the center and three pixels at each side. The weights depend on the level, as polynomials of 1 / 4^level. The constant part comes first. */
    private static final double[][] SCALING = {{5204.0, 2520.0, 1092.0, 3280.0}, {2943.0, -210.0, -273.0, -2460.0}, {486.0, -924.0, -546.0, 984.0}, {17.0, -126.0, 273.0, -164.0}};
    private static final double SCALING_SUM = 12096.0;

    /** Farther away than this many standard deviations, a blurred edge has less than one of 255 steps left. */
    private static final double VISIBLE_DEVIATIONS = 3.4;

    /** How often the image gets scaled down by half. */
    int level;
    int radius;
    /** The weights of the center and of the pixels at each side. All of them together are 65536. */
    final int[] weights = new int[MAX_RADIUS + 1];
    /** The square of the standard deviation in pixels. */
    private double variance = -1.0;

    /**
     * Calculates everything for a blur. This costs nothing if the last blur was the same.
     *
     * @param variance The square of the standard deviation in pixels.
     */
    void set(double variance) {
        if (variance == this.variance) return;
        this.setSize(variance);
        double[] sides = new double[MAX_RADIUS + 1];
        if (variance < 0.5) {
            // The function is so narrow that its values at the centers of the pixels say nothing. This keeps the variance instead.
            sides[2] = 0.085 * variance * variance * variance;
            sides[1] = (0.5 * variance) - (4.0 * sides[2]);
        } else {
            this.solve(Math.min(variance, MAX_VARIANCE) * Math.pow(0.25, this.level), sides);
        }
        int sum = 0;
        for (int i = 1; i <= MAX_RADIUS; i++) {
            this.weights[i] = (int) ((65536.0 * Math.max(0.0, sides[i])) + 0.5);
            sum += this.weights[i];
        }
        this.weights[0] = 65536 - (2 * sum);
    }

    /**
     * Only calculates what {@link #getPadding()} and the other methods for sizes need, without the weights. Never filter anything with the kernel after this: the weights are the ones of an older blur
     * or missing, and {@link #set(double)} with the same variance doesn't calculate them either, because it thinks that they are there.
     *
     * @param variance The square of the standard deviation in pixels.
     */
    void setSize(double variance) {
        this.variance = variance;
        this.level = 0;
        this.radius = 2;
        while ((this.radius < MAX_RADIUS) && (variance > MAX_VARIANCES[this.radius - 2])) this.radius++;
        // Every level divides the variance by 4, so from here on it stays in a range where 4 pixels are enough
        for (double rest = variance; (rest > MAX_VARIANCES[MAX_RADIUS - 2]) && (this.level < MAX_LEVEL); rest /= 4.0) {
            this.level++;
            this.radius = 4;
        }
    }

    /**
     * How many pixels the calculated image is larger at its left or top side.
     */
    private int getFullPadding() {
        return ((this.radius + 4) << this.level) - 4;
    }

    /**
     * How many pixels the calculated image has in this direction. This is what comes out after scaling the size down with {@code (size + 5) / 2}, filtering it, and scaling it up with {@code 2 * size + 4}.
     */
    private int getFullSize(int size) {
        return ((size + ((((2 * this.radius) + 9) << this.level) - 5)) & -(1 << this.level)) - 4;
    }

    /**
     * How many of the calculated pixels aren't needed at the left or top side, because nothing is visible there. Scaling up makes two pixels at once, so it's always even.
     */
    int getCut() {
        return (this.level == 0) ? 0 : (Math.max(0, this.getFullPadding() - (int) Math.ceil(VISIBLE_DEVIATIONS * Math.sqrt(this.variance))) & ~1);
    }

    /**
     * How many pixels the blurred image is larger at its left or top side.
     */
    int getPadding() {
        return this.getFullPadding() - this.getCut();
    }

    /**
     * How many pixels the blurred image has in this direction.
     */
    int getBlurredSize(int size) {
        if (this.level == 0) return this.getFullSize(size);
        return Math.min(this.getFullSize(size) - this.getCut(), (size + (2 * this.getPadding()) + 1) & ~1);
    }

    /**
     * The most rows or columns that the image has between two steps. The original and the finished image don't count, except if nothing gets scaled.
     */
    int getMaxRows(int size) {
        if (this.level == 0) return this.getFullSize(size);
        return Math.max((size + 5) >> 1, (this.getFullSize(size) - 4) >> 1);
    }

    /**
     * Finds the weights where the filter together with the scaling has the smallest difference to the gaussian function, with the method of least squares. The center isn't one of the unknown weights, because the sum of all of them is 1.
     *
     * @param variance The variance in the small image.
     */
    private void solve(double variance, double[] sides) {
        int count = this.radius;
        double[] scaling = new double[4];
        double scale = Math.pow(0.25, this.level);
        for (int i = 0; i < 4; i++) scaling[i] = (((((SCALING[i][3] * scale) + SCALING[i][2]) * scale) + SCALING[i][1]) * scale + SCALING[i][0]) / SCALING_SUM;
        // How similar the scaling is to itself and to the gaussian function when one of them gets moved by a number of pixels
        double[] own = new double[(2 * count) + 1];
        double[] wanted = new double[count + 1];
        for (int distance = 0; distance < own.length; distance++) {
            for (int i = -3; i <= 3; i++) {
                int other = Math.abs(distance - i);
                if (other <= 3) own[distance] += scaling[Math.abs(i)] * scaling[other];
                if (distance <= count) wanted[distance] += scaling[Math.abs(i)] * Math.exp((other * other) / (-2.0 * variance)) / Math.sqrt(2.0 * Math.PI * variance);
            }
        }
        double[][] equations = new double[count][count + 1];
        for (int i = 0; i < count; i++) {
            for (int j = 0; j < count; j++) equations[i][j] = own[i + j + 2] + own[Math.abs(i - j)] + (2.0 * (own[0] - own[i + 1] - own[j + 1]));
            equations[i][count] = own[0] - own[i + 1] - wanted[0] + wanted[i + 1];
        }
        // The matrix is symmetric and positive, so eliminating the unknown weights one after another always works
        for (int i = 0; i < count; i++) {
            for (int row = 0; row < count; row++) {
                if (row == i) continue;
                double factor = equations[row][i] / equations[i][i];
                for (int j = i; j <= count; j++) equations[row][j] -= equations[i][j] * factor;
            }
        }
        for (int i = 0; i < count; i++) sides[i + 1] = equations[i][count] / equations[i][i];
    }

}
