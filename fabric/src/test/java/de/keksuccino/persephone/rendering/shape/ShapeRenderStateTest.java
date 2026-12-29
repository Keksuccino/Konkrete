package de.keksuccino.persephone.rendering.shape;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import de.keksuccino.persephone.mixin.mixins.common.client.AccessorMixinBufferBuilder;
import de.keksuccino.persephone.rendering.transform.PoseUtils;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.resources.Identifier;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;
import org.junit.jupiter.api.Test;
import org.lwjgl.system.MemoryUtil;
import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class ShapeRenderStateTest {

    private static final float EPSILON = 1.0E-3F;
    private static final float NO_CLIP = Float.POSITIVE_INFINITY;
    private static final ShapeStyle WHITE = ShapeStyle.filled(-1);
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("persephone", "test");

    @Test
    void boundsAreExactlyTheShape() {
        ShapeRenderState left = create(at(20.0F, 15.0F), 20.0F, 10.0F, WHITE);
        ShapeRenderState right = create(at(40.0F, 15.0F), 20.0F, 10.0F, WHITE);
        assertEquals(new ScreenRectangle(10, 10, 20, 10), left.bounds());
        // Otherwise Minecraft would need its own draw call for every shape of a row
        assertFalse(left.bounds().intersects(right.bounds()));
    }

    @Test
    void quadHasOneMorePixelOnEverySide() {
        ShapeRenderState state = create(at(20.0F, 15.0F).scale(2.0F), 20.0F, 10.0F, WHITE);
        // 2 (GUI scale) * 2 (pose) pixels per unit
        assertQuad(state, -10.25F, -5.25F, 10.25F, 5.25F);
    }

    @Test
    void extraPixelIsMeasuredOnTheScreen() {
        Matrix3x2f pose = at(50.0F, 50.0F);
        PoseUtils.rotateAndTilt(pose, 0.0F, 0.0F, 33.0F, 40.0F, 60.0F);
        ShapeRenderState state = create(pose, 20.0F, 10.0F, WHITE);
        // The GUI scale is 2, so a pixel is half a unit of the screen
        assertEquals(0.5F, distanceToLine(pose, state.left(), 0.0F, -10.0F, -5.0F, -10.0F, 5.0F), EPSILON);
        assertEquals(0.5F, distanceToLine(pose, 0.0F, state.bottom(), -10.0F, 5.0F, 10.0F, 5.0F), EPSILON);
    }

    @Test
    void mirroredShapesAreVisible() {
        ShapeRenderState state = create(at(20.0F, 15.0F).scale(-1.0F, 1.0F), 20.0F, 10.0F, WHITE);
        assertEquals(new ScreenRectangle(10, 10, 20, 10), state.bounds());
        assertQuad(state, -10.5F, -5.5F, 10.5F, 5.5F);
    }

    @Test
    void shapesWithoutAnAreaOnTheScreenGetSkipped() {
        Matrix3x2f fromTheSide = at(20.0F, 15.0F);
        PoseUtils.rotateAndTilt(fromTheSide, 0.0F, 0.0F, 0.0F, 90.0F, 0.0F);
        assertNull(create(fromTheSide, 20.0F, 10.0F, WHITE));
        assertNull(create(at(20.0F, 15.0F).scale(0.0F), 20.0F, 10.0F, WHITE));
        assertNull(create(at(20.0F, 15.0F).scale(Float.NaN), 20.0F, 10.0F, WHITE));
    }

    @Test
    void invisibleTintsGetSkipped() {
        assertNull(ShapeRenderState.create(at(20.0F, 15.0F), 20.0F, 10.0F, -NO_CLIP, -NO_CLIP, NO_CLIP, NO_CLIP, WHITE, 0x00FFFFFF, TextureSetup.noTexture(), 2.0F, null));
    }

    @Test
    void shadowMakesTheQuadAndTheBoundsBigger() {
        ShapeRenderState state = create(at(50.0F, 50.0F), 20.0F, 10.0F, WHITE.withShadow(0xFF000000, 4.0F, 3.0F, -1.0F, 1.0F));
        assertEquals(2.0F, state.shadowDeviation());
        // Reaches 2 * 2.6458 + 1 units over the edges, moved by the offset
        assertQuad(state, -13.7916F, -12.7916F, 19.7916F, 10.7916F);
        assertEquals(new ScreenRectangle(36, 37, 34, 24), state.bounds());
    }

    @Test
    void smallShadowsDontMakeTheQuadSmaller() {
        ShapeRenderState state = create(at(50.0F, 50.0F), 20.0F, 10.0F, WHITE.withShadow(0xFF000000, 0.0F, 1.0F, 0.0F, -3.0F));
        assertQuad(state, -10.5F, -5.5F, 10.5F, 5.5F);
    }

    @Test
    void clipAreaCutsTheQuadExactly() {
        ShapeRenderState state = ShapeRenderState.create(at(20.0F, 15.0F), 20.0F, 10.0F, -NO_CLIP, -2.3F, 4.2F, NO_CLIP, WHITE, -1, TextureSetup.noTexture(), 2.0F, null);
        assertNotNull(state);
        assertQuad(state, -10.5F, -2.3F, 4.2F, 5.5F);
        assertEquals(new ScreenRectangle(10, 12, 15, 8), state.bounds());
    }

    @Test
    void shapesOutsideOfTheClipAreaOrTheScissorGetSkipped() {
        assertNull(ShapeRenderState.create(at(20.0F, 15.0F), 20.0F, 10.0F, 10.0F, -NO_CLIP, NO_CLIP, NO_CLIP, WHITE, -1, TextureSetup.noTexture(), 2.0F, null));
        assertNull(ShapeRenderState.create(at(20.0F, 15.0F), 20.0F, 10.0F, 3.0F, -NO_CLIP, 2.0F, NO_CLIP, WHITE, -1, TextureSetup.noTexture(), 2.0F, null));
        assertNull(ShapeRenderState.create(at(20.0F, 15.0F), 20.0F, 10.0F, -NO_CLIP, -NO_CLIP, NO_CLIP, NO_CLIP, WHITE, -1, TextureSetup.noTexture(), 2.0F, new ScreenRectangle(30, 0, 50, 50)));
    }

    @Test
    void keepsTheScissorObject() {
        // The shape of scissors in rotated poses belongs to the object
        ScreenRectangle scissor = new ScreenRectangle(0, 0, 15, 50);
        ShapeRenderState state = ShapeRenderState.create(at(20.0F, 15.0F), 20.0F, 10.0F, -NO_CLIP, -NO_CLIP, NO_CLIP, NO_CLIP, WHITE, -1, TextureSetup.noTexture(), 2.0F, scissor);
        assertNotNull(state);
        assertSame(scissor, state.scissorArea());
        assertEquals(new ScreenRectangle(10, 10, 5, 10), state.bounds());
    }

    @Test
    void writesAllVerticesInTheVertexFormat() {
        ShapeStyle style = ShapeStyle.filled(0).withGradient(0xFF010203, 0xFF040506, 0xFF070809, 0x800A0B0C).withCorners(new CornerRadii(1.0F, 2.0F, 3.0F, 99.0F)).withOutline(1.5F, 0xFF0D0E0F).withShadow(0xFF101112, 4.0F, 1.0F, 2.0F, 3.0F);
        VertexMemory plain = new VertexMemory(ShapePipelines.PLAIN_FORMAT);
        ShapeRenderState state = create(at(20.0F, 15.0F), 20.0F, 10.0F, style);
        state.buildVertices(plain.consumer);
        assertSame(ShapePipelines.PLAIN, state.pipeline());
        float[][] corners = {{state.left(), state.top()}, {state.left(), state.bottom()}, {state.right(), state.bottom()}, {state.right(), state.top()}};
        for (int vertex = 0; vertex < 4; vertex++) {
            assertArrayEquals(new float[]{20.0F + corners[vertex][0], 15.0F + corners[vertex][1], 0.0F}, plain.floats(vertex, "Position", 3));
            assertArrayEquals(corners[vertex], plain.floats(vertex, "ShapePosition", 2));
            assertArrayEquals(new float[]{10.0F, 5.0F, 1.5F, 0.0F}, plain.floats(vertex, "ShapeInfo", 4));
            assertArrayEquals(new float[]{1.0F, 2.0F, 3.0F, 5.0F}, plain.floats(vertex, "ShapeDetails", 4));
            assertArrayEquals(new float[]{1.0F, 2.0F, 2.0F, 3.0F}, plain.floats(vertex, "ShadowInfo", 4));
            assertArrayEquals(new byte[]{1, 2, 3, -1}, plain.bytes(vertex, "FillTopLeft"));
            assertArrayEquals(new byte[]{4, 5, 6, -1}, plain.bytes(vertex, "FillTopRight"));
            assertArrayEquals(new byte[]{7, 8, 9, -1}, plain.bytes(vertex, "FillBottomRight"));
            assertArrayEquals(new byte[]{10, 11, 12, -128}, plain.bytes(vertex, "FillBottomLeft"));
            assertArrayEquals(new byte[]{13, 14, 15, -1}, plain.bytes(vertex, "OutlineColor"));
            assertArrayEquals(new byte[]{16, 17, 18, -1}, plain.bytes(vertex, "ShadowColor"));
        }
        assertEquals(4, plain.vertices);
    }

    @Test
    void texturedShapesHaveTheirOwnFormat() {
        VertexMemory textured = new VertexMemory(ShapePipelines.TEXTURED_FORMAT);
        ShapeRenderState state = create(at(20.0F, 15.0F), 20.0F, 10.0F, ShapeStyle.textured(TEXTURE).withTexture(TEXTURE, 0.75F, 0.25F, 0.5F, 1.0F).withArc(0.0F, 90.0F));
        state.buildVertices(textured.consumer);
        assertSame(ShapePipelines.TEXTURED, state.pipeline());
        for (int vertex = 0; vertex < 4; vertex++) {
            assertArrayEquals(new float[]{0.75F, 0.25F, 0.5F, 1.0F}, textured.floats(vertex, "TextureRegion", 4));
            assertArrayEquals(new float[]{(float)Math.toRadians(45.0D), (float)Math.toRadians(45.0D), 0.0F, 0.0F}, textured.floats(vertex, "ShapeDetails", 4), EPSILON);
        }
    }

    @Test
    void outlineIsMarkedIfItIsTheOnlyVisiblePart() {
        assertEquals(-2.0F, writeInfo(ShapeStyle.outlined(2.0F, -1).withEllipse())[2]);
        assertEquals(2.0F, writeInfo(ShapeStyle.outlined(2.0F, -1).withFill(-1))[2]);
        assertEquals(2.0F, writeInfo(ShapeStyle.outlined(2.0F, -1).withEllipse())[3]);
    }

    @Test
    void opacityAndShaderColorTintAllColors() {
        ShapeStyle style = ShapeStyle.filled(0xFFFFFFFF).withOutline(1.0F, 0xFFFFFFFF).withShadow(0xFFFFFFFF, 1.0F, 0.0F, 0.0F).withOpacity(0.5F);
        ShapeRenderState state = ShapeRenderState.create(at(20.0F, 15.0F), 20.0F, 10.0F, -NO_CLIP, -NO_CLIP, NO_CLIP, NO_CLIP, style, 0xFFFF0000, TextureSetup.noTexture(), 2.0F, null);
        assertNotNull(state);
        VertexMemory memory = new VertexMemory(ShapePipelines.PLAIN_FORMAT);
        state.buildVertices(memory.consumer);
        for (String color : new String[]{"FillTopLeft", "FillTopRight", "FillBottomRight", "FillBottomLeft", "OutlineColor", "ShadowColor"}) assertArrayEquals(new byte[]{-1, 0, 0, (byte)128}, memory.bytes(0, color));
    }

    private static float[] writeInfo(ShapeStyle style) {
        VertexMemory memory = new VertexMemory(ShapePipelines.PLAIN_FORMAT);
        create(at(20.0F, 15.0F), 20.0F, 10.0F, style).buildVertices(memory.consumer);
        return memory.floats(0, "ShapeInfo", 4);
    }

    private static Matrix3x2f at(float centerX, float centerY) {
        return new Matrix3x2f().translate(centerX, centerY);
    }

    private static ShapeRenderState create(Matrix3x2f pose, float width, float height, ShapeStyle style) {
        return ShapeRenderState.create(pose, width, height, -NO_CLIP, -NO_CLIP, NO_CLIP, NO_CLIP, style, -1, TextureSetup.noTexture(), 2.0F, null);
    }

    private static void assertQuad(ShapeRenderState state, float left, float top, float right, float bottom) {
        assertArrayEquals(new float[]{left, top, right, bottom}, new float[]{state.left(), state.top(), state.right(), state.bottom()}, EPSILON);
    }

    private static float distanceToLine(Matrix3x2f pose, float x, float y, float lineX1, float lineY1, float lineX2, float lineY2) {
        Vector2f point = pose.transformPosition(new Vector2f(x, y));
        Vector2f start = pose.transformPosition(new Vector2f(lineX1, lineY1));
        Vector2f direction = pose.transformPosition(new Vector2f(lineX2, lineY2)).sub(start).normalize();
        point.sub(start);
        return Math.abs((point.x * direction.y) - (point.y * direction.x));
    }

    /**
     * Stands in for the {@code BufferBuilder} of the GUI renderer, which only implements the accessor in the running game.
     */
    private static final class VertexMemory {

        private final VertexFormat format;
        private final ByteBuffer buffer;
        private final VertexConsumer consumer;
        private int vertices = 0;

        private VertexMemory(VertexFormat format) {
            this.format = format;
            this.buffer = ByteBuffer.allocateDirect(format.getVertexSize() * 4).order(ByteOrder.nativeOrder());
            this.consumer = (VertexConsumer)Proxy.newProxyInstance(ShapeRenderStateTest.class.getClassLoader(), new Class<?>[]{VertexConsumer.class, AccessorMixinBufferBuilder.class}, (proxy, method, arguments) -> switch (method.getName()) {
                case "addVertex" -> {
                    int offset = this.vertices++ * format.getVertexSize();
                    for (int i = 0; i < 3; i++) this.buffer.putFloat(offset + (i * 4), (float)arguments[i]);
                    yield proxy;
                }
                case "get_vertexPointer_Persephone" -> MemoryUtil.memAddress(this.buffer, (this.vertices - 1) * format.getVertexSize());
                default -> throw new UnsupportedOperationException(method.getName());
            });
        }

        private float[] floats(int vertex, String attribute, int count) {
            float[] values = new float[count];
            for (int i = 0; i < count; i++) values[i] = this.buffer.getFloat(this.offset(vertex, attribute) + (i * 4));
            return values;
        }

        private byte[] bytes(int vertex, String attribute) {
            byte[] values = new byte[4];
            this.buffer.get(this.offset(vertex, attribute), values);
            return values;
        }

        private int offset(int vertex, String attribute) {
            return (vertex * this.format.getVertexSize()) + this.format.getElement(attribute).offset();
        }

    }

}
