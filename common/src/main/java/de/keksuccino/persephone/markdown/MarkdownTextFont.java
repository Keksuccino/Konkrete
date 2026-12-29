package de.keksuccino.persephone.markdown;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * What a {@link MarkdownRenderer} does with its {@link MarkdownFont}. Text gets measured and drawn at its normal size, and whoever draws it scales the pose.
 * The style can give code another font of Minecraft, which this class puts into the styles and components of code.
 */
final class MarkdownTextFont {

    private final MarkdownRenderer renderer;
    @NotNull
    private Supplier<MarkdownFont> source = MarkdownFont::minecraft;
    /** The font the fragments got measured with, and what it said about itself at that time. NULL before the first parse. */
    @Nullable
    private MarkdownFont font = null;
    private int revision = 0;
    @Nullable
    private MarkdownFontMetrics metrics = null;
    /** See {@link #cellWidth()}. NaN until something needs it. */
    private float cellWidth = Float.NaN;

    /** Looks up which characters a font has. Tests replace it, because fonts get read from the resources of the game. */
    @NotNull
    Function<Identifier, MarkdownFontCoverage> fontCoverage = MarkdownFontCoverage::of;

    MarkdownTextFont(@NotNull MarkdownRenderer renderer) {
        this.renderer = renderer;
    }

    void setSource(@NotNull Supplier<MarkdownFont> source) {
        this.source = Objects.requireNonNull(source);
    }

    /**
     * Takes over the font the renderer should use now. Has to run before anything gets measured.
     *
     * @return If text can have another size now, which makes all fragments outdated.
     */
    boolean update() {
        MarkdownFont font = this.source.get();
        int revision = font.getRevision();
        if ((revision == this.revision) && font.equals(this.font)) return false;
        this.font = font;
        this.revision = revision;
        this.forgetMetrics();
        return true;
    }

    /**
     * The font of code can change with every parse, so its cells have to get measured again before each of them.
     */
    void forgetMetrics() {
        this.metrics = null;
        this.cellWidth = Float.NaN;
    }

    @NotNull
    private MarkdownFont font() {
        if (this.font == null) this.update();
        return this.font;
    }

    /**
     * Returns the font the style gives code, or NULL if code has the font of the text.
     */
    @Nullable
    Identifier getCodeFont() {
        Identifier codeFont = this.renderer.style.codeFont.get();
        return ((codeFont != null) && this.font().supportsMinecraftFonts()) ? codeFont : null;
    }

    /**
     * Returns the given style with the font the style of the renderer gives code.
     */
    @NotNull
    Style withCodeFont(@NotNull Style style) {
        Identifier codeFont = this.getCodeFont();
        return (codeFont != null) ? style.withFont(new FontDescription.Resource(codeFont)) : style;
    }

    /**
     * Returns if the font of code has a glyph for the given character. Code without a font of its own has the font of the text, which draws every character.
     */
    boolean codeFontHas(int codePoint) {
        Identifier codeFont = this.getCodeFont();
        return (codeFont == null) || this.fontCoverage.apply(codeFont).has(codePoint);
    }

    /**
     * Builds the component that draws the text of a fragment.<br>
     * Text in the font of code keeps the font of the text for every character the font of code has no glyph for.
     *
     * @param separateTrailingSpace Draws a space behind the text that has none of the lines the style puts below or through the text.
     */
    @NotNull
    Component component(@NotNull Style style, @NotNull String text, boolean separateTrailingSpace) {
        Identifier codeFont = this.getCodeFont();
        if ((codeFont == null) || !hasFont(style, codeFont)) return plainComponent(style, text, separateTrailingSpace);
        MarkdownFontCoverage coverage = this.fontCoverage.apply(codeFont);
        if (coverage.hasAll(text)) return plainComponent(style, text, separateTrailingSpace);
        // The parts of the text follow each other as children of an empty text, which gives them everything but the font
        Style fontStyle = Style.EMPTY.withFont(style.getFont());
        MutableComponent component = Component.literal("").setStyle(style.withFont(null));
        int runStart = 0;
        boolean runHasGlyphs = false;
        for (int index = 0; index < text.length(); ) {
            int codePoint = text.codePointAt(index);
            boolean hasGlyph = coverage.has(codePoint);
            if ((index > runStart) && (hasGlyph != runHasGlyphs)) {
                component.append(Component.literal(text.substring(runStart, index)).setStyle(runHasGlyphs ? fontStyle : Style.EMPTY));
                runStart = index;
            }
            runHasGlyphs = hasGlyph;
            index += Character.charCount(codePoint);
        }
        component.append(Component.literal(text.substring(runStart)).setStyle(runHasGlyphs ? fontStyle : Style.EMPTY));
        if (separateTrailingSpace) component.append(createTrailingSpace());
        return component;
    }

    @NotNull
    private static Component plainComponent(@NotNull Style style, @NotNull String text, boolean separateTrailingSpace) {
        MutableComponent component = Component.literal(text).setStyle(style);
        return separateTrailingSpace ? component.append(createTrailingSpace()) : component;
    }

    @NotNull
    private static Component createTrailingSpace() {
        return Component.literal(" ").setStyle(Style.EMPTY.withUnderlined(false).withStrikethrough(false));
    }

    private static boolean hasFont(@NotNull Style style, @NotNull Identifier font) {
        return (style.getFont() instanceof FontDescription.Resource resource) && resource.id().equals(font);
    }

    float width(@NotNull Component text) {
        return this.font().getWidth(text);
    }

    float width(@NotNull String text) {
        return this.width(Component.literal(text));
    }

    float lineHeight() {
        return this.font().getLineHeight();
    }

    @NotNull
    MarkdownFontMetrics metrics() {
        if (this.metrics == null) this.metrics = this.font().getMetrics();
        return this.metrics;
    }

    /**
     * Returns the width of the letter "m" in the font of code, which is what the cells of fixed-width text are as wide as by default.<br>
     * Returns 0 if "n" has another width, because the letters of such a font aren't made for cells. Most of them are a lot narrower than "m", so there would be big gaps between them.
     */
    float cellWidth() {
        if (Float.isNaN(this.cellWidth)) {
            Style style = this.withCodeFont(Style.EMPTY);
            float width = this.width(this.component(style, "m", false));
            this.cellWidth = (Math.abs(width - this.width(this.component(style, "n", false))) < 0.01F) ? width : 0.0F;
        }
        return this.cellWidth;
    }

    /**
     * Returns if text and the pixel art that goes with it get drawn with a shadow.
     */
    boolean hasShadow() {
        return this.renderer.style.textShadow.get() && this.font().supportsShadow();
    }

    void draw(@NotNull GuiGraphicsExtractor graphics, @NotNull Component text, float x, float y, int color, boolean shadow) {
        this.font().draw(graphics, text, x, y, color, shadow);
    }

}
