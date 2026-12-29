package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.script.AssStyle;
import org.jetbrains.annotations.NotNull;

/**
 * How a piece of text looks at a certain time: the values of its style after applying all tags in front of it. All sizes are units of the script.<br><br>
 *
 * Colors are 0xAABBGGRR like in scripts, with an alpha of 0 for opaque.<br><br>
 *
 * <b>A new field also has to be added to {@link #set}, {@link #copyFrom} and one of the comparisons.</b> Without that, the renderer keeps the old glyphs, sizes or masks while a tag animates the
 * field, and draws neighboring texts as one that look different:
 * <ul>
 *     <li>{@link #hasSameGlyphs}, if it changes which glyphs a text has.</li>
 *     <li>{@link #hasSameSize}, if it changes the size or the position of glyphs.</li>
 *     <li>{@link #hasSameShape}, if it changes the masks in another way.</li>
 *     <li>{@link #hasSameColors}, if it only changes colors.</li>
 * </ul>
 */
final class TextStyle {

    String fontName;
    int weight;
    boolean italic;
    boolean underline;
    boolean strikeout;
    double fontSize;
    double scaleX;
    double scaleY;
    double spacing;
    int primaryColor;
    int secondaryColor;
    int borderColor;
    int shadowColor;
    int borderStyle;
    double borderX;
    double borderY;
    double shadowX;
    double shadowY;
    double blur;
    int edgeBlur;
    double rotationX;
    double rotationY;
    double rotationZ;
    double shearX;
    double shearY;

    /**
     * Takes everything from a style of the script.
     */
    void set(@NotNull AssStyle style) {
        this.fontName = style.fontName();
        this.weight = style.weight();
        this.italic = style.italic();
        this.underline = style.underline();
        this.strikeout = style.strikeout();
        this.fontSize = style.fontSize();
        this.scaleX = style.scaleX();
        this.scaleY = style.scaleY();
        this.spacing = style.spacing();
        this.primaryColor = style.primaryColor();
        this.secondaryColor = style.secondaryColor();
        this.borderColor = style.borderColor();
        this.shadowColor = style.shadowColor();
        this.borderStyle = style.borderStyle();
        this.borderX = style.border();
        this.borderY = style.border();
        this.shadowX = style.shadow();
        this.shadowY = style.shadow();
        this.blur = 0.0;
        this.edgeBlur = 0;
        this.rotationX = 0.0;
        this.rotationY = 0.0;
        this.rotationZ = style.angle();
        this.shearX = 0.0;
        this.shearY = 0.0;
    }

    void copyFrom(@NotNull TextStyle other) {
        this.fontName = other.fontName;
        this.weight = other.weight;
        this.italic = other.italic;
        this.underline = other.underline;
        this.strikeout = other.strikeout;
        this.fontSize = other.fontSize;
        this.scaleX = other.scaleX;
        this.scaleY = other.scaleY;
        this.spacing = other.spacing;
        this.primaryColor = other.primaryColor;
        this.secondaryColor = other.secondaryColor;
        this.borderColor = other.borderColor;
        this.shadowColor = other.shadowColor;
        this.borderStyle = other.borderStyle;
        this.borderX = other.borderX;
        this.borderY = other.borderY;
        this.shadowX = other.shadowX;
        this.shadowY = other.shadowY;
        this.blur = other.blur;
        this.edgeBlur = other.edgeBlur;
        this.rotationX = other.rotationX;
        this.rotationY = other.rotationY;
        this.rotationZ = other.rotationZ;
        this.shearX = other.shearX;
        this.shearY = other.shearY;
    }

    /**
     * If two pieces of text next to each other look the same, so they get drawn as one.
     */
    boolean looksLike(@NotNull TextStyle other) {
        return this.hasSameGlyphs(other) && this.hasSameSize(other) && this.hasSameShape(other) && this.hasSameColors(other);
    }

    /**
     * If the same characters become the same glyphs of the same fonts.
     */
    boolean hasSameGlyphs(@NotNull TextStyle other) {
        return (this.weight == other.weight) && (this.italic == other.italic) && ((this.spacing == 0.0) == (other.spacing == 0.0)) && this.fontName.equals(other.fontName);
    }

    /**
     * If the glyphs have the same size and distance, and lines the same height. {@link #hasSameGlyphs} has to be true too.
     */
    boolean hasSameSize(@NotNull TextStyle other) {
        return (this.fontSize == other.fontSize) && (this.scaleX == other.scaleX) && (this.scaleY == other.scaleY) && (this.spacing == other.spacing) && (this.underline == other.underline) && (this.strikeout == other.strikeout) && (this.borderX == other.borderX) && (this.borderY == other.borderY) && (this.shearY == other.shearY);
    }

    /**
     * If glyphs of the same size at the same place have the same masks, apart from what depends on the colors.
     */
    boolean hasSameShape(@NotNull TextStyle other) {
        return (this.borderStyle == other.borderStyle) && (this.shadowX == other.shadowX) && (this.shadowY == other.shadowY) && (this.blur == other.blur) && (this.edgeBlur == other.edgeBlur) && (this.rotationX == other.rotationX) && (this.rotationY == other.rotationY) && (this.rotationZ == other.rotationZ) && (this.shearX == other.shearX);
    }

    private boolean hasSameColors(@NotNull TextStyle other) {
        return (this.primaryColor == other.primaryColor) && (this.secondaryColor == other.secondaryColor) && (this.borderColor == other.borderColor) && (this.shadowColor == other.shadowColor);
    }

}
