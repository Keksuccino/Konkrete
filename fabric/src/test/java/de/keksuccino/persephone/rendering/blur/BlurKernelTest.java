package de.keksuccino.persephone.rendering.blur;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlurKernelTest {

    @ParameterizedTest
    @ValueSource(floats = {0.0F, -3.0F, Float.NaN, Float.NEGATIVE_INFINITY})
    void radiusWithoutBlur(float radius) {
        assertFalse(BlurKernel.resolve(radius, 1.0D).hasBlur());
    }

    @Test
    void allStepsTogetherBlurAsMuchAsTheRadiusNeeds() {
        for (float radius = 0.25F; radius <= BlurKernel.MAX_FRAMEBUFFER_RADIUS; radius += 0.25F) {
            BlurKernel kernel = BlurKernel.resolve(radius, 1.0D);
            double target = BlurKernel.targetVariance(radius);
            // A Gaussian that is too small to be visible gets left out
            double tolerance = Math.max(1.0E-3D, target * 1.0E-3D) + ((kernel.taps() == 0) ? (0.0025D * BlurKernel.levelArea(kernel.level())) : 0.0D);
            assertEquals(target, variance(kernel), tolerance, "Radius " + radius + ": " + kernel);
        }
    }

    @Test
    void biggerRadiusNeverBlursLess() {
        BlurKernel previous = BlurKernel.NONE;
        for (float radius = 0.1F; radius <= BlurKernel.MAX_FRAMEBUFFER_RADIUS; radius += 0.1F) {
            BlurKernel kernel = BlurKernel.resolve(radius, 1.0D);
            assertTrue(variance(kernel) + 1.0E-2D >= variance(previous), "Radius " + radius);
            assertTrue(kernel.level() >= previous.level(), "Radius " + radius);
            previous = kernel;
        }
    }

    @Test
    void texelsOfDeepLevelsNeverBecomeVisible() {
        for (float radius = 0.5F; radius <= BlurKernel.MAX_FRAMEBUFFER_RADIUS; radius += 0.5F) {
            BlurKernel kernel = BlurKernel.resolve(radius, 1.0D);
            if (kernel.level() > 1) assertTrue(kernel.sigma() >= 1.0F - 1.0E-4F, "Radius " + radius + ": " + kernel);
        }
    }

    @Test
    void biggestRadiusStaysWithinTheLimits() {
        BlurKernel kernel = BlurKernel.resolve(BlurKernel.MAX_FRAMEBUFFER_RADIUS, 1.0D);

        assertTrue(kernel.level() < BlurKernel.MAX_LEVELS);
        assertTrue(kernel.taps() < BlurKernel.MAX_TAPS);
        assertEquals(kernel, BlurKernel.resolve(BlurKernel.MAX_FRAMEBUFFER_RADIUS, 6.0D));
        assertEquals(kernel, BlurKernel.resolve(Float.POSITIVE_INFINITY, 0.5D));
    }

    @Test
    void radiusGrowsWithTheGuiScale() {
        assertEquals(BlurKernel.resolve(12.0F, 1.0D), BlurKernel.resolve(4.0F, 3.0D));
        assertEquals(BlurKernel.resolve(6.0F, 1.0D), BlurKernel.resolve(4.0F, 1.5D));
    }

    @Test
    void tinyRadiusMixesTheSmallestBlurWithTheSharpBackground() {
        BlurKernel kernel = BlurKernel.resolve(0.5F, 1.0D);

        assertTrue(kernel.hasBlur());
        assertEquals(1, kernel.level());
        assertTrue(kernel.strength() < 1.0F);
    }

    private static double variance(BlurKernel kernel) {
        double gaussian = (double)kernel.sigma() * kernel.sigma() * BlurKernel.levelArea(kernel.level());
        return (BlurKernel.chainVariance(kernel.level()) + gaussian) * kernel.strength();
    }

}
