package de.keksuccino.persephone.media.video.ac3;

/**
 * The noise for bins without a mantissa (section 6.3.4 of the specification). The encoder only knows that something quiet was there, and silence would sound worse than noise with the same level. Any
 * simple random numbers are good enough.
 */
final class NoiseGenerator {

    /** Turns the whole range of an int into -0.707 to 0.707, which the specification recommends. */
    private static final float SCALE = (float) (Math.sqrt(0.5D) / (1L << 31));

    private int state;

    /**
     * Every frame starts with an own number. So it always sounds the same, no matter which frames got decoded before it.
     */
    void start(int seed) {
        this.state = seed;
    }

    /**
     * Returns the next value from -0.707 to 0.707.
     */
    float next() {
        // A linear congruential generator, with the constants from "Numerical Recipes"
        this.state = (this.state * 1664525) + 1013904223;
        return this.state * SCALE;
    }

}
