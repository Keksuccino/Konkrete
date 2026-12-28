package de.keksuccino.persephone.rendering.font;

import net.minecraft.client.gui.TextAlignment;
import org.jetbrains.annotations.NotNull;
import org.joml.Matrix3x2fc;

/**
 * Everything besides the layout that changes how a {@link TextMesh} looks. Gets reused, so drawing the same thing again in the next frame doesn't have to allocate anything to find out that nothing changed.
 */
final class MeshParameters {

    float m00;
    float m01;
    float m10;
    float m11;
    float m20;
    float m21;
    float guiScale;
    float x;
    float y;
    /** The text size, or the width of an icon. */
    float size;
    /** The distance between two lines, or the height of an icon. */
    float lineHeight;
    /** The distance from the top of a line to its baseline. */
    float baseline;
    @NotNull
    TextAlignment alignment = TextAlignment.LEFT;
    int color;
    boolean shadow;
    float outlineWidth;
    int outlineColor;
    /** Lines outside of this range aren't visible. */
    int firstLine;
    int lastLine;

    void setPose(@NotNull Matrix3x2fc pose, float guiScale) {
        this.m00 = pose.m00();
        this.m01 = pose.m01();
        this.m10 = pose.m10();
        this.m11 = pose.m11();
        this.m20 = pose.m20();
        this.m21 = pose.m21();
        this.guiScale = ((guiScale > 0.0F) && Float.isFinite(guiScale)) ? guiScale : 1.0F;
    }

    void setIcon(float x, float y, float width, float height, int color, boolean shadow) {
        this.setText(x, y, width, height, 0.0F, TextAlignment.LEFT, color, shadow, 0.0F, 0);
    }

    void setText(float x, float y, float size, float lineHeight, float baseline, @NotNull TextAlignment alignment, int color, boolean shadow, float outlineWidth, int outlineColor) {
        this.x = x;
        this.y = y;
        this.size = size;
        this.lineHeight = lineHeight;
        this.baseline = baseline;
        this.alignment = alignment;
        this.color = color;
        this.shadow = shadow;
        this.outlineWidth = outlineWidth;
        this.outlineColor = outlineColor;
        this.firstLine = 0;
        this.lastLine = Integer.MAX_VALUE;
    }

    void copyFrom(@NotNull MeshParameters other) {
        this.m00 = other.m00;
        this.m01 = other.m01;
        this.m10 = other.m10;
        this.m11 = other.m11;
        this.m20 = other.m20;
        this.m21 = other.m21;
        this.guiScale = other.guiScale;
        this.x = other.x;
        this.y = other.y;
        this.size = other.size;
        this.lineHeight = other.lineHeight;
        this.baseline = other.baseline;
        this.alignment = other.alignment;
        this.color = other.color;
        this.shadow = other.shadow;
        this.outlineWidth = other.outlineWidth;
        this.outlineColor = other.outlineColor;
        this.firstLine = other.firstLine;
        this.lastLine = other.lastLine;
    }

    boolean isSame(@NotNull MeshParameters other) {
        return (this.x == other.x) && (this.y == other.y) && (this.m20 == other.m20) && (this.m21 == other.m21) && (this.color == other.color)
                && (this.m00 == other.m00) && (this.m01 == other.m01) && (this.m10 == other.m10) && (this.m11 == other.m11) && (this.guiScale == other.guiScale)
                && (this.size == other.size) && (this.lineHeight == other.lineHeight) && (this.baseline == other.baseline) && (this.alignment == other.alignment)
                && (this.shadow == other.shadow) && (this.outlineWidth == other.outlineWidth) && (this.outlineColor == other.outlineColor)
                && (this.firstLine == other.firstLine) && (this.lastLine == other.lastLine);
    }

}
