package de.keksuccino.persephone.media.subtitle.vtt.css;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * How an element of a cue looks after applying the complete style sheet. All sizes are pixels of the canvas, all colors 0xAARRGGBB with an alpha of 0 for invisible.<br><br>
 *
 * The first group of fields goes on to everything inside of the element, as long as nothing else is set there. The others only count for the element itself.<br><br>
 *
 * <b>A new field also has to be added to {@link #inheritFrom} or {@link #reset}, and to {@link StyleProperty}.</b>
 */
public final class CueStyle {

    /** The bits of {@link #decorationLines}. */
    public static final int UNDERLINE = 1;
    public static final int OVERLINE = 2;
    public static final int LINE_THROUGH = 4;

    public int color;
    public boolean visible;
    /** The names of the fonts, the best one first. Never empty. */
    public List<String> fontFamilies;
    /** What an em is, so it's not the height of a line. */
    public double fontSize;
    /** 400 is normal, 700 is bold. */
    public int fontWeight;
    public boolean italic;
    /** Height of a line in pixels, or as a multiple of the size of the font if {@link #lineHeightIsFactor} is true. NaN if the font decides. */
    public double lineHeight;
    public boolean lineHeightIsFactor;
    public WhiteSpace whiteSpace;
    /** The first one is on top. */
    public List<TextShadow> shadows;
    /** If the small text of a ruby is above the normal one, or on the right of it in vertical text. */
    public boolean rubyOver;
    /** If the text stands upright as a single character in vertical text. */
    public boolean combinesUpright;
    /** Width and color of a line around all letters. Style sheets can't set it, only the options of the renderer. */
    public double letterBorder;
    public int letterBorderColor;

    public double opacity;
    public CssColor backgroundColor;
    /** On top of the color. */
    @Nullable
    public Gradient backgroundGradient;
    public int decorationLines;
    public LineStyle decorationStyle;
    public CssColor decorationColor;
    /** NaN if the font decides. */
    public double decorationThickness;
    public CssColor outlineColor;
    public LineStyle outlineStyle;
    public double outlineWidth;
    public double outlineOffset;

    /**
     * Takes over everything that goes on from an element to the ones inside of it.
     */
    void inheritFrom(@NotNull CueStyle parent) {
        this.color = parent.color;
        this.visible = parent.visible;
        this.fontFamilies = parent.fontFamilies;
        this.fontSize = parent.fontSize;
        this.fontWeight = parent.fontWeight;
        this.italic = parent.italic;
        this.lineHeight = parent.lineHeight;
        this.lineHeightIsFactor = parent.lineHeightIsFactor;
        this.whiteSpace = parent.whiteSpace;
        this.shadows = parent.shadows;
        this.rubyOver = parent.rubyOver;
        this.combinesUpright = parent.combinesUpright;
        this.letterBorder = parent.letterBorder;
        this.letterBorderColor = parent.letterBorderColor;
    }

    /**
     * Sets everything else to what elements have by default.
     */
    void reset() {
        this.opacity = 1.0;
        this.backgroundColor = CssColor.TRANSPARENT;
        this.backgroundGradient = null;
        this.decorationLines = 0;
        this.decorationStyle = LineStyle.SOLID;
        this.decorationColor = CssColor.CURRENT;
        this.decorationThickness = Double.NaN;
        this.outlineColor = CssColor.CURRENT;
        this.outlineStyle = LineStyle.NONE;
        this.outlineWidth = 0.0;
        this.outlineOffset = 0.0;
    }

    @NotNull
    CueStyle copy() {
        CueStyle copy = new CueStyle();
        copy.inheritFrom(this);
        copy.opacity = this.opacity;
        copy.backgroundColor = this.backgroundColor;
        copy.backgroundGradient = this.backgroundGradient;
        copy.decorationLines = this.decorationLines;
        copy.decorationStyle = this.decorationStyle;
        copy.decorationColor = this.decorationColor;
        copy.decorationThickness = this.decorationThickness;
        copy.outlineColor = this.outlineColor;
        copy.outlineStyle = this.outlineStyle;
        copy.outlineWidth = this.outlineWidth;
        copy.outlineOffset = this.outlineOffset;
        return copy;
    }

    /**
     * The height that a line needs for text of this element.
     *
     * @param fontHeight What the font itself needs, in pixels.
     */
    public double getLineHeight(double fontHeight) {
        if (Double.isNaN(this.lineHeight)) return fontHeight;
        return this.lineHeightIsFactor ? (this.lineHeight * this.fontSize) : this.lineHeight;
    }

}
