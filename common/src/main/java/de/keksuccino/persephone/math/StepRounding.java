package de.keksuccino.persephone.math;

/**
 * Rounds decimal numbers to multiples of a step.<br>
 * Most decimal steps can't be stored exactly. Calculating with them directly gives results like 0.30000000000000004, and rounding 0.57 down to steps of 0.01 gives 0.56.
 * That's why this class uses the step as a fraction of two whole numbers, which is exact (0.3 is 3 / 10), and compares the finished multiples with the value.
 */
final class StepRounding {

    /** With more steps than this, the calculated number of steps could be off by more than 1. The value is already (almost) a multiple of such a tiny step anyway. */
    private static final double MAX_STEPS = 0x1p50;
    private static final double MAX_DECIMAL_DENOMINATOR = 1.0E9D;

    private StepRounding() {
    }

    static float roundDown(float value, float step) {
        return (float) round(value, step, false, true);
    }

    static double roundDown(double value, double step) {
        return round(value, step, false, false);
    }

    static float roundToNearest(float value, float step) {
        return (float) round(value, step, true, true);
    }

    static double roundToNearest(double value, double step) {
        return round(value, step, true, false);
    }

    /**
     * @param toNearest If it should round to the nearest multiple instead of rounding down.
     * @param isFloat If the original numbers are floats. All multiples have to get rounded to floats too then, or the comparisons with the value would be wrong.
     */
    private static double round(double value, double step, boolean toNearest, boolean isFloat) {
        if (!(step > 0.0D) || Double.isInfinite(step)) throw new IllegalArgumentException("Step has to be greater than 0 and finite: " + step);
        double denominator = findDenominator(step, isFloat);
        double numerator = (denominator > 0.0D) ? Math.rint(step * denominator) : step;
        if (denominator == 0.0D) denominator = 1.0D;
        // Can be off by 1 because of rounding errors, so the code below always checks the next multiple too
        double steps = Math.floor(value * denominator / numerator);
        // Also true for NaN and infinite values
        if (!(Math.abs(steps) < MAX_STEPS)) return value;
        double multiple = getMultiple(steps, numerator, denominator, isFloat);
        double nextMultiple = getMultiple(steps + 1.0D, numerator, denominator, isFloat);
        // Without this, rounding a big float again could change it, because it can be the closest float for multiple steps at once
        if (multiple == value) return multiple;
        if (nextMultiple == value) return nextMultiple;
        if (toNearest) {
            double middle = getMultiple((steps * 2.0D) + 1.0D, numerator, denominator * 2.0D, isFloat);
            return (value >= middle) ? nextMultiple : multiple;
        }
        if (multiple > value) return getMultiple(steps - 1.0D, numerator, denominator, isFloat);
        return (nextMultiple < value) ? nextMultiple : multiple;
    }

    private static double getMultiple(double steps, double numerator, double denominator, boolean isFloat) {
        // Adding 0 turns -0 into 0
        return toOriginalType(steps * numerator / denominator, isFloat) + 0.0D;
    }

    /**
     * Finds the fraction that the step was meant to be. That is the case if the fraction gives exactly the same float or double as the step.
     *
     * @return The denominator of the fraction, or 0 if there is none.
     */
    private static double findDenominator(double step, boolean isFloat) {
        // Steps like 1/3, but also most of the common ones like 0.1 and 0.05 (1/20)
        double stepsPerUnit = Math.rint(1.0D / step);
        if (toOriginalType(1.0D / stepsPerUnit, isFloat) == step) return stepsPerUnit;
        for (double denominator = 1.0D; denominator <= MAX_DECIMAL_DENOMINATOR; denominator *= 10.0D) {
            if (toOriginalType(Math.rint(step * denominator) / denominator, isFloat) == step) return denominator;
        }
        return 0.0D;
    }

    private static double toOriginalType(double value, boolean isFloat) {
        return isFloat ? (float) value : value;
    }

}
