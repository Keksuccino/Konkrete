package de.keksuccino.persephone.rendering.font;

import net.minecraft.network.chat.TextColor;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Text that is laid out: which glyph gets drawn where. All sizes and positions are relative to the text size, so the same layout works for every size.
 *
 * <p>Glyphs and lines are stored in one array per property, because texts can have thousands of them. Never changes after it got built, except for {@link #cache}.</p>
 */
final class GlyphLayout {

    static final byte COLORED = 1;
    static final byte OBFUSCATED = 2;

    static final GlyphLayout EMPTY = new Builder(0, new TextColor[0]).build();
    /** For text that isn't empty, but only consists of formatting codes. */
    static final GlyphLayout EMPTY_LINE = createEmptyLine();

    /** The width of the widest line. */
    final float width;

    final int lineCount;
    /** The first codepoint of every line. */
    final int[] lineStarts;
    /** The end of the visible text of every line, so without line breaks, and without spaces at which the line got wrapped. */
    final int[] lineEnds;
    final float[] lineWidths;
    /** If something is missing at the end, because the text had too many lines. */
    final boolean shortened;

    /** All fonts that glyphs of the text come from. */
    final SmoothFont[] fonts;
    /** How far the glyphs of every font have to move down. */
    final float[] fontOffsets;

    final int glyphCount;
    final int[] glyphs;
    /** The index in {@link #fonts}. */
    final byte[] glyphFonts;
    /** The index of the file in its {@link FontFamily}. Has to get converted to an unsigned number. */
    final byte[] glyphFaces;
    /** How the glyphs still have to get changed, see {@link FontFamily#synthesizedVariant}. */
    final byte[] glyphVariants;
    final byte[] glyphFlags;
    final int[] glyphLines;
    final float[] glyphX;
    /** How far the glyphs have to move down from the baseline, like the marks above and below letters. NULL if all of them are on it. */
    @Nullable
    final float[] glyphY;
    final float[] glyphAdvances;
    /** The style of every glyph as a number, see {@link TextContent#style(int)}. */
    final int[] glyphStyles;
    /** NULL if none of the glyphs has a shadow color of its own. */
    @Nullable
    final int[] glyphShadowColors;

    final Decoration[] decorations;
    final MinecraftRun[] minecraftRuns;
    /** Colors that can change in every frame. The styles contain their index, so {@link TextContent#resolveColor} can look them up when the text gets drawn. */
    final TextColor[] dynamicColors;
    /** If the text can look different in every frame. */
    final boolean animated;

    /**
     * The position in front of every codepoint, relative to the start of its line, and the one behind the last codepoint. {@link Float#NaN} for codepoints inside of a cluster, because the text can't get split there.
     */
    final float[] carets;

    /** Where the text got rendered lately. */
    @Nullable
    MeshCache cache;

    private GlyphLayout(@NotNull Builder builder) {
        this.lineCount = builder.lineCount;
        this.lineStarts = Arrays.copyOf(builder.lineStarts, this.lineCount);
        this.lineEnds = Arrays.copyOf(builder.lineEnds, this.lineCount);
        this.lineWidths = Arrays.copyOf(builder.lineWidths, this.lineCount);
        this.shortened = builder.shortened;
        float width = 0.0F;
        for (float lineWidth : this.lineWidths) {
            width = Math.max(width, lineWidth);
        }
        this.width = width;
        this.fonts = builder.fonts.toArray(SmoothFont[]::new);
        this.fontOffsets = Arrays.copyOf(builder.fontOffsets, this.fonts.length);
        this.glyphCount = builder.glyphCount;
        this.glyphs = Arrays.copyOf(builder.glyphs, this.glyphCount);
        this.glyphFonts = Arrays.copyOf(builder.glyphFonts, this.glyphCount);
        this.glyphFaces = Arrays.copyOf(builder.glyphFaces, this.glyphCount);
        this.glyphVariants = Arrays.copyOf(builder.glyphVariants, this.glyphCount);
        this.glyphFlags = Arrays.copyOf(builder.glyphFlags, this.glyphCount);
        this.glyphLines = Arrays.copyOf(builder.glyphLines, this.glyphCount);
        this.glyphX = Arrays.copyOf(builder.glyphX, this.glyphCount);
        this.glyphY = (builder.glyphY != null) ? Arrays.copyOf(builder.glyphY, this.glyphCount) : null;
        this.glyphAdvances = Arrays.copyOf(builder.glyphAdvances, this.glyphCount);
        this.glyphStyles = Arrays.copyOf(builder.glyphStyles, this.glyphCount);
        this.glyphShadowColors = builder.hasShadowColors ? Arrays.copyOf(builder.glyphShadowColors, this.glyphCount) : null;
        this.decorations = builder.decorations.toArray(Decoration[]::new);
        this.minecraftRuns = builder.minecraftRuns.toArray(MinecraftRun[]::new);
        this.dynamicColors = builder.dynamicColors;
        boolean animated = this.dynamicColors.length > 0;
        for (byte flags : this.glyphFlags) {
            animated |= (flags & OBFUSCATED) != 0;
        }
        this.animated = animated;
        this.carets = builder.carets;
    }

    @NotNull
    private static GlyphLayout createEmptyLine() {
        Builder builder = new Builder(0, new TextColor[0]);
        builder.addLine(0, 0, 0.0F);
        return builder.build();
    }

    /**
     * Returns the line a codepoint is in. Line breaks and the spaces at which a line got wrapped belong to the line in front of them.
     */
    int findLine(int codepointIndex) {
        int index = Arrays.binarySearch(this.lineStarts, codepointIndex);
        return Math.max(0, (index >= 0) ? index : (-index - 2));
    }

    boolean hasSmoothParts() {
        return (this.glyphCount > 0) || (this.decorations.length > 0);
    }

    /**
     * A line below or through the text.
     *
     * @param style the style of the first character, which defines the color
     */
    record Decoration(boolean underline, int line, float start, float end, int style, int shadowColor) {
    }

    /**
     * Text that no smooth font can draw, so Minecraft has to do it.
     */
    record MinecraftRun(int line, float x, @NotNull FormattedCharSequence text) {
    }

    /**
     * Collects the lines and glyphs of a layout. Everything that gets added belongs to the current line, until {@link #addLine} finishes it.
     *
     * <p>Text has to get shaped before its lines are known. So {@link TextShaper} first adds all glyphs of a paragraph to the current line. Then, it goes through the real lines: it moves the visible
     * glyphs into the line with {@link #placeGlyph}, adds the decorations and the text for Minecraft's font, and finishes the line. At the end, {@link #removeGlyphs} removes what is left behind the
     * visible glyphs. The {@link #carets} get written directly into their array.</p>
     */
    static final class Builder {

        final float[] carets;
        private final TextColor[] dynamicColors;

        private int lineCount;
        private int[] lineStarts = new int[2];
        private int[] lineEnds = new int[2];
        private float[] lineWidths = new float[2];
        private boolean shortened;

        private final List<SmoothFont> fonts = new ArrayList<>(1);
        private float[] fontOffsets = new float[1];

        private int glyphCount;
        private int[] glyphs = new int[16];
        private byte[] glyphFonts = new byte[16];
        private byte[] glyphFaces = new byte[16];
        private byte[] glyphVariants = new byte[16];
        private byte[] glyphFlags = new byte[16];
        private int[] glyphLines = new int[16];
        private float[] glyphX = new float[16];
        /** Most languages don't need it, so it only exists since the first glyph that isn't on the baseline. */
        @Nullable
        private float[] glyphY;
        private float[] glyphAdvances = new float[16];
        private int[] glyphStyles = new int[16];
        private int[] glyphShadowColors = new int[16];
        /** The codepoint every glyph belongs to. Only needed to move the glyphs into their lines. */
        private int[] glyphCodepoints = new int[16];
        private boolean hasShadowColors;

        private final List<Decoration> decorations = new ArrayList<>(0);
        private final List<MinecraftRun> minecraftRuns = new ArrayList<>(0);

        Builder(int codepointCount, @NotNull TextColor[] dynamicColors) {
            this.carets = new float[codepointCount + 1];
            Arrays.fill(this.carets, Float.NaN);
            this.dynamicColors = dynamicColors;
        }

        /**
         * @return the index of the font
         */
        int addFont(@NotNull SmoothFont font, float offset) {
            int index = this.fonts.indexOf(font);
            if (index >= 0) return index;
            index = this.fonts.size();
            this.fonts.add(font);
            if (index == this.fontOffsets.length) this.fontOffsets = Arrays.copyOf(this.fontOffsets, index * 2);
            this.fontOffsets[index] = offset;
            return index;
        }

        /**
         * Finishes the current line. Everything that gets added afterwards belongs to the next one.
         *
         * @param start the first codepoint of the line
         * @param end where the visible text of the line ends
         */
        void addLine(int start, int end, float width) {
            if (this.lineCount == this.lineStarts.length) {
                int capacity = this.lineCount * 2;
                this.lineStarts = Arrays.copyOf(this.lineStarts, capacity);
                this.lineEnds = Arrays.copyOf(this.lineEnds, capacity);
                this.lineWidths = Arrays.copyOf(this.lineWidths, capacity);
            }
            this.lineStarts[this.lineCount] = start;
            this.lineEnds[this.lineCount] = end;
            this.lineWidths[this.lineCount] = width;
            this.lineCount++;
        }

        int lineCount() {
            return this.lineCount;
        }

        int glyphCount() {
            return this.glyphCount;
        }

        /**
         * Adds a glyph to the current line, which {@link #addLine} finishes.
         *
         * @param font the index from {@link #addFont}
         * @param face the index of the file in its {@link FontFamily}
         * @param variant how the glyph still has to get changed, see {@link FontFamily#synthesizedVariant}
         * @param flags {@link #COLORED} or {@link #OBFUSCATED}, or 0
         * @param y how far the glyph has to move down from the baseline
         * @param codepointIndex the character the glyph belongs to
         * @param style the number from {@link TextContent#style(int)}
         * @param shadowColor 0 if the style has none
         */
        void addGlyph(int glyph, int font, int face, int variant, byte flags, float x, float y, float advance, int codepointIndex, int style, int shadowColor) {
            if (this.glyphCount == this.glyphs.length) this.growGlyphs();
            int index = this.glyphCount++;
            this.glyphs[index] = glyph;
            this.glyphFonts[index] = (byte)font;
            this.glyphFaces[index] = (byte)face;
            this.glyphVariants[index] = (byte)variant;
            this.glyphFlags[index] = flags;
            this.glyphLines[index] = this.lineCount;
            this.glyphX[index] = x;
            if ((y != 0.0F) && (this.glyphY == null)) this.glyphY = new float[this.glyphs.length];
            if (this.glyphY != null) this.glyphY[index] = y;
            this.glyphAdvances[index] = advance;
            this.glyphStyles[index] = style;
            this.glyphShadowColors[index] = shadowColor;
            this.glyphCodepoints[index] = codepointIndex;
            if (shadowColor != 0) this.hasShadowColors = true;
        }

        private void growGlyphs() {
            int capacity = this.glyphCount * 2;
            this.glyphs = Arrays.copyOf(this.glyphs, capacity);
            this.glyphFonts = Arrays.copyOf(this.glyphFonts, capacity);
            this.glyphFaces = Arrays.copyOf(this.glyphFaces, capacity);
            this.glyphVariants = Arrays.copyOf(this.glyphVariants, capacity);
            this.glyphFlags = Arrays.copyOf(this.glyphFlags, capacity);
            this.glyphLines = Arrays.copyOf(this.glyphLines, capacity);
            this.glyphX = Arrays.copyOf(this.glyphX, capacity);
            if (this.glyphY != null) this.glyphY = Arrays.copyOf(this.glyphY, capacity);
            this.glyphAdvances = Arrays.copyOf(this.glyphAdvances, capacity);
            this.glyphStyles = Arrays.copyOf(this.glyphStyles, capacity);
            this.glyphShadowColors = Arrays.copyOf(this.glyphShadowColors, capacity);
            this.glyphCodepoints = Arrays.copyOf(this.glyphCodepoints, capacity);
        }

        int glyphCodepoint(int glyphIndex) {
            return this.glyphCodepoints[glyphIndex];
        }

        void moveGlyph(int glyphIndex, float distance) {
            this.glyphX[glyphIndex] += distance;
        }

        /**
         * Copies a glyph to a place further in front, to close the gap that hidden glyphs leave behind, and puts it into the current line.
         *
         * @param distance how far the glyph moves to the right
         */
        void placeGlyph(int from, int to, float distance) {
            this.glyphs[to] = this.glyphs[from];
            this.glyphFonts[to] = this.glyphFonts[from];
            this.glyphFaces[to] = this.glyphFaces[from];
            this.glyphVariants[to] = this.glyphVariants[from];
            this.glyphFlags[to] = this.glyphFlags[from];
            this.glyphLines[to] = this.lineCount;
            this.glyphX[to] = this.glyphX[from] + distance;
            if (this.glyphY != null) this.glyphY[to] = this.glyphY[from];
            this.glyphAdvances[to] = this.glyphAdvances[from];
            this.glyphStyles[to] = this.glyphStyles[from];
            this.glyphShadowColors[to] = this.glyphShadowColors[from];
            this.glyphCodepoints[to] = this.glyphCodepoints[from];
        }

        /**
         * Removes all glyphs from the index on.
         */
        void removeGlyphs(int start) {
            this.glyphCount = start;
        }

        void addDecoration(@NotNull Decoration decoration) {
            if (decoration.end() > decoration.start()) this.decorations.add(decoration);
        }

        void addMinecraftRun(@NotNull MinecraftRun run) {
            this.minecraftRuns.add(run);
        }

        /**
         * Adds the only line of another layout to the end of the current line, like the "…" of shortened text.
         *
         * @param x where the other line starts
         * @param codepointIndex the character that all of its glyphs belong to
         */
        void append(@NotNull GlyphLayout layout, float x, int codepointIndex) {
            int[] fontIndexes = new int[layout.fonts.length];
            for (int i = 0; i < fontIndexes.length; i++) {
                fontIndexes[i] = this.addFont(layout.fonts[i], layout.fontOffsets[i]);
            }
            for (int i = 0; i < layout.glyphCount; i++) {
                int shadowColor = (layout.glyphShadowColors != null) ? layout.glyphShadowColors[i] : 0;
                float y = (layout.glyphY != null) ? layout.glyphY[i] : 0.0F;
                this.addGlyph(layout.glyphs[i], fontIndexes[layout.glyphFonts[i]], layout.glyphFaces[i], layout.glyphVariants[i], layout.glyphFlags[i], x + layout.glyphX[i], y, layout.glyphAdvances[i], codepointIndex, layout.glyphStyles[i], shadowColor);
            }
            for (Decoration decoration : layout.decorations) {
                this.addDecoration(new Decoration(decoration.underline(), this.lineCount, x + decoration.start(), x + decoration.end(), decoration.style(), decoration.shadowColor()));
            }
            for (MinecraftRun run : layout.minecraftRuns) {
                this.addMinecraftRun(new MinecraftRun(this.lineCount, x + run.x(), run.text()));
            }
        }

        void markShortened() {
            this.shortened = true;
        }

        @NotNull
        GlyphLayout build() {
            return new GlyphLayout(this);
        }

    }

}
