package de.keksuccino.persephone.rendering.blur;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlurKernelTest {

    @ParameterizedTest
    @ValueSource(floats = {0.0F, -3.0F, Float.NaN, Float.NEGATIVE_INFINITY})
    void radiusWithoutBlur(float radius) {
        assertFalse(BlurKernel.resolve(radius, 1.0D).hasBlur());
    }

    /** Adds up the same samples as {@code box_blur.fsh} of Minecraft and repeats them as often as its menu blur does. */
    @Test
    void sameRadiusBlursAsMuchAsTheMenuBlurOfMinecraft() throws IOException {
        int passes = countHorizontalPassesOfTheMenuBlur();
        for (int radius = 1; radius <= BlurKernel.MAX_FRAMEBUFFER_RADIUS; radius++) {
            double[] weights = new double[radius + 1];
            // Every sample is exactly between two pixels, so both count half, and only the last pixel is on its own
            for (double offset = -radius + 0.5D; offset <= radius; offset += 2.0D) {
                weights[(int)Math.abs(Math.floor(offset))] += 0.5D;
                weights[(int)Math.abs(Math.ceil(offset))] += 0.5D;
            }
            weights[radius] += 0.5D;
            double weightSum = 0.0D;
            double variance = 0.0D;
            for (int distance = 0; distance <= radius; distance++) {
                weightSum += weights[distance];
                variance += weights[distance] * distance * distance;
            }
            assertEquals(radius + 0.5D, weightSum, 1.0E-9D);
            double expected = passes * variance / weightSum;
            assertEquals(expected, BlurKernel.targetVariance(radius), expected * 1.0E-9D, "Radius " + radius);
        }
    }

    private static int countHorizontalPassesOfTheMenuBlur() throws IOException {
        try (InputStream stream = BlurKernelTest.class.getResourceAsStream("/assets/minecraft/post_effect/blur.json")) {
            assertNotNull(stream);
            String json = new String(stream.readAllBytes(), StandardCharsets.UTF_8).replaceAll("\\s", "");
            return json.split(Pattern.quote("\"name\":\"BlurDir\",\"type\":\"vec2\",\"value\":[1.0,0.0]"), -1).length - 1;
        }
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
