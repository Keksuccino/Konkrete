package de.keksuccino.persephone.media.subtitle.font.hinting;

/**
 * The settings that instructions change and use, with the names and default values of the specification. Vectors have a length of 1 and 14 bits behind the point.
 */
final class GraphicsState {

    /** Distances get measured along this vector. */
    int projectionX = FixedMath.ONE_14;
    int projectionY;
    /** The projection vector for positions before running any instructions. Only the instruction SDPVTL makes it different from the normal one. */
    int dualProjectionX = FixedMath.ONE_14;
    int dualProjectionY;
    /** Points get moved along this vector. */
    int freedomX = FixedMath.ONE_14;
    int freedomY;
    /** The point that most instructions place other points relative to (rp0). It's an index in the zone of zone pointer 0. */
    int referencePoint0;
    /** The first of two points that others get placed between (rp1). Instructions can also move points as far as this one got moved. It's an index in the zone of zone pointer 0. */
    int referencePoint1;
    /** The second of two points that others get placed between (rp2). Instructions can also move points as far as this one got moved. It's an index in the zone of zone pointer 1. */
    int referencePoint2;
    /** Which zone the points of an instruction are in: 0 is the twilight zone and 1 is the glyph. {@link PointInstructions} tells for every instruction which of the three zone pointers counts. */
    int zonePointer0 = 1;
    int zonePointer1 = 1;
    int zonePointer2 = 1;
    /** How many points the next instruction moves, if it's one that can move several. It's 1 again after that. */
    int loop = 1;
    /** The smallest distance between a point and its reference point, for the instructions MDRP and MIRP if they ask for it. */
    int minimumDistance = 64;
    /** If a control value differs from the real distance by more than this, the real distance gets used. 17/16 pixels by default. */
    int controlValueCutIn = 68;
    /** Distances that differ from {@link #singleWidthValue} by less than this get replaced by it. 0 turns that off. */
    int singleWidthCutIn;
    /** A length that all distances with nearly the same size get, see {@link #singleWidthCutIn}. */
    int singleWidthValue;
    /** If a control value gets the sign of the original distance, so the same one works in both directions. */
    boolean autoFlip = true;
    /** The first size in pixels per em that exceptions for single sizes (the instructions DELTAP and DELTAC) can be for. */
    int deltaBase = 9;
    /** How large the steps of the exceptions for single sizes are: {@code 1 / 2^deltaShift} pixels. */
    int deltaShift = 3;
    /** Bit 0 turns off the programs of the glyphs, bit 1 makes them start with the default settings. */
    int instructionControl;
    /** Rounding goes to multiples of the period plus the phase. A period of 0 turns it off. */
    int roundPeriod = 64;
    int roundPhase;
    /** Gets added to a distance before it gets rounded down. For whole pixels, 32 means rounding to the nearest one, 0 means down, and 63 means up. */
    int roundThreshold = 32;

    /**
     * Takes the settings that stay the same from the program of the font to the programs of the glyphs. All others start with their defaults.
     */
    void copyLastingSettings(GraphicsState other) {
        this.minimumDistance = other.minimumDistance;
        this.controlValueCutIn = other.controlValueCutIn;
        this.singleWidthCutIn = other.singleWidthCutIn;
        this.singleWidthValue = other.singleWidthValue;
        this.autoFlip = other.autoFlip;
        this.deltaBase = other.deltaBase;
        this.deltaShift = other.deltaShift;
        this.instructionControl = other.instructionControl;
    }

    void setRounding(int period, int phase, int threshold) {
        this.roundPeriod = period;
        this.roundPhase = phase;
        this.roundThreshold = threshold;
    }

    /**
     * Sets the rounding from the packed number of the instructions <code>SROUND</code> and <code>S45ROUND</code>.
     *
     * @param gridPeriod Length of a pixel in the current direction, with 14 bits behind the point.
     */
    void setPackedRounding(int packed, int gridPeriod) {
        int period = switch (packed >> 6 & 3) {
            case 0 -> gridPeriod / 2;
            case 2 -> gridPeriod * 2;
            default -> gridPeriod;
        };
        int phase = period * (packed >> 4 & 3) / 4;
        int threshold = packed & 15;
        // From 14 to 6 bits behind the point
        this.setRounding(period >> 8, phase >> 8, (threshold == 0) ? (period - 1) >> 8 : (threshold - 4) * period / 8 >> 8);
    }

    /**
     * Rounds a distance. It never changes its sign by that.
     */
    int round(int distance) {
        int period = this.roundPeriod;
        if (period == 0) return distance;
        int absolute = Math.abs(distance);
        int rounded = Math.floorDiv(absolute - this.roundPhase + this.roundThreshold, period) * period + this.roundPhase;
        if (rounded < 0) rounded = this.roundPhase;
        return (distance >= 0) ? rounded : -rounded;
    }

}
