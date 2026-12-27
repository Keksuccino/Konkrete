package de.keksuccino.persephone.math;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.*;

class EasingTest {

    @ParameterizedTest
    @EnumSource
    void startsAndEndsExactlyAndHasNoJumps(Easing easing) {
        assertEquals(0.0D, easing.ease(0.0D));
        assertEquals(1.0D, easing.ease(1.0D));
        assertEquals(0.0F, easing.ease(-5.0F));
        assertEquals(1.0F, easing.ease(5.0F));
        double last = 0.0D;
        for (int i = 1; i <= 10_000; i++) {
            double value = easing.ease(i / 10_000.0D);
            assertEquals(last, value, 0.002D);
            last = value;
        }
    }

    @ParameterizedTest
    @CsvSource({"IN_SINE,OUT_SINE,IN_OUT_SINE", "IN_QUAD,OUT_QUAD,IN_OUT_QUAD", "IN_CUBIC,OUT_CUBIC,IN_OUT_CUBIC", "IN_EXPO,OUT_EXPO,IN_OUT_EXPO", "IN_BACK,OUT_BACK,IN_OUT_BACK", "IN_ELASTIC,OUT_ELASTIC,IN_OUT_ELASTIC", "IN_BOUNCE,OUT_BOUNCE,IN_OUT_BOUNCE"})
    void outAndInOutMirrorTheInCurve(Easing in, Easing out, Easing inOut) {
        assertTrue(in.ease(0.25D) < 0.25D);
        for (double t = 0.0D; t <= 1.0D; t += 0.0625D) {
            assertEquals(1.0D - in.ease(1.0D - t), out.ease(t), 1.0E-12D);
            assertEquals(in.ease(t) / 2.0D, inOut.ease(t / 2.0D), 1.0E-12D);
            assertEquals(1.0D - inOut.ease(t), inOut.ease(1.0D - t), 1.0E-12D);
        }
    }

    @ParameterizedTest
    @CsvSource({"LINEAR,0.3,0.3", "IN_SINE,0.5,0.2928932188", "IN_QUAD,0.5,0.25", "OUT_CUBIC,0.5,0.875", "IN_EXPO,0.5,0.0303030303", "IN_BACK,0.5,-0.0876975", "OUT_ELASTIC,0.5,1.015625", "OUT_BOUNCE,0.5,0.765625", "OUT_BOUNCE,0.8,0.94", "OUT_BOUNCE,0.95,0.98453125"})
    void followsTheKnownCurves(Easing easing, double progress, double expected) {
        assertEquals(expected, easing.ease(progress), 1.0E-9D);
        assertEquals((float) expected, easing.ease((float) progress), 1.0E-6F);
    }

}
