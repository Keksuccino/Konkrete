package de.keksuccino.persephone.properties.types;

import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class NumericInputBehaviorTest {

    @Test
    void stepsKeepTheRest() {
        NumericInputBehavior<Integer> range = NumericInputBehavior.range(0, 10);
        assertNull(range.getStep());
        NumericInputBehavior<Integer> stepped = range.withStep(2);
        assertEquals(2, stepped.getStep());
        assertEquals(10, stepped.getMax());
        assertEquals(List.of(1, 3), NumericInputBehavior.cycle(List.of(1, 3)).withStep(1).getCycleValues());
        NumericInputBehavior<Float> free = NumericInputBehavior.free();
        assertNull(free.withStep(0.1F).getMin());
        assertNull(free.getStep(), "all free inputs share one object");
    }

    @Test
    void clampsOnlyRanges() {
        NumericInputBehavior<Float> range = NumericInputBehavior.range(0.0F, 1.0F);
        assertEquals(0.0F, range.clamp(-1.0F));
        assertEquals(1.0F, range.clamp(Float.POSITIVE_INFINITY));
        assertEquals(0.5F, range.clamp(0.5F));
        assertEquals(0.0F, range.clamp(Float.NaN));
        assertEquals(99.0F, NumericInputBehavior.<Float>free().clamp(99.0F));
    }

    @Test
    void rejectsImpossibleInputs() {
        assertThrows(IllegalArgumentException.class, () -> NumericInputBehavior.range(2, 1));
        assertThrows(IllegalArgumentException.class, () -> NumericInputBehavior.cycle(List.<Integer>of()));
    }

    @Test
    void slidersOfWholeNumbersRound() {
        assertEquals(3, new IntegerProperty("a", 0).fromDouble(2.5D));
        assertEquals(Integer.MAX_VALUE, new IntegerProperty("a", 0).fromDouble(1e20D));
        assertEquals(-2L, new LongProperty("a", 0L).fromDouble(-2.4D));
        assertEquals(2.5F, new FloatProperty("a", 0.0F).fromDouble(2.5D));
    }

}
