package de.keksuccino.persephone.math;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.random.RandomGenerator;
import java.util.random.RandomGeneratorFactory;

import static org.junit.jupiter.api.Assertions.*;

class MathUtilsTest {

    private final RandomGenerator random = RandomGeneratorFactory.of("L64X128MixRandom").create(42L);

    // ---------------------------------------- Text ----------------------------------------

    @Test
    void nullIsNoNumber() {
        assertFalse(MathUtils.isInteger(null) || MathUtils.isLong(null) || MathUtils.isFloat(null) || MathUtils.isDouble(null) || MathUtils.isIntegerOrDouble(null) || MathUtils.isFiniteNumber(null));
        assertEquals(7, MathUtils.parseInt(null, 7));
        assertEquals(7.5D, MathUtils.parseDouble(null, 7.5D));
        assertNull(MathUtils.tryParseLong(null));
        assertNull(MathUtils.tryParseFloat(null));
    }

    @ParameterizedTest
    @CsvSource({"5,true", "-5.5,true", ".5,true", "1.5e3,true", "3000000000,false", "1e3,false", "1.2.3,false", "NaN,false", "'',false"})
    void integerOrDoubleDependsOnTheDecimalPoint(String text, boolean expected) {
        assertEquals(expected, MathUtils.isIntegerOrDouble(text));
    }

    @ParameterizedTest
    @CsvSource({"5,true", "-12.5,true", "+.5,true", "1e3,true", "3000000000,true", "1e400,false", "NaN,false", "Infinity,false", "5d,false", "0x1p3,false", "' 5',false", "1e,false", "-,false", "'',false"})
    void finiteNumbersAreStrict(String text, boolean expected) {
        assertEquals(expected, MathUtils.isFiniteNumber(text));
    }

    @Test
    void parsesOrFallsBack() {
        assertEquals(-12, MathUtils.parseInt("-12", 7));
        assertEquals(7, MathUtils.parseInt("12.5", 7));
        assertEquals(7L, MathUtils.parseLong("9223372036854775808", 7L));
        assertEquals(1.5F, MathUtils.parseFloat(" 1.5 ", 7.0F));
        assertEquals(1.0E39D, MathUtils.parseDouble("1e39", 7.0D));
        for (String text : new String[]{"NaN", "-Infinity", "1e400", "abc"}) {
            assertEquals(7.0F, MathUtils.parseFloat(text, 7.0F));
            assertEquals(7.0D, MathUtils.parseDouble(text, 7.0D));
            assertEquals(-7.0D, MathUtils.parseDouble(text, -7.0D, 0.0D, 1.0D));
            assertNull(MathUtils.tryParseFloat(text));
            assertNull(MathUtils.tryParseDouble(text));
        }
        assertEquals(7.0F, MathUtils.parseFloat("1e39", 7.0F));
        assertEquals(Integer.MIN_VALUE, MathUtils.tryParseInt("-2147483648"));
        assertEquals(Long.MAX_VALUE, MathUtils.tryParseLong("9223372036854775807"));
        assertEquals(0.5D, MathUtils.tryParseDouble("0.5"));
    }

    @Test
    void limitsOnlyParsedNumbers() {
        assertEquals(10, MathUtils.parseInt("50", -1, 0, 10));
        assertEquals(-1, MathUtils.parseInt("x", -1, 0, 10));
        assertEquals(0L, MathUtils.parseLong("-50", -1L, 0L, 10L));
        assertEquals(1.0F, MathUtils.parseFloat("50", -1.0F, 0.0F, 1.0F));
        assertEquals(-1.0F, MathUtils.parseFloat("x", -1.0F, 0.0F, 1.0F));
    }

    // ---------------------------------------- Limits and Comparisons ----------------------------------------

    @Test
    void clampsWithoutThrowing() {
        assertEquals(10, MathUtils.clamp(50, 0, 10));
        assertEquals(0L, MathUtils.clamp(-50L, 0L, 10L));
        assertEquals(0.5F, MathUtils.clamp(0.5F, 0.0F, 1.0F));
        assertEquals(1.0D, MathUtils.clamp01(Double.POSITIVE_INFINITY));
        assertTrue(Float.isNaN(MathUtils.clamp01(Float.NaN)));
        // An empty range always gives the maximum, no matter on which side of it the value is
        for (int value : new int[]{-50, 0, 50}) {
            assertEquals(-1, MathUtils.clamp(value, 0, -1));
            assertEquals(-1L, MathUtils.clamp((long) value, 0L, -1L));
            assertEquals(-1.0F, MathUtils.clamp((float) value, 0.0F, -1.0F));
            assertEquals(-1.0D, MathUtils.clamp((double) value, 0.0D, -1.0D));
        }
    }

    @Test
    void comparesValues() {
        assertTrue(MathUtils.isInRange(0, 0, 10) && MathUtils.isInRange(10, 0, 10) && MathUtils.isInRange(0.5D, 0.0D, 1.0D));
        assertFalse(MathUtils.isInRange(11, 0, 10) || MathUtils.isInRange(Double.NaN, 0.0D, 1.0D));
        assertTrue(MathUtils.approxEquals(0.1D + 0.2D, 0.3D, 1.0E-9D));
        assertTrue(MathUtils.approxEquals(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, 0.1F));
        assertFalse(MathUtils.approxEquals(1.0F, 1.2F, 0.1F) || MathUtils.approxEquals(Double.NaN, Double.NaN, 1.0D));
        assertEquals(3.0F, MathUtils.finiteOr(Float.NaN, 3.0F));
        assertEquals(3.0D, MathUtils.finiteOr(Double.NEGATIVE_INFINITY, 3.0D));
        assertEquals(2.0D, MathUtils.finiteOr(2.0D, 3.0D));
    }

    // ---------------------------------------- Rounding ----------------------------------------

    @ParameterizedTest
    @CsvSource({"1.005,2,1.01", "-1.005,2,-1.01", "2.5,0,3", "-2.5,0,-3", "0.1234567891234,12,0.123456789123", "1e300,2,1e300", "5e-324,5,0", "123456789012.345,2,123456789012.35"})
    void roundsLikePeopleExpect(double value, int places, double expected) {
        assertEquals(expected, MathUtils.round(value, places));
    }

    @Test
    void fastRoundingGivesTheSameResultsAsBigDecimal() {
        for (int i = 0; i < 100_000; i++) {
            int places = this.random.nextInt(0, 12);
            double value = this.random.nextGaussian() * Math.pow(10.0D, this.random.nextInt(-6, 12));
            assertRoundsLikeBigDecimal(value, places);
            // Exactly between two results, and directly next to that. Some of them are bigger than the limit of the fast path.
            double tie = ((this.random.nextLong(1L << this.random.nextInt(1, 45)) * 10.0D) + 5.0D) / Math.pow(10.0D, places + 1);
            assertRoundsLikeBigDecimal(-tie, places);
            assertRoundsLikeBigDecimal(Math.nextUp(tie), places);
            assertRoundsLikeBigDecimal(Math.nextDown(tie), places);
        }
    }

    private static void assertRoundsLikeBigDecimal(double value, int places) {
        assertEquals(BigDecimal.valueOf(value).setScale(places, RoundingMode.HALF_UP).doubleValue(), MathUtils.round(value, places), () -> value + " with " + places + " places");
    }

    @Test
    void roundingHandlesSpecialNumbers() {
        assertTrue(Double.isNaN(MathUtils.round(Double.NaN, 2)));
        assertEquals(Double.POSITIVE_INFINITY, MathUtils.round(Double.POSITIVE_INFINITY, 20));
        assertEquals(0.0D, MathUtils.round(-0.001D, 2));
        assertEquals(1.5D, MathUtils.round(1.5D, Integer.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> MathUtils.round(1.0D, -1));
    }

    @Test
    void roundsToIntegers() {
        assertEquals(-2, MathUtils.floorToInt(-1.5D));
        assertEquals(-1, MathUtils.ceilToInt(-1.5F));
        assertEquals(Integer.MAX_VALUE, MathUtils.ceilToInt(1.0E20D));
        assertEquals(Integer.MIN_VALUE, MathUtils.floorToInt(-1.0E20D));
    }

    @ParameterizedTest
    @CsvSource({"7,5,5,5,10", "8,5,10,5,10", "10,5,10,10,10", "-7,5,-5,-10,-5", "5,10,10,0,10", "-5,10,0,-10,0", "0,3,0,0,0"})
    void snapsWholeNumbers(int value, int step, int nearest, int lower, int upper) {
        assertEquals(nearest, MathUtils.snapToStep(value, step));
        assertEquals(lower, MathUtils.floorToStep(value, step));
        assertEquals(upper, MathUtils.ceilToStep(value, step));
        assertEquals((double) nearest, MathUtils.snapToStep((double) value, step));
        assertEquals((double) lower, MathUtils.floorToStep((double) value, step));
        assertEquals((float) upper, MathUtils.ceilToStep((float) value, step));
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.1", "0.05", "0.25", "0.001", "0.3", "0.7", "0.15", "1.1", "1.5", "2.5", "12.34", "3", "45"})
    void decimalStepsAreAsExactAsBigDecimal(String stepText) {
        BigDecimal step = new BigDecimal(stepText);
        for (int i = 0; i < 5_000; i++) {
            BigDecimal multiple = step.multiply(BigDecimal.valueOf(this.random.nextInt(-500, 500)));
            assertSteps(multiple, step, multiple, multiple, multiple);
            BigDecimal next = multiple.add(step);
            BigDecimal middle = multiple.add(step.divide(BigDecimal.TWO));
            BigDecimal quarter = multiple.add(step.divide(BigDecimal.valueOf(4L)));
            assertSteps(middle, step, next, multiple, next);
            assertSteps(quarter, step, multiple, multiple, next);
        }
    }

    private static void assertSteps(BigDecimal value, BigDecimal step, BigDecimal nearest, BigDecimal lower, BigDecimal upper) {
        double exactValue = value.doubleValue();
        assertEquals(nearest.doubleValue(), MathUtils.snapToStep(exactValue, step.doubleValue()), () -> value + " with step " + step);
        assertEquals(lower.doubleValue(), MathUtils.floorToStep(exactValue, step.doubleValue()), () -> value + " with step " + step);
        assertEquals(upper.doubleValue(), MathUtils.ceilToStep(exactValue, step.doubleValue()), () -> value + " with step " + step);
        // Floats can only store about 7 digits
        if (value.stripTrailingZeros().precision() > 6) return;
        assertEquals(nearest.floatValue(), MathUtils.snapToStep(value.floatValue(), step.floatValue()), () -> value + "F with step " + step);
        assertEquals(lower.floatValue(), MathUtils.floorToStep(value.floatValue(), step.floatValue()), () -> value + "F with step " + step);
        assertEquals(upper.floatValue(), MathUtils.ceilToStep(value.floatValue(), step.floatValue()), () -> value + "F with step " + step);
    }

    @Test
    void steppedValuesStayTheSameAndOnTheRightSide() {
        for (int i = 0; i < 100_000; i++) {
            // Includes big values, where floats can't store all multiples, and steps that are no short decimals
            double step = this.random.nextBoolean() ? (this.random.nextInt(1, 2_000) / 1000.0D) : this.random.nextDouble(0.0001D, 50.0D);
            double value = this.random.nextGaussian() * Math.pow(10.0D, this.random.nextInt(-3, 8));
            double lower = MathUtils.floorToStep(value, step);
            double upper = MathUtils.ceilToStep(value, step);
            double nearest = MathUtils.snapToStep(value, step);
            assertTrue((lower <= value) && (upper >= value) && ((nearest == lower) || (nearest == upper)), () -> value + " with step " + step);
            assertTrue((lower == MathUtils.floorToStep(lower, step)) && (upper == MathUtils.ceilToStep(upper, step)) && (nearest == MathUtils.snapToStep(nearest, step)), () -> value + " with step " + step);
            float floatStep = (float) step;
            float floatValue = (float) value;
            float floatLower = MathUtils.floorToStep(floatValue, floatStep);
            float floatUpper = MathUtils.ceilToStep(floatValue, floatStep);
            float floatNearest = MathUtils.snapToStep(floatValue, floatStep);
            assertTrue((floatLower <= floatValue) && (floatUpper >= floatValue) && ((floatNearest == floatLower) || (floatNearest == floatUpper)), () -> floatValue + "F with step " + floatStep);
            assertTrue((floatLower == MathUtils.floorToStep(floatLower, floatStep)) && (floatUpper == MathUtils.ceilToStep(floatUpper, floatStep)) && (floatNearest == MathUtils.snapToStep(floatNearest, floatStep)), () -> floatValue + "F with step " + floatStep);
        }
    }

    @Test
    void stepsHandleSpecialValues() {
        assertEquals(256.007F, MathUtils.floorToStep(256.007F, 0.001F));
        assertEquals(32768.4F, MathUtils.ceilToStep(32768.4F, 0.1F));
        assertEquals(0.0F, MathUtils.floorToStep(Math.nextDown(1.0F), 1.0F));
        assertEquals(1.0D, MathUtils.snapToStep(0.99999D, 1.0D / 3.0D));
        assertEquals(1.0D, MathUtils.ceilToStep(1.0E-20D, 1.0D));
        assertEquals(0.0D, MathUtils.ceilToStep(-0.3D, 1.0D));
        assertEquals(1.0E300D, MathUtils.floorToStep(1.0E300D, 1.0E-300D));
        assertEquals(Double.NEGATIVE_INFINITY, MathUtils.ceilToStep(Double.NEGATIVE_INFINITY, 0.1D));
        assertTrue(Double.isNaN(MathUtils.snapToStep(Double.NaN, 1.0D)));
    }

    @Test
    void stepsRejectInvalidInput() {
        assertThrows(IllegalArgumentException.class, () -> MathUtils.snapToStep(5, 0));
        assertThrows(IllegalArgumentException.class, () -> MathUtils.floorToStep(5L, -1L));
        for (double step : new double[]{0.0D, -1.0D, Double.NaN, Double.POSITIVE_INFINITY}) assertThrows(IllegalArgumentException.class, () -> MathUtils.ceilToStep(5.0D, step));
        assertThrows(ArithmeticException.class, () -> MathUtils.ceilToStep(Integer.MAX_VALUE, 16));
        assertThrows(ArithmeticException.class, () -> MathUtils.floorToStep(Long.MIN_VALUE, 3L));
    }

    // ---------------------------------------- Formatting ----------------------------------------

    @ParameterizedTest
    @CsvSource({"5.0,5", "-0.0,0", "2.5,2.5", "9223372036854775808,9223372036854775808", "-1e20,-100000000000000000000", "NaN,NaN", "-Infinity,-Infinity"})
    void formatsWholeNumbers(double value, String expected) {
        assertEquals(expected, MathUtils.formatWholeNumber(value));
    }

    @ParameterizedTest
    @CsvSource({"1.005,2,1.01", "2.50,2,2.5", "3.0,2,3", "-0.001,2,0", "0.00001,5,0.00001", "0.00012,5,0.00012", "12345678.25,2,12345678.25", "0.999,2,1", "2.5,0,3", "1e300,0,", "Infinity,2,Infinity", "NaN,2,NaN"})
    void formatsDecimals(double value, int maxPlaces, String expected) {
        if (expected == null) expected = new BigDecimal(value).toPlainString();
        assertEquals(expected, MathUtils.formatDecimal(value, maxPlaces));
    }

    @Test
    void formattedDecimalsAreShortAndExact() {
        for (int i = 0; i < 20_000; i++) {
            int places = this.random.nextInt(0, 9);
            double value = this.random.nextGaussian() * Math.pow(10.0D, this.random.nextInt(-6, 9));
            String text = MathUtils.formatDecimal(value, places);
            assertEquals(MathUtils.round(value, places), Double.parseDouble(text));
            assertTrue(text.matches("-?\\d+(\\.\\d{0," + Math.max(places - 1, 0) + "}[1-9])?"), text);
        }
    }

    // ---------------------------------------- Interpolation ----------------------------------------

    @Test
    void interpolates() {
        assertEquals(15.0F, MathUtils.lerp(10.0F, 20.0F, 0.5F));
        assertEquals(30.0D, MathUtils.lerp(10.0D, 20.0D, 2.0D));
        assertEquals(0.1F, MathUtils.lerp(1.0E10F, 0.1F, 1.0F));
        assertEquals(0.1D, MathUtils.lerp(1.0E20D, 0.1D, 1.0D));
        assertEquals(0.25F, MathUtils.inverseLerp(10.0F, 20.0F, 12.5F));
        assertEquals(0.0D, MathUtils.inverseLerp(5.0D, 5.0D, 8.0D));
        assertEquals(0.0F, MathUtils.inverseLerp(5.0F, 5.0F, 8.0F));
        assertEquals(75.0F, MathUtils.remap(2.5F, 0.0F, 10.0F, 100.0F, 0.0F));
        assertEquals(150.0D, MathUtils.remap(15.0D, 0.0D, 10.0D, 0.0D, 100.0D));
        assertEquals(100.0D, MathUtils.remapClamped(15.0D, 0.0D, 10.0D, 0.0D, 100.0D));
        assertEquals(100.0F, MathUtils.remapClamped(-5.0F, 0.0F, 10.0F, 100.0F, 0.0F));
        assertEquals(0.5F, MathUtils.smoothstep(0.5F));
        assertEquals(1.0D, MathUtils.smoothstep(5.0D));
        assertEquals(0.0F, MathUtils.smoothstep(-5.0F));
        assertEquals(0.15625D, MathUtils.smoothstep(0.25D));
    }

    @Test
    void timestampsAreExact() {
        // Without versions for longs, Java silently picks the ones for floats, where timestamps are off by up to a minute
        long now = 1_800_000_000_000L;
        assertEquals(0.5F, MathUtils.inverseLerp(now, now + 1000L, now + 500L));
        assertEquals(0.0F, MathUtils.inverseLerp(now, now, now + 500L));
        assertEquals(150.0F, MathUtils.remap(now + 1500L, now, now + 1000L, 0.0F, 100.0F));
        assertEquals(100.0F, MathUtils.remapClamped(now + 1500L, now, now + 1000L, 0, 100));
        assertFalse(MathUtils.approxEquals(now, now + 30_000L, 50L));
        assertTrue(MathUtils.approxEquals(now, now + 50L, 50L));
        assertFalse(MathUtils.approxEquals(Long.MIN_VALUE, Long.MAX_VALUE, Long.MAX_VALUE));
        assertEquals(now + 10L, MathUtils.approach(now, now + 500L, 10L));
    }

    // ---------------------------------------- Movement Over Time ----------------------------------------

    @ParameterizedTest
    @ValueSource(ints = {1, 30, 144, 1000})
    void dampingDoesNotDependOnTheFrameRate(int framesPerSecond) {
        double value = 0.0D;
        for (int frame = 0; frame < framesPerSecond; frame++) value = MathUtils.damp(value, 100.0D, 1.0D, 1.0D / framesPerSecond);
        assertEquals(100.0D * (1.0D - Math.exp(-1.0D)), value, 1.0E-9D);
    }

    @ParameterizedTest
    @ValueSource(ints = {30, 1000, 10_000})
    void floatDampingAlwaysReachesTheTarget(int framesPerSecond) {
        float value = 0.0F;
        for (int frame = 0; (frame < (framesPerSecond * 20)) && (value != 1920.0F); frame++) {
            float next = MathUtils.damp(value, 1920.0F, 3.0F, 1.0F / framesPerSecond);
            assertTrue((next > value) && (next <= 1920.0F));
            value = next;
        }
        assertEquals(1920.0F, value);
    }

    @Test
    void dampingOnlyMovesTowardsTheTarget() {
        assertEquals(5.0F, MathUtils.damp(5.0F, 10.0F, 3.0F, 0.0F));
        assertEquals(5.0F, MathUtils.damp(5.0F, 10.0F, 3.0F, -1.0F));
        assertEquals(10.0F, MathUtils.damp(5.0F, 10.0F, 3.0F, Float.POSITIVE_INFINITY));
    }

    @Test
    void approachesWithoutGoingPastTheTarget() {
        assertEquals(3.0F, MathUtils.approach(0.0F, 10.0F, 3.0F));
        assertEquals(10.0F, MathUtils.approach(9.0F, 10.0F, 3.0F));
        assertEquals(-3.0D, MathUtils.approach(0.0D, -10.0D, 3.0D));
        assertEquals(-10.0D, MathUtils.approach(-9.0D, -10.0D, 3.0D));
        assertEquals(5.0D, MathUtils.approach(5.0D, 10.0D, -1.0D));
        assertEquals(5.0F, MathUtils.approach(5.0F, 10.0F, -1.0F));
        assertEquals(3, MathUtils.approach(0, 10, 3));
        assertEquals(-10, MathUtils.approach(-9, -10, 3));
        assertEquals(5, MathUtils.approach(5, 10, -1));
        assertEquals(Integer.MAX_VALUE, MathUtils.approach(Integer.MAX_VALUE - 1, Integer.MAX_VALUE, Integer.MAX_VALUE));
        assertEquals(-1L, MathUtils.approach(Long.MIN_VALUE, Long.MAX_VALUE, Long.MAX_VALUE));
    }

    // ---------------------------------------- Angles ----------------------------------------

    @ParameterizedTest
    @CsvSource({"0,0,0", "180,-180,180", "-180,-180,180", "190,-170,190", "-190,170,170", "360,0,0", "-360,0,0", "725,5,5", "-90,-90,270", "-0.0,0,0", "-0.00000000000000000001,-0.00000000000000000001,0"})
    void wrapsAngles(double degrees, double wrapped, double normalized) {
        assertEquals(wrapped, MathUtils.wrapDegrees(degrees));
        assertEquals((float) wrapped, MathUtils.wrapDegrees((float) degrees));
        assertEquals(normalized, MathUtils.normalizeDegrees(degrees));
        assertEquals((float) normalized, MathUtils.normalizeDegrees((float) degrees));
    }

    @Test
    void turnsOnTheShortestWay() {
        assertEquals(20.0F, MathUtils.angleDifference(350.0F, 10.0F));
        assertEquals(-20.0D, MathUtils.angleDifference(10.0D, 350.0D));
        assertEquals(-180.0F, MathUtils.angleDifference(0.0F, 180.0F));
        assertEquals(360.0F, MathUtils.lerpAngle(350.0F, 10.0F, 0.5F));
        assertEquals(0.0D, MathUtils.lerpAngle(10.0D, 350.0D, 0.5D));
        assertEquals(355.0F, MathUtils.approachAngle(350.0F, 10.0F, 5.0F));
        assertEquals(-10.0D, MathUtils.approachAngle(10.0D, 350.0D, 90.0D));
        assertEquals(180.0F * MathUtils.DEG_TO_RAD * MathUtils.RAD_TO_DEG, 180.0F, 1.0E-4F);
        assertEquals(MathUtils.TAU, 360.0F * MathUtils.DEG_TO_RAD, 1.0E-6F);
    }

}
