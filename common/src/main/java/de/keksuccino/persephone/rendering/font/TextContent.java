package de.keksuccino.persephone.rendering.font;

import de.keksuccino.persephone.text.DynamicTextColorHolder;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.ARGB;
import net.minecraft.util.FormattedCharSink;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Text as codepoints with a style for each of them, which is what every kind of text gets converted to. It also is the key of the layout cache, so two of them are equal if they look the same.
 *
 * <p>Getting a layout from the cache happens for every text in every frame, so filling a reused instance must not allocate anything. That's why styles are numbers. Only {@linkplain #copy() copies} are allowed
 * to end up in the cache.</p>
 */
final class TextContent implements FormattedCharSink {

    /** The lowest 24 bits of a style contain the color, or the index of the dynamic color. */
    private static final int COLOR_MASK = 0xFFFFFF;
    private static final int COLOR = 1 << 24;
    static final int BOLD = 1 << 25;
    static final int ITALIC = 1 << 26;
    static final int UNDERLINED = 1 << 27;
    static final int STRIKETHROUGH = 1 << 28;
    static final int OBFUSCATED = 1 << 29;
    private static final int SHADOW_COLOR = 1 << 30;
    /** The color can change at any time, so it has to get looked up whenever the text gets drawn. */
    private static final int DYNAMIC_COLOR = 1 << 31;

    private int[] codepoints;
    private int[] styles;
    /** Only contains valid values if {@link #hasShadowColors} is true. */
    @Nullable
    private int[] shadowColors;
    private boolean hasShadowColors;
    /** Only contains valid values if {@link #hasFonts} is true. NULL for all characters in the normal font. */
    @Nullable
    private FontDescription[] fonts;
    private boolean hasFonts;
    private TextColor[] dynamicColors = new TextColor[0];
    private int length;
    private LayoutOptions options = LayoutOptions.MULTILINE;
    private TextOrder order = TextOrder.VISUAL;
    private boolean rightToLeft;
    /** Where the characters were before their order changed. NULL if that never happened. */
    @Nullable
    private int[] sourceIndexes;
    private int hash;
    /** Most characters have the same style as the one before them, so it doesn't have to get converted again. */
    @Nullable
    private Style lastStyle;
    private int lastPackedStyle;

    TextContent(int capacity) {
        this.codepoints = new int[Math.max(1, capacity)];
        this.styles = new int[this.codepoints.length];
    }

    /**
     * Removes the text, so the instance can get filled again.
     *
     * @param order the order the text will get added in
     */
    @NotNull
    TextContent reset(@NotNull LayoutOptions options, @NotNull TextOrder order) {
        this.length = 0;
        this.options = options;
        this.order = order;
        this.rightToLeft = false;
        this.sourceIndexes = null;
        this.hash = options.hashCode();
        this.hasShadowColors = false;
        this.hasFonts = false;
        if (this.dynamicColors.length > 0) this.dynamicColors = new TextColor[0];
        this.lastStyle = null;
        return this;
    }

    @Override
    public boolean accept(int index, @NotNull Style style, int codepoint) {
        if (this.length == this.codepoints.length) this.grow();
        int packedStyle = (style == this.lastStyle) ? this.lastPackedStyle : this.packStyle(style);
        this.lastStyle = style;
        this.lastPackedStyle = packedStyle;
        Integer shadowColor = style.getShadowColor();
        if (shadowColor != null) this.enableShadowColors();
        if (this.hasShadowColors) this.shadowColors[this.length] = (shadowColor != null) ? shadowColor : 0;
        FontDescription font = style.getFont();
        boolean otherFont = (font != FontDescription.DEFAULT) && !font.equals(FontDescription.DEFAULT);
        if (otherFont) this.enableFonts();
        if (this.hasFonts) this.fonts[this.length] = otherFont ? font : null;
        this.add(codepoint, packedStyle);
        return true;
    }

    private void add(int codepoint, int packedStyle) {
        this.codepoints[this.length] = codepoint;
        this.styles[this.length] = packedStyle;
        this.length++;
        this.hash = (((this.hash * 31) + codepoint) * 31) + packedStyle;
        if (!this.rightToLeft && RightToLeft.isLetter(codepoint)) this.rightToLeft = true;
    }

    /**
     * Creates an empty text for the characters of this one in {@linkplain TextOrder#VISUAL visual order}.
     *
     * @param capacity how many characters it will probably have
     */
    @NotNull
    TextContent createReordered(@NotNull LayoutOptions options, int capacity) {
        TextContent content = new TextContent(capacity).reset(options, TextOrder.VISUAL);
        // The styles contain indexes of this array
        content.dynamicColors = this.dynamicColors;
        content.sourceIndexes = new int[content.codepoints.length];
        return content;
    }

    /**
     * Adds a character that looks like another one. Only for text from {@link #createReordered}.
     *
     * @param index the index of the other character in the source
     */
    void append(@NotNull TextContent source, int index, int codepoint) {
        if (this.length == this.codepoints.length) this.grow();
        this.sourceIndexes[this.length] = index;
        if (source.hasShadowColors) {
            this.enableShadowColors();
            this.shadowColors[this.length] = source.shadowColors[index];
        }
        if (source.hasFonts) {
            this.enableFonts();
            this.fonts[this.length] = source.fonts[index];
        }
        this.add(codepoint, source.styles[index]);
    }

    private void grow() {
        int capacity = this.length * 2;
        this.codepoints = Arrays.copyOf(this.codepoints, capacity);
        this.styles = Arrays.copyOf(this.styles, capacity);
        if (this.shadowColors != null) this.shadowColors = Arrays.copyOf(this.shadowColors, capacity);
        if (this.fonts != null) this.fonts = Arrays.copyOf(this.fonts, capacity);
        if (this.sourceIndexes != null) this.sourceIndexes = Arrays.copyOf(this.sourceIndexes, capacity);
    }

    private void enableShadowColors() {
        if (this.hasShadowColors) return;
        this.hasShadowColors = true;
        if (this.shadowColors == null) this.shadowColors = new int[this.codepoints.length];
        // The array can still contain values of an older text
        Arrays.fill(this.shadowColors, 0, this.length, 0);
    }

    private void enableFonts() {
        if (this.hasFonts) return;
        this.hasFonts = true;
        if (this.fonts == null) this.fonts = new FontDescription[this.codepoints.length];
        Arrays.fill(this.fonts, 0, this.length, null);
    }

    private int packStyle(@NotNull Style style) {
        int packed = 0;
        TextColor color = style.getColor();
        if (color != null) packed = ((Object)color instanceof DynamicTextColorHolder holder && (holder.getDynamicColor_Persephone() != null)) ? (DYNAMIC_COLOR | this.addDynamicColor(color)) : (COLOR | (color.getValue() & COLOR_MASK));
        if (style.isBold()) packed |= BOLD;
        if (style.isItalic()) packed |= ITALIC;
        if (style.isUnderlined()) packed |= UNDERLINED;
        if (style.isStrikethrough()) packed |= STRIKETHROUGH;
        if (style.isObfuscated()) packed |= OBFUSCATED;
        if (style.getShadowColor() != null) packed |= SHADOW_COLOR;
        return packed;
    }

    private int addDynamicColor(@NotNull TextColor color) {
        for (int i = 0; i < this.dynamicColors.length; i++) {
            if (this.dynamicColors[i] == color) return i;
        }
        this.dynamicColors = Arrays.copyOf(this.dynamicColors, this.dynamicColors.length + 1);
        this.dynamicColors[this.dynamicColors.length - 1] = color;
        return this.dynamicColors.length - 1;
    }

    int length() {
        return this.length;
    }

    @NotNull
    LayoutOptions options() {
        return this.options;
    }

    @NotNull
    TextOrder order() {
        // Without letters from right to left, it's the same as the visual order, so both can share their layouts
        return ((this.order == TextOrder.TYPED) && !this.rightToLeft) ? TextOrder.VISUAL : this.order;
    }

    /**
     * Returns if the text contains letters that get read from right to left.
     */
    boolean hasRightToLeft() {
        return this.rightToLeft;
    }

    /**
     * Returns if the order of the text got changed by {@link VisualText}, so it still has its real letters.
     */
    boolean isReordered() {
        return this.sourceIndexes != null;
    }

    /**
     * Returns where the character is in the text this one got created from.
     */
    int sourceIndex(int index) {
        return (this.sourceIndexes != null) ? this.sourceIndexes[index] : index;
    }

    int codepoint(int index) {
        return this.codepoints[index];
    }

    /** Only the first {@link #length()} values are valid. */
    @NotNull
    int[] codepoints() {
        return this.codepoints;
    }

    /** The style of a character as a number: flags like {@link #BOLD}, and its color in the lowest 24 bits. {@link #resolveColor} reads the color. */
    int style(int index) {
        return this.styles[index];
    }

    /**
     * NULL if the character has no font of its own.
     */
    @Nullable
    FontDescription font(int index) {
        return this.hasFonts ? this.fonts[index] : null;
    }

    int shadowColor(int index) {
        return this.hasShadowColors ? this.shadowColors[index] : 0;
    }

    @NotNull
    TextColor[] dynamicColors() {
        return this.dynamicColors;
    }

    /**
     * Converts the style of a character back. Everything that isn't visible is gone, like click events.
     *
     * @param font NULL for the normal font
     */
    @NotNull
    Style createStyle(int index, @Nullable FontDescription font, boolean decorations) {
        int packed = this.styles[index];
        Style style = Style.EMPTY.withFont(font);
        if ((packed & DYNAMIC_COLOR) != 0) style = style.withColor(this.dynamicColors[packed & COLOR_MASK]);
        if ((packed & COLOR) != 0) style = style.withColor(packed & COLOR_MASK);
        if ((packed & SHADOW_COLOR) != 0) style = style.withShadowColor(this.shadowColors[index]);
        if ((packed & BOLD) != 0) style = style.withBold(true);
        if ((packed & ITALIC) != 0) style = style.withItalic(true);
        if ((packed & OBFUSCATED) != 0) style = style.withObfuscated(true);
        if (decorations && ((packed & UNDERLINED) != 0)) style = style.withUnderlined(true);
        if (decorations && ((packed & STRIKETHROUGH) != 0)) style = style.withStrikethrough(true);
        return style;
    }

    /**
     * Returns the ordinal of the {@link FontVariant} for a style.
     *
     * @param style the number from {@link #style(int)}
     */
    static int variant(int style) {
        return (((style & BOLD) != 0) ? FontVariant.BOLD_FLAG : 0) | (((style & ITALIC) != 0) ? FontVariant.ITALIC_FLAG : 0);
    }

    boolean haveSameColor(int index, int otherIndex) {
        int mask = COLOR_MASK | COLOR | DYNAMIC_COLOR | SHADOW_COLOR;
        return ((this.styles[index] & mask) == (this.styles[otherIndex] & mask)) && (this.shadowColor(index) == this.shadowColor(otherIndex));
    }

    /**
     * Returns the ARGB color of a character. Like in vanilla, styles only change the color, but never the transparency.
     *
     * @param color the color of the whole text
     */
    static int resolveColor(int style, int color, @NotNull TextColor[] dynamicColors) {
        if ((style & COLOR) != 0) return (color & 0xFF000000) | (style & COLOR_MASK);
        if ((style & DYNAMIC_COLOR) != 0) return (color & 0xFF000000) | (dynamicColors[style & COLOR_MASK].getValue() & COLOR_MASK);
        return color;
    }

    /**
     * Returns the ARGB color of the shadow of a character, or 0 if it has none. Follows the same rules as vanilla: a shadow color in the style always wins, also if the text itself has no shadow.
     *
     * @param color the resolved color of the character
     * @param shadowColor the shadow color of the style, if it has one
     */
    static int resolveShadowColor(int style, int color, int shadowColor, boolean shadow) {
        if ((style & SHADOW_COLOR) == 0) return shadow ? ARGB.scaleRGB(color, 0.25F) : 0;
        int alpha = color >>> 24;
        return (alpha == 255) ? shadowColor : ((shadowColor & 0xFFFFFF) | ((((shadowColor >>> 24) * alpha) / 255) << 24));
    }

    /**
     * Creates a new text that only consists of this codepoint, with the style of one of the characters here and without any limits.
     */
    @NotNull
    TextContent createSingleCharacter(int codepoint, int styleIndex) {
        TextContent character = new TextContent(1).reset(LayoutOptions.SINGLE_LINE, TextOrder.VISUAL);
        // The styles can contain indexes of this array
        character.dynamicColors = this.dynamicColors;
        character.codepoints[0] = codepoint;
        character.styles[0] = this.styles[styleIndex];
        character.shadowColors = new int[]{this.shadowColor(styleIndex)};
        character.hasShadowColors = this.hasShadowColors;
        character.fonts = new FontDescription[]{this.font(styleIndex)};
        character.hasFonts = this.hasFonts;
        character.length = 1;
        return character;
    }

    /**
     * Returns a copy that is exactly as big as the text and never changes.
     */
    @NotNull
    TextContent copy() {
        TextContent copy = new TextContent(0);
        copy.codepoints = Arrays.copyOf(this.codepoints, this.length);
        copy.styles = Arrays.copyOf(this.styles, this.length);
        copy.shadowColors = this.hasShadowColors ? Arrays.copyOf(this.shadowColors, this.length) : null;
        copy.hasShadowColors = this.hasShadowColors;
        copy.fonts = this.hasFonts ? Arrays.copyOf(this.fonts, this.length) : null;
        copy.hasFonts = this.hasFonts;
        copy.dynamicColors = this.dynamicColors;
        copy.length = this.length;
        copy.options = this.options;
        copy.order = this.order;
        copy.rightToLeft = this.rightToLeft;
        copy.sourceIndexes = (this.sourceIndexes != null) ? Arrays.copyOf(this.sourceIndexes, this.length) : null;
        copy.hash = this.hash;
        return copy;
    }

    @Override
    public boolean equals(@Nullable Object other) {
        if (this == other) return true;
        if (!(other instanceof TextContent content)) return false;
        if ((this.hash != content.hash) || (this.length != content.length) || (this.order() != content.order()) || !this.options.equals(content.options)) return false;
        if (!Arrays.equals(this.codepoints, 0, this.length, content.codepoints, 0, this.length) || !Arrays.equals(this.styles, 0, this.length, content.styles, 0, this.length)) return false;
        if ((this.hasShadowColors != content.hasShadowColors) || (this.hasFonts != content.hasFonts) || !Arrays.equals(this.dynamicColors, content.dynamicColors)) return false;
        if (this.hasShadowColors && !Arrays.equals(this.shadowColors, 0, this.length, content.shadowColors, 0, this.length)) return false;
        return !this.hasFonts || Arrays.equals(this.fonts, 0, this.length, content.fonts, 0, this.length);
    }

    @Override
    public int hashCode() {
        return this.hash;
    }

}
