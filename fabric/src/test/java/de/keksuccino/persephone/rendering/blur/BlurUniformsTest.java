package de.keksuccino.persephone.rendering.blur;

import de.keksuccino.persephone.rendering.scissor.ScissorShape;
import de.keksuccino.persephone.rendering.shape.CornerRadii;
import org.joml.Matrix3x2f;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlurUniformsTest {

    private static final double GUI_SCALE = 1.5D;
    private static final int TARGET_HEIGHT = 600;

    @Test
    void sizesAreInPixelsAndCornersFitIntoTheArea() {
        BlurStyle style = BlurStyle.of(4.0F).withCorners(new CornerRadii(1.0F, 2.0F, Float.POSITIVE_INFINITY, 4.0F));
        FloatBuffer data = write(BlurArea.of(new Matrix3x2f().scale(2.0F), 10.0F, 20.0F, 40.0F, 30.0F, style, null, null));

        // Center and half size with a scale of 3, and with the Y axis pointing up
        assertArrayEquals(new float[]{90.0F, TARGET_HEIGHT - 105.0F, 60.0F, 45.0F}, vec4(data, 0));
        // Bottom left, bottom right, top right, top left
        assertArrayEquals(new float[]{12.0F, 45.0F, 6.0F, 3.0F}, vec4(data, 1));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void clipEdgesTellInsideFromOutside(boolean clockwise) {
        float[] xs = clockwise ? new float[]{100.0F, 150.0F, 100.0F, 50.0F} : new float[]{50.0F, 100.0F, 150.0F, 100.0F};
        float[] ys = clockwise ? new float[]{50.0F, 100.0F, 150.0F, 100.0F} : new float[]{100.0F, 150.0F, 100.0F, 50.0F};
        FloatBuffer data = write(BlurArea.of(new Matrix3x2f(), 0.0F, 0.0F, 200.0F, 200.0F, BlurStyle.of(4.0F), null, ScissorShape.ofConvexPolygon(xs, ys)));

        assertEquals(4.0F, vec4(data, 6)[3]);
        // The center is 50 / sqrt(2) GUI units away from every edge
        assertEquals(-50.0D / Math.sqrt(2.0D) * GUI_SCALE, distanceToClipShape(data, 100.0F, 100.0F), 1.0E-2D);
        assertTrue(distanceToClipShape(data, 100.0F, 149.0F) < 0.0F);
        assertTrue(distanceToClipShape(data, 100.0F, 151.0F) > 0.0F);
        assertTrue(distanceToClipShape(data, 51.0F, 51.0F) > 0.0F);
    }

    @Test
    void tooManyClipEdgesStillFitIntoTheBlock() {
        int corners = BlurUniforms.MAX_CLIP_EDGES + 3;
        float[] xs = new float[corners];
        float[] ys = new float[corners];
        for (int i = 0; i < corners; i++) {
            xs[i] = 100.0F + (50.0F * (float)Math.cos(Math.TAU * i / corners));
            ys[i] = 100.0F + (50.0F * (float)Math.sin(Math.TAU * i / corners));
        }
        FloatBuffer data = write(BlurArea.of(new Matrix3x2f(), 0.0F, 0.0F, 200.0F, 200.0F, BlurStyle.of(4.0F), null, ScissorShape.ofConvexPolygon(xs, ys)));

        assertEquals(BlurUniforms.MAX_CLIP_EDGES, vec4(data, 6)[3]);
        assertTrue(distanceToClipShape(data, 100.0F, 100.0F) < 0.0F);
    }

    private static FloatBuffer write(BlurArea area) {
        ByteBuffer buffer = ByteBuffer.allocateDirect(BlurUniforms.MAX_SIZE).order(ByteOrder.nativeOrder());
        new BlurUniforms.Composite(area, BlurKernel.resolve(4.0F, GUI_SCALE), GUI_SCALE, 800, TARGET_HEIGHT).write(buffer);
        return buffer.rewind().asFloatBuffer();
    }

    private static float[] vec4(FloatBuffer data, int index) {
        float[] vector = new float[4];
        data.get(index * 4, vector);
        return vector;
    }

    /** The same as clipCoverage in blur_composite.fsh, with a position in GUI units. */
    private static float distanceToClipShape(FloatBuffer data, float x, float y) {
        float distance = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < vec4(data, 6)[3]; i++) {
            float[] edge = vec4(data, 7 + i);
            distance = Math.max(distance, (float)((edge[0] * x * GUI_SCALE) + (edge[1] * (TARGET_HEIGHT - (y * GUI_SCALE))) + edge[2]));
        }
        return distance;
    }

}
