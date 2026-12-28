package de.keksuccino.persephone.rendering.font;

import de.keksuccino.persephone.rendering.DrawableColor;
import de.keksuccino.persephone.rendering.GuiElements;
import de.keksuccino.persephone.window.GuiScale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import java.util.Random;

/**
 * Draws laid out text and icons to the GUI.
 */
final class TextPainter {

    private static final TextMesh MESH = new TextMesh(new Random());
    private static final MeshParameters PARAMETERS = new MeshParameters();

    private TextPainter() {
    }

    /**
     * @param font the font the layout belongs to
     * @param x the left side, the center or the right side of the text, depending on the alignment
     * @param y the top of the first line
     */
    static void drawText(@NotNull GuiGraphicsExtractor graphics, @NotNull SmoothFont font, @NotNull GlyphLayout layout, float x, float y, int color, float size, float lineSpacing, @NotNull TextAlignment alignment, boolean shadow, float outlineWidth, int outlineColor) {
        if ((layout.lineCount == 0) || !(size > 0.0F) || ((color >>> 24) == 0)) return;
        FontMetrics metrics = font.metrics();
        for (SmoothFont usedFont : layout.fonts) {
            usedFont.markUsed();
        }
        // Text that fades out takes its outline with it
        int visibleOutlineColor = (outlineWidth > 0.0F) ? DrawableColor.multiplyOpacity(outlineColor, (color >>> 24) / 255.0F) : 0;
        float visibleOutlineWidth = ((visibleOutlineColor >>> 24) != 0) ? outlineWidth : 0.0F;
        PARAMETERS.setPose(graphics.pose(), (float)GuiScale.get());
        PARAMETERS.setText(x, y, size, metrics.lineHeight(size) + lineSpacing, metrics.baseline(size), alignment, color, shadow, visibleOutlineWidth, visibleOutlineColor);
        ScreenRectangle scissor = GuiElements.getScissor(graphics);
        if ((scissor != null) && !limitToVisibleLines(PARAMETERS, layout.lineCount, scissor.top(), scissor.bottom())) return;
        if (layout.hasSmoothParts()) {
            MeshCache cache = MeshCache.find(layout.cache, PARAMETERS, FontLifecycle.frameNanos());
            if (cache == null) {
                MESH.begin(PARAMETERS, FontLifecycle.frameNanos());
                MESH.addText(layout, font);
                cache = createCache(graphics, scissor);
                if (!layout.animated) {
                    cache.addTo(layout.cache);
                    layout.cache = cache;
                }
            }
            submit(graphics, cache, scissor);
        }
        for (GlyphLayout.MinecraftRun run : layout.minecraftRuns) {
            if ((run.line() < PARAMETERS.firstLine) || (run.line() > PARAMETERS.lastLine)) continue;
            float runX = x + TextMesh.getAlignmentOffset(alignment, layout.lineWidths[run.line()] * size) + (run.x() * size);
            float runY = y + (run.line() * PARAMETERS.lineHeight) + PARAMETERS.baseline - (MinecraftFont.BASELINE * (size / MinecraftFont.PIXEL_SIZE));
            drawMinecraftRun(graphics, run, runX, runY, visibleOutlineWidth, visibleOutlineColor, size, color, shadow);
        }
    }

    private static void drawMinecraftRun(@NotNull GuiGraphicsExtractor graphics, @NotNull GlyphLayout.MinecraftRun run, float x, float y, float outlineWidth, int outlineColor, float size, int color, boolean shadow) {
        Matrix3x2f pose = graphics.pose();
        // Pixelated text gets blurry or has pixels with different sizes if it isn't exactly on the pixels of the screen
        if ((pose.m01() == 0.0F) && (pose.m10() == 0.0F)) {
            x = roundToPixel(x, pose.m00() * PARAMETERS.guiScale, pose.m20() * PARAMETERS.guiScale);
            y = roundToPixel(y, pose.m11() * PARAMETERS.guiScale, pose.m21() * PARAMETERS.guiScale);
        }
        if (outlineWidth > 0.0F) MinecraftFont.drawOutline(graphics, run.text(), x, y, size, outlineColor, outlineWidth);
        MinecraftFont.draw(graphics, run.text(), x, y, size, color, shadow);
    }

    private static float roundToPixel(float coordinate, float pixelScale, float pixelTranslation) {
        return (pixelScale != 0.0F) ? ((Math.round((coordinate * pixelScale) + pixelTranslation) - pixelTranslation) / pixelScale) : coordinate;
    }

    /**
     * Leaves out all lines above and below the visible area, because long texts in scroll areas can have thousands of them.
     *
     * @param top the top of the visible area on the screen
     * @return false if none of the lines is visible
     */
    static boolean limitToVisibleLines(@NotNull MeshParameters parameters, int lineCount, float top, float bottom) {
        // Only possible if lines on the screen are horizontal and below each other
        if ((parameters.m01 != 0.0F) || (parameters.m10 != 0.0F) || !(parameters.m11 > 0.0F) || !(parameters.lineHeight > 0.0F)) return true;
        // Letters, shadows and outlines can be outside of their line
        float margin = parameters.size + parameters.outlineWidth;
        float localTop = ((top - parameters.m21) / parameters.m11) - parameters.y - margin;
        float localBottom = ((bottom - parameters.m21) / parameters.m11) - parameters.y + margin;
        parameters.firstLine = Math.max(0, Mth.floor(localTop / parameters.lineHeight));
        parameters.lastLine = Math.min(lineCount - 1, Mth.floor(localBottom / parameters.lineHeight));
        return parameters.firstLine <= parameters.lastLine;
    }

    /**
     * Draws a single character so its visible part fills the area as much as possible.
     */
    static void drawIcon(@NotNull GuiGraphicsExtractor graphics, @NotNull FontFamily family, @NotNull IconGlyph icon, float x, float y, float width, float height, int color, boolean shadow) {
        if (!(width > 0.0F) || !(height > 0.0F) || ((color >>> 24) == 0)) return;
        PARAMETERS.setPose(graphics.pose(), (float)GuiScale.get());
        PARAMETERS.setIcon(x, y, width, height, color, shadow);
        ScreenRectangle scissor = GuiElements.getScissor(graphics);
        MeshCache cache = MeshCache.find(icon.cache, PARAMETERS, FontLifecycle.frameNanos());
        if (cache == null) {
            MESH.begin(PARAMETERS, FontLifecycle.frameNanos());
            MESH.addIcon(family, icon);
            cache = createCache(graphics, scissor);
            cache.addTo(icon.cache);
            icon.cache = cache;
        }
        submit(graphics, cache, scissor);
    }

    @NotNull
    private static MeshCache createCache(@NotNull GuiGraphicsExtractor graphics, @Nullable ScreenRectangle scissor) {
        TextRenderState[] states = new TextRenderState[MESH.batchCount()];
        GlyphAtlas.Page[] pages = new GlyphAtlas.Page[states.length];
        for (int i = 0; i < states.length; i++) {
            TextMesh.Batch batch = MESH.batch(i);
            pages[i] = batch.page();
            states[i] = TextRenderState.create(graphics.pose(), batch.page().texture().setup(), batch, scissor);
        }
        return new MeshCache(PARAMETERS, states, pages, FontLifecycle.frameNanos());
    }

    private static void submit(@NotNull GuiGraphicsExtractor graphics, @NotNull MeshCache cache, @Nullable ScreenRectangle scissor) {
        for (int i = 0; i < cache.stateCount(); i++) {
            GuiElements.add(graphics, cache.state(i, scissor));
        }
    }

}
