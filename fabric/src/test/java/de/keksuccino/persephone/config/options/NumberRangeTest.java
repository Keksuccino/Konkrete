package de.keksuccino.persephone.config.options;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class NumberRangeTest {

    @Test
    void limitsAllNumberTypes() {
        assertEquals(1, new NumberRange<>(1, 10).limit(-5));
        assertEquals(10L, new NumberRange<>(1L, 10L).limit(Long.MAX_VALUE));
        assertEquals(0.5F, new NumberRange<>(0.0F, 1.0F).limit(0.5F));
        assertEquals(1.0D, new NumberRange<>(0.0D, 1.0D).limit(Double.POSITIVE_INFINITY));
        assertNull(new NumberRange<>(0.0F, 1.0F).limit(Float.NaN));
        assertEquals(Long.MIN_VALUE + 1L, new NumberRange<>(Long.MIN_VALUE + 1L, Long.MAX_VALUE).limit(Long.MIN_VALUE));
    }

    @Test
    void stepsDontLimitTheValue() {
        assertEquals(3, new NumberRange<>(0, 10, 5).limit(3));
    }

    @Test
    void decimalStepsAreExact() {
        NumberRange<Double> doubles = new NumberRange<>(-100.0D, 100.0D, 0.1D);
        assertEquals(2000, doubles.getStepCount());
        for (int index = 0; index <= doubles.getStepCount(); index++) {
            assertEquals((index - 1000) / 10.0D, doubles.getStepValue(index));
            assertEquals(index, doubles.getClosestStep(doubles.getStepValue(index)));
        }
        assertEquals(0.45F, new NumberRange<>(0.0F, 5.0F, 0.05F).getStepValue(9));
        assertEquals(1.0D, new NumberRange<>(0.0D, 1.0D, 1.0D / 3.0D).getStepValue(3));
    }

    @Test
    void closestStepWorksForAllNumbersOfTheType() {
        assertEquals(1, new NumberRange<>(0, 10, 5).getClosestStep(3));
        assertEquals(2, new NumberRange<>(0, 10, 5).getClosestStep(99));
        NumberRange<Long> longs = new NumberRange<>(-(1L << 61), 1L << 61, 1L << 40);
        assertEquals(1 << 22, longs.getStepCount());
        assertEquals(-(1L << 61) + (5L << 40), longs.getStepValue(5));
        assertEquals(5, longs.getClosestStep(-(1L << 61) + (5L << 40) + 1L));
        assertThrows(IllegalArgumentException.class, () -> new NumberRange<>(Long.MIN_VALUE, Long.MAX_VALUE, 1L << 40));
    }

    @Test
    void rejectsInvalidRanges() {
        assertThrows(IllegalArgumentException.class, () -> new NumberRange<>(5, 5));
        assertThrows(IllegalArgumentException.class, () -> new NumberRange<>(0, 10, 3));
        assertThrows(IllegalArgumentException.class, () -> new NumberRange<>(0, 10, 20));
        assertThrows(IllegalArgumentException.class, () -> new NumberRange<>(0, 10, -1));
        assertThrows(IllegalArgumentException.class, () -> new NumberRange<>(0.0F, 1.0F, 0.3F));
        assertThrows(IllegalArgumentException.class, () -> new NumberRange<>(0.0D, 1.0D, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new NumberRange<>(0.0F, Float.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> new NumberRange<Number>(0, 1.0F));
        assertThrows(IllegalArgumentException.class, () -> new NumberRange<>((short) 0, (short) 1));
    }

}
