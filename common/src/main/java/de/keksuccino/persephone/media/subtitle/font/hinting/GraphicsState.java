package de.keksuccino.persephone.media.subtitle.font.hinting;

/**
 * The settings that instructions change and use, with the names and default values of the specification. Vectors have a length of 1 and 14 bits behind the point.
 */
final class GraphicsState {

    /** Distances get measured along this vector. */
    int projectionX = FixedMath.ONE_14;
    int projectionY;
    /** The same for the original positions of points. */
    int dualProjectionX = FixedMath.ONE_14;
    int dualProjectionY;
    /** Points get moved along this vector. */
    int freedomX = FixedMath.ONE_14;
    int freedomY;
    int referencePoint0;
    int referencePoint1;
    int referencePoint2;
    /** Numbers of the zones: 0 is the twilight zone and 1 is the glyph. */
    int zonePointer0 = 1;
    int zonePointer1 = 1;
    int zonePointer2 = 1;
    int loop = 1;
    int minimumDistance = 64;
    /** 17/16 pixels. */
    int controlValueCutIn = 68;
    int singleWidthCutIn;
    int singleWidthValue;
    boolean autoFlip = true;
    int deltaBase = 9;
    int deltaShift = 3;
    /** Bit 0 turns off the programs of the glyphs, bit 1 makes them start with the default settings. */
    int instructionControl;
    /** Rounding goes to multiples of the period plus the phase. A period of 0 turns it off. */
    int roundPeriod = 64;
    int roundPhase;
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
