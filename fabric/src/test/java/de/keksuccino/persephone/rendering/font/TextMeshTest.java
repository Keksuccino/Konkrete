package de.keksuccino.persephone.rendering.font;

import net.minecraft.client.gui.TextAlignment;
import org.joml.Matrix3x2f;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextMeshTest {

    private static final float TOLERANCE = 1.0E-2F;
    private static final int WHITE = 0xFFFFFFFF;

    private final TestFonts.Environment environment = new TestFonts.Environment();
    private final SmoothFont font = TestFonts.font(this.environment, builder -> builder, TestFonts.BASE, TestFonts.COLOR_EMOJI);
    private final TextMesh mesh = new TextMesh(new Random(42L));
    private final MeshParameters parameters = new MeshParameters();
    private final Matrix3x2f pose = new Matrix3x2f();

    @BeforeEach
    void setUp() {
        this.pose.translate(3.3F, 1.7F).scale(1.25F);
    }

    @ParameterizedTest
    @ValueSource(floats = {1.0F, 2.0F, 2.7F, 4.0F})
    void everyGlyphIsExactlyOnThePixelsOfTheScreen(float guiScale) {
        TextMesh.Batch batch = this.build("§nHello§r 😀", guiScale, false, 0.0F);
        float[] quads = batch.copyQuads();
        assertEquals(7 * TextMesh.FLOATS_PER_QUAD, quads.length, "5 letters, an emoji and a line");
        for (int i = 0; i < quads.length; i += TextMesh.FLOATS_PER_QUAD) {
            float[] pixels = new float[4];
            for (int axis = 0; axis < 4; axis++) {
                pixels[axis] = ((quads[i + axis] * this.pose.m00) + (((axis % 2) == 0) ? this.pose.m20 : this.pose.m21)) * guiScale;
                assertEquals(Math.round(pixels[axis]), pixels[axis], TOLERANCE);
            }
            // Every pixel of the texture is one pixel of the screen. The line only uses a single pixel of the texture.
            if (i < (6 * TextMesh.FLOATS_PER_QUAD)) assertEquals((quads[i + 6] - quads[i + 4]) * 1024.0F, pixels[2] - pixels[0], TOLERANCE);
        }
    }

    /**
     * The lines of a text start at different fractions of a pixel.
     */
    @ParameterizedTest
    @ValueSource(floats = {1.0F, 2.0F, 3.0F})
    void underlinesHaveTheSameDistanceInEveryLine(float guiScale) {
        this.parameters.setPose(new Matrix3x2f(), guiScale);
        this.parameters.setText(0.0F, 0.13F, 8.0F, this.font.getLineHeight(8.0F), this.font.getBaseline(8.0F), TextAlignment.LEFT, WHITE, false, 0.0F, 0);
        this.mesh.begin(this.parameters, 0L);
        this.mesh.addText(TestFonts.layout(this.font, "§nH\n".repeat(20).stripTrailing()), this.font);
        float[] quads = this.mesh.batch(0).copyQuads();
        assertEquals(40 * TextMesh.FLOATS_PER_QUAD, quads.length);
        for (int line = 0; line < 20; line++) {
            float letterBottom = quads[(line * TextMesh.FLOATS_PER_QUAD) + 3] - (GlyphRasterizer.PADDING / guiScale);
            float underlineTop = quads[((20 + line) * TextMesh.FLOATS_PER_QUAD) + 1];
            assertEquals(1.0F, underlineTop - letterBottom, TOLERANCE, "line " + line);
        }
    }

    @ParameterizedTest
    @ValueSource(floats = {-10.0F, 0.0F, 7.0F})
    void centeredLinesHaveTheirLettersInTheMiddle(float yOffset) {
        SmoothFont font = TestFonts.font(this.environment, builder -> builder.yOffset(yOffset).lineHeightOffset(yOffset), TestFonts.BASE);
        for (float size : new float[]{8.0F, 10.0F, 23.0F}) {
            this.parameters.setPose(new Matrix3x2f(), 8.0F);
            this.parameters.setText(0.0F, font.getCenteredLineY(50.0F, size), size, font.getLineHeight(size), font.getBaseline(size), TextAlignment.LEFT, WHITE, false, 0.0F, 0);
            this.mesh.begin(this.parameters, 0L);
            this.mesh.addText(TestFonts.layout(font, "H"), font);
            assertEquals(50.0F, (this.mesh.batch(0).minY() + this.mesh.batch(0).maxY()) / 2.0F, 0.13F);
        }
        // The upper case letters of Minecraft's font fill the first 7 rows
        assertEquals(50.0F - 3.5F, new SmoothFont(null, this.environment).getCenteredLineY(50.0F, 10.0F));
    }

    /**
     * The line above the N is a glyph of its own, which has to be higher than above small letters.
     */
    @Test
    void marksAreAsHighAsTheirLetter() {
        for (float angle : new float[]{0.0F, 0.5F}) {
            this.pose.rotate(angle);
            float[] low = this.build("n\u0304", 4.0F, false, 0.0F).copyQuads();
            float[] high = this.build("N\u0304", 4.0F, false, 0.0F).copyQuads();
            assertEquals(2 * TextMesh.FLOATS_PER_QUAD, high.length);
            int mark = TextMesh.FLOATS_PER_QUAD;
            assertEquals(low[mark + 3] - low[mark + 1], high[mark + 3] - high[mark + 1], 0.3F, "both have the same line");
            assertTrue(high[mark + 1] < (low[mark + 1] - 1.0F), "but not at the same height");
            assertTrue(high[mark + 3] < (high[1] + 1.0F), "above the letter");
        }
    }

    @Test
    void rotatedTextKeepsItsSize() {
        TextMesh.Batch straight = this.build("Hello", 2.0F, false, 0.0F);
        float width = straight.maxX() - straight.minX();
        this.pose.rotate(0.5F);
        TextMesh.Batch rotated = this.build("Hello", 2.0F, false, 0.0F);
        assertEquals(width, rotated.maxX() - rotated.minX(), 1.0F);
    }

    @Test
    void textWithShadowOnlyNeedsOneBatch() {
        TextMesh.Batch batch = this.build("ab", 2.0F, true, 1.0F);
        int[] colors = batch.copyColors();
        // Shadow, outline and text, in this order
        assertEquals(6, colors.length);
        assertEquals(0xFF3F3F3F, colors[1]);
        assertEquals(0xFF112233, colors[3]);
        assertEquals(WHITE, colors[5]);
    }

    @Test
    void obfuscatedTextFitsToItsShadow() {
        float[] quads = this.build("§kaaaaaaaa", 2.0F, true, 0.0F).copyQuads();
        int half = quads.length / 2;
        for (int i = 0; i < half; i += TextMesh.FLOATS_PER_QUAD) {
            // Same size of the texture means same letter here, because the shadow can be moved by a part of a pixel
            assertEquals(quads[i + 7] - quads[i + 5], quads[half + i + 7] - quads[half + i + 5], 1.5F / 1024.0F);
        }
        assertNotEquals(quads[half + 4], this.build("§kaaaaaaaa", 2.0F, true, 0.0F).copyQuads()[half + 4]);
    }

    @Test
    void obfuscatedCharactersStayInTheSpaceOfTheRealOnes() {
        float advance = TestFonts.layout(this.font, "mm").glyphX[1] * 10.0F;
        for (int i = 0; i < 20; i++) {
            float[] quads = this.build("§kmmmmmmmm", 2.0F, false, 0.0F).copyQuads();
            for (int quad = 0; quad < 8; quad++) {
                int start = quad * TextMesh.FLOATS_PER_QUAD;
                assertEquals(5.3F + ((quad + 0.5F) * advance), (quads[start] + quads[start + 2]) / 2.0F, 0.6F);
            }
        }
    }

    @Test
    void alignmentMovesEveryLine() {
        GlyphLayout layout = TestFonts.layout(this.font, "wwww\nw");
        this.parameters.setPose(new Matrix3x2f(), 4.0F);
        this.parameters.setText(100.0F, 0.0F, 10.0F, 10.0F, 7.0F, TextAlignment.CENTER, WHITE, false, 0.0F, 0);
        this.mesh.begin(this.parameters, 0L);
        this.mesh.addText(layout, this.font);
        float[] quads = this.mesh.batch(0).copyQuads();
        int last = quads.length - TextMesh.FLOATS_PER_QUAD;
        assertEquals(100.0F, (quads[0] + quads[last - TextMesh.FLOATS_PER_QUAD + 2]) / 2.0F, 0.5F);
        assertEquals(100.0F, (quads[last] + quads[last + 2]) / 2.0F, 0.5F);
    }

    @Test
    void onlyVisibleLinesGetDrawn() {
        GlyphLayout layout = TestFonts.layout(this.font, "a\n".repeat(1000));
        this.parameters.setPose(new Matrix3x2f().translate(0.0F, -4000.0F), 2.0F);
        this.parameters.setText(0.0F, 0.0F, 10.0F, 10.0F, 7.0F, TextAlignment.LEFT, WHITE, false, 0.0F, 0);
        assertTrue(TextPainter.limitToVisibleLines(this.parameters, layout.lineCount, 0.0F, 50.0F));
        this.mesh.begin(this.parameters, 0L);
        this.mesh.addText(layout, this.font);
        int glyphs = this.mesh.batch(0).copyColors().length;
        assertTrue((glyphs >= 5) && (glyphs <= 9), glyphs + " lines");
        assertFalse(TextPainter.limitToVisibleLines(this.parameters, layout.lineCount, -5000.0F, -4500.0F));
        assertFalse(TextPainter.limitToVisibleLines(this.parameters, layout.lineCount, 7000.0F, 7050.0F));
    }

    @Test
    void unchangedTextGetsReusedUntilItsTextureIsGone() {
        this.build("Hello", 2.0F, false, 0.0F);
        GlyphAtlas.Page page = this.mesh.batch(0).page();
        MeshCache cache = new MeshCache(this.parameters, new TextRenderState[0], new GlyphAtlas.Page[]{page}, 0L);
        assertSame(cache, MeshCache.find(cache, this.parameters, 0L));
        this.parameters.color = 0xFF00FF00;
        assertNull(MeshCache.find(cache, this.parameters, 0L));
        this.parameters.color = WHITE;
        this.parameters.m20 += 0.25F;
        assertNull(MeshCache.find(cache, this.parameters, 0L));
        this.parameters.m20 -= 0.25F;
        assertSame(cache, MeshCache.find(cache, this.parameters, 0L));
        this.font.unload();
        assertNull(MeshCache.find(cache, this.parameters, 0L));
    }

    @Test
    void sameTextAtMultiplePlacesGetsReused() {
        MeshCache left = this.createCache(1.0F, 0L);
        MeshCache right = this.createCache(2.0F, 0L);
        right.addTo(left);
        this.parameters.x = 1.0F;
        assertSame(left, MeshCache.find(right, this.parameters, 1L));
        // The right one moves now, so its old place isn't needed anymore
        MeshCache moved = this.createCache(3.0F, 1L);
        moved.addTo(right);
        this.parameters.x = 2.0F;
        assertNull(MeshCache.find(moved, this.parameters, 1L));
        this.parameters.x = 1.0F;
        assertSame(left, MeshCache.find(moved, this.parameters, 1L));
    }

    @Test
    void iconsFillTheirArea() {
        SmoothFont icons = TestFonts.font(TestFonts.MATERIAL_ICONS);
        FontFamily family = icons.family();
        assertNotNull(family);
        IconGlyph stop = family.findIcon(0xE047);
        assertNotNull(stop);
        this.parameters.setPose(new Matrix3x2f(), 3.0F);
        this.parameters.setIcon(10.0F, 20.0F, 16.0F, 30.0F, WHITE, false);
        this.mesh.begin(this.parameters, 0L);
        this.mesh.addIcon(family, stop);
        float[] quad = this.mesh.batch(0).copyQuads();
        float border = GlyphRasterizer.PADDING / 3.0F;
        assertEquals(10.0F, quad[0] + border, TOLERANCE);
        assertEquals(26.0F, quad[2] - border, TOLERANCE);
        assertEquals(27.0F, quad[1] + border, TOLERANCE);
        assertEquals(43.0F, quad[3] - border, TOLERANCE);
    }

    private MeshCache createCache(float x, long nowNanos) {
        this.parameters.x = x;
        return new MeshCache(this.parameters, new TextRenderState[0], new GlyphAtlas.Page[0], nowNanos);
    }

    private TextMesh.Batch build(String text, float guiScale, boolean shadow, float outline) {
        this.parameters.setPose(this.pose, guiScale);
        this.parameters.setText(5.3F, 7.1F, 10.0F, 10.0F, 7.0F, TextAlignment.LEFT, WHITE, shadow, outline, 0xFF112233);
        this.mesh.begin(this.parameters, 0L);
        this.mesh.addText(TestFonts.layout(this.font, text), this.font);
        assertEquals(1, this.mesh.batchCount());
        return this.mesh.batch(0);
    }

}
