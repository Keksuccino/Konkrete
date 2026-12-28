package de.keksuccino.persephone.rendering.font;

import org.jetbrains.annotations.NotNull;
import java.awt.Font;
import java.awt.font.LineMetrics;

/**
 * The metrics of a font at its base size, already with all corrections of its {@link FontConfig}. They grow linearly with the text size.
 *
 * @param baseline the distance from the top of a line to the baseline
 * @param capHeightEm the height of upper case letters compared to the text size
 * @param xHeightEm the height of lower case letters like "x" compared to the text size
 */
record FontMetrics(float baseSize, float lineHeight, float baseline, float ascent, float descent, float underlineOffset, float underlineThickness, float strikethroughOffset, float strikethroughThickness, float capHeightEm, float xHeightEm) {

    @NotNull
    static FontMetrics measure(@NotNull LoadedFace face, @NotNull FontConfig config) {
        float baseSize = config.baseSize();
        LineMetrics metrics = face.font().deriveFont(Font.PLAIN, baseSize).getLineMetrics("Hg", LoadedFace.RENDER_CONTEXT);
        float lineHeight = Math.max(1.0F, metrics.getAscent() + metrics.getDescent());
        float scale = (config.lineHeight() > 0.0F) ? (config.lineHeight() / lineHeight) : 1.0F;
        float ascent = metrics.getAscent() * scale;
        return new FontMetrics(baseSize, Math.max(1.0F, (lineHeight * scale) + config.lineHeightOffset()), ascent + config.yOffset(), ascent, metrics.getDescent() * scale,
                metrics.getUnderlineOffset() * scale, metrics.getUnderlineThickness() * scale, metrics.getStrikethroughOffset() * scale, metrics.getStrikethroughThickness() * scale,
                measureHeight(face, "H"), measureHeight(face, "x"));
    }

    private static float measureHeight(@NotNull LoadedFace face, @NotNull String letter) {
        return (float)face.layoutFont(FontVariant.PLAIN.ordinal()).createGlyphVector(LoadedFace.RENDER_CONTEXT, letter).getVisualBounds().getHeight() / LoadedFace.LAYOUT_SIZE;
    }

    float lineHeight(float size) {
        return this.scale(this.lineHeight, size);
    }

    float baseline(float size) {
        return this.scale(this.baseline, size);
    }

    float ascent(float size) {
        return this.scale(this.ascent, size);
    }

    float descent(float size) {
        return this.scale(this.descent, size);
    }

    float capHeight(float size) {
        return this.capHeightEm * size;
    }

    float xHeight(float size) {
        return this.xHeightEm * size;
    }

    float underlineOffset(float size) {
        return this.scale(this.underlineOffset, size);
    }

    /** Never thinner than one GUI unit, because lines would nearly disappear at small GUI scales. */
    float underlineThickness(float size) {
        return Math.max(1.0F, this.scale(this.underlineThickness, size));
    }

    float strikethroughOffset(float size) {
        return this.scale(this.strikethroughOffset, size);
    }

    /** Never thinner than one GUI unit, because lines would nearly disappear at small GUI scales. */
    float strikethroughThickness(float size) {
        return Math.max(1.0F, this.scale(this.strikethroughThickness, size));
    }

    private float scale(float value, float size) {
        return value * (size / this.baseSize);
    }

}
