package de.keksuccino.persephone.rendering.blur;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlurPlanTest {

    // Odd sizes, so the last texel of every level reaches beyond the edge
    private static final int WIDTH = 1923;
    private static final int HEIGHT = 1081;
    // Left, top, right, bottom: in the middle, along a whole edge, in a corner and a single pixel
    private static final int[][] AREAS = {{400, 300, 640, 420}, {0, 0, 37, 1081}, {1900, 1000, 1923, 1081}, {961, 17, 962, 18}};

    private final BlurPlan plan = new BlurPlan();

    @ParameterizedTest
    @ValueSource(floats = {1.0F, 3.0F, 8.0F, 24.0F, 64.0F, 180.0F, 256.0F})
    void everyPassOnlyReadsWhatThePassBeforeItWrote(float radius) {
        for (int[] area : AREAS) {
            assertTrue(this.prepare(area[0], area[1], area[2], area[3], null, radius, 1.0D, WIDTH, HEIGHT));
            this.assertCompositeInputsAreWritten();
            this.assertGaussianInputsAreWritten();
            this.assertDownsampleInputsAreWritten();
        }
    }

    @ParameterizedTest
    @ValueSource(floats = {1.0F, 24.0F, 256.0F})
    void regionsStayInsideOfTheirTextures(float radius) {
        assertTrue(this.prepare(-50, -50, WIDTH + 50, HEIGHT + 50, null, radius, 1.0D, WIDTH, HEIGHT));

        int level = this.plan.kernel().level();
        assertRegion(this.plan.composite(), 0, 0, WIDTH, HEIGHT);
        assertInside(this.plan.horizontal(), level);
        assertInside(this.plan.vertical(), level);
        for (int i = 1; i <= level; i++) {
            assertInside(this.plan.downsample(i), i);
        }
    }

    @Test
    void smallAreaOnlyTouchesWhatIsNearIt() {
        assertTrue(this.prepare(800, 500, 900, 540, null, 24.0F, 1.0D, WIDTH, HEIGHT));

        // The Gaussian reaches 3 sigma to each side, and the levels add a bit of rounding
        int reach = (int)Math.ceil(Math.sqrt(BlurKernel.targetVariance(24.0D)) * 3.0D);
        assertTrue(this.plan.downsample(1).width() * 2 < 100 + (reach * 4));
        assertTrue(this.plan.downsample(1).height() * 2 < 40 + (reach * 4));
    }

    @Test
    void areaCoversItsPixelsAndOnePixelAroundThem() {
        assertTrue(this.prepare(10, 20, 40, 60, null, 0.0F, 2.0D, 400, 300));

        // The Y axis of the GUI points down, the one of the framebuffer up
        assertRegion(this.plan.composite(), 19, 300 - 121, 62, 82);
    }

    @Test
    void fractionalScaleStillCoversTheWholeFramebuffer() {
        // 625 * 1.152 is exactly 720
        assertTrue(this.prepare(0, 0, 625, 625, null, 0.0F, 1.152D, 720, 720));

        assertRegion(this.plan.composite(), 0, 0, 720, 720);
    }

    @Test
    void scissorCutsTheArea() {
        assertTrue(this.prepare(0, 0, 200, 150, new ScreenRectangle(50, 25, 50, 50), 0.0F, 2.0D, 400, 300));

        assertRegion(this.plan.composite(), 100, 150, 100, 100);
    }

    @Test
    void scissorEdgesGetRoundedDownWithFractionalScales() {
        assertTrue(this.prepare(0, 0, 200, 150, new ScreenRectangle(5, 5, 6, 6), 0.0F, 1.5D, 300, 225));

        // From 7.5 to 16.5
        assertRegion(this.plan.composite(), 7, 225 - 16, 9, 9);
    }

    @Test
    void nothingToDoIfNothingIsVisible() {
        assertFalse(this.prepare(500, 10, 520, 30, null, 8.0F, 1.0D, 400, 300));
        assertFalse(this.prepare(0, 0, 20, 20, new ScreenRectangle(100, 100, 100, 100), 8.0F, 1.0D, 400, 300));
        assertFalse(this.prepare(0, 0, 20, 20, null, 8.0F, 1.0D, 0, 0));
        assertFalse(this.prepare(3.0E9F, 0, 4.0E9F, 20, null, 8.0F, 1.0D, 400, 300));
    }

    private boolean prepare(float left, float top, float right, float bottom, ScreenRectangle scissor, float radius, double guiScale, int width, int height) {
        return this.plan.prepare((left + right) * 0.5F, (top + bottom) * 0.5F, (right - left) * 0.5F, (bottom - top) * 0.5F, scissor, BlurKernel.resolve(radius, guiScale), guiScale, width, height);
    }

    /** The B-spline in blur_composite.fsh reads the texels base - 1 to base + 2. */
    private void assertCompositeInputsAreWritten() {
        int level = this.plan.kernel().level();
        int scale = this.plan.kernel().levelScale();
        for (int x : samples(this.plan.composite().x(), this.plan.composite().width())) {
            for (int y : samples(this.plan.composite().y(), this.plan.composite().height())) {
                int baseX = (int)Math.floor(((x + 0.5D) / scale) - 0.5D);
                int baseY = (int)Math.floor(((y + 0.5D) / scale) - 0.5D);
                assertWritten(this.plan.vertical(), level, baseX - 1, baseY - 1);
                assertWritten(this.plan.vertical(), level, baseX + 2, baseY + 2);
            }
        }
    }

    private void assertGaussianInputsAreWritten() {
        int level = this.plan.kernel().level();
        // The last pair of taps can reach one texel further than the last tap
        int reach = (this.plan.kernel().taps() > 0) ? (this.plan.kernel().taps() + 1) : 0;
        for (int offset : new int[]{-reach, reach}) {
            for (int x : samples(this.plan.vertical().x(), this.plan.vertical().width())) {
                for (int y : samples(this.plan.vertical().y(), this.plan.vertical().height())) {
                    assertWritten(this.plan.horizontal(), level, x, y + offset);
                }
            }
            for (int x : samples(this.plan.horizontal().x(), this.plan.horizontal().width())) {
                for (int y : samples(this.plan.horizontal().y(), this.plan.horizontal().height())) {
                    assertWritten(this.plan.downsample(level), level, x + offset, y);
                }
            }
        }
    }

    /** blur_downsample.fsh reads the texels 2x - 1 to 2x + 2 for the texel x. */
    private void assertDownsampleInputsAreWritten() {
        for (int level = this.plan.kernel().level(); level >= 2; level--) {
            BlurPlan.Region output = this.plan.downsample(level);
            for (int x : samples(output.x(), output.width())) {
                for (int y : samples(output.y(), output.height())) {
                    assertWritten(this.plan.downsample(level - 1), level - 1, (2 * x) - 1, (2 * y) - 1);
                    assertWritten(this.plan.downsample(level - 1), level - 1, (2 * x) + 2, (2 * y) + 2);
                }
            }
        }
    }

    /** The samplers clamp to the edge. */
    private static void assertWritten(BlurPlan.Region region, int level, int x, int y) {
        int texelX = Math.clamp(x, 0, BlurPlan.levelSize(WIDTH, level) - 1);
        int texelY = Math.clamp(y, 0, BlurPlan.levelSize(HEIGHT, level) - 1);
        assertTrue((texelX >= region.x()) && (texelX < region.x() + region.width()) && (texelY >= region.y()) && (texelY < region.y() + region.height()), () -> "Texel " + texelX + ", " + texelY + " of level " + level + " is garbage");
    }

    private static int[] samples(int start, int size) {
        return new int[]{start, start + (size / 3), start + (size / 2), start + size - 1};
    }

    private static void assertInside(BlurPlan.Region region, int level) {
        assertTrue((region.x() >= 0) && (region.y() >= 0) && (region.width() > 0) && (region.height() > 0));
        assertTrue((region.x() + region.width() <= BlurPlan.levelSize(WIDTH, level)) && (region.y() + region.height() <= BlurPlan.levelSize(HEIGHT, level)));
    }

    private static void assertRegion(BlurPlan.Region region, int x, int y, int width, int height) {
        assertEquals(x, region.x());
        assertEquals(y, region.y());
        assertEquals(width, region.width());
        assertEquals(height, region.height());
    }

}
