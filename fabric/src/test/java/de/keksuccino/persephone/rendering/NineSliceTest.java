package de.keksuccino.persephone.rendering;

import com.mojang.blaze3d.vertex.VertexConsumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class NineSliceTest {

    @Test
    void repeatsTheCenterAndCutsTheLastRepetition() {
        // Borders with 4 and 8 pixels leave 20 pixels for the center
        float[] columns = NineSlice.tiled(32, 32, 0, 8, 0, 4).getColumns(100.0F, 62.0F);
        assertPieces(columns, new float[][]{{100, 104, 0, 4}, {104, 124, 4, 24}, {124, 144, 4, 24}, {144, 154, 4, 14}, {154, 162, 24, 32}});
    }

    @Test
    void stretchesTheCenterAsOnePiece() {
        assertPieces(NineSlice.stretched(32, 32, 4, 0, 8, 0).getRows(100.0F, 62.0F), new float[][]{{100, 104, 0, 4}, {104, 154, 4, 24}, {154, 162, 24, 32}});
        // One repeated pixel looks the same as one stretched pixel
        assertPieces(NineSlice.tiled(3, 3, 1, 1, 1, 1).getColumns(0.0F, 500.0F), new float[][]{{0, 1, 0, 1}, {1, 499, 1, 2}, {499, 500, 2, 3}}, 3);
    }

    @Test
    void cutsBordersThatDoNotFitIntoTheArea() {
        assertPieces(NineSlice.tiled(32, 32, 0, 12, 0, 4).getColumns(0.0F, 8.0F), new float[][]{{0, 2, 0, 2}, {2, 8, 26, 32}});
    }

    @ParameterizedTest
    @CsvSource({"32,16,16", "32,500,500", "1,5,5", "2,1,1", "0,3,0", "32,-5,-7", "7,0,9"})
    void bordersAlwaysLeaveACenter(int textureSize, int startBorder, int endBorder) {
        NineSlice slice = NineSlice.tiled(textureSize, textureSize, startBorder, endBorder, endBorder, startBorder);
        assertTrue((slice.left() >= 0) && (slice.right() >= 0) && ((slice.left() + slice.right()) < slice.textureWidth()));
        assertTrue((slice.top() >= 0) && (slice.bottom() >= 0) && ((slice.top() + slice.bottom()) < slice.textureHeight()));
        float[] columns = slice.getColumns(10.0F, 50.0F);
        assertEquals(10.0F, columns[0]);
        assertEquals(60.0F, columns[columns.length - 3]);
    }

    @Test
    void everyVisiblePieceBecomesOneQuad() {
        NineSlice slice = NineSlice.tiled(32, 32, 0, 6, 6, 6);
        CountingConsumer consumer = new CountingConsumer();
        // Three visible columns, and only two rows because there is no border at the top
        new NineSliceRenderState(null, null, new org.joml.Matrix3x2f(), slice.getColumns(0.0F, 32.0F), slice.getRows(0.0F, 32.0F), -1, null, null).buildVertices(consumer);
        assertEquals(6 * 4, consumer.vertices);
    }

    private static void assertPieces(float[] pieces, float[][] expected) {
        assertPieces(pieces, expected, 32);
    }

    /** Ignores pieces without a size, because they don't get drawn. */
    private static void assertPieces(float[] pieces, float[][] expected, int textureSize) {
        int found = 0;
        for (int i = 0; i < pieces.length; i += NineSlice.VALUES_PER_PIECE) {
            if (pieces[i + 1] <= pieces[i]) continue;
            assertTrue(found < expected.length);
            for (int value = 0; value < 4; value++) {
                assertEquals(expected[found][value], pieces[i + value] * ((value < 2) ? 1 : textureSize), 1.0E-4F, "piece " + found + ", value " + value);
            }
            found++;
        }
        assertEquals(expected.length, found);
    }

    private static final class CountingConsumer implements VertexConsumer {

        private int vertices;

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            this.vertices++;
            return this;
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer setColor(int color) {
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer setUv3(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            return this;
        }

        @Override
        public VertexConsumer setLineWidth(float width) {
            return this;
        }

    }

}
