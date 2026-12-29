package de.keksuccino.persephone.rendering.font;

import com.ibm.icu.lang.UCharacter;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.awt.Font;
import java.awt.font.GlyphVector;
import java.util.Arrays;

/**
 * Turns {@link TextContent} into a {@link GlyphLayout}.
 *
 * <p>The text gets split into clusters, and every cluster gets a font file that can draw it. Neighbors with the same file and style get shaped together by AWT, which moves letters closer together where the font wants that,
 * and replaces sequences like flags with a single glyph. Afterwards, the result gets split into lines. Characters that no smooth font has are left to Minecraft's font.</p>
 *
 * <p>AWT needs words of languages like Arabic in the order they get read in, because their letters look different at the start and at the end of a word. The glyphs of its result always go from left to right.</p>
 */
final class TextShaper {

    static final int ELLIPSIS = '…';
    /** The space for characters whose file still loads. Nearly all characters in big fonts are exactly this wide, because they are Chinese, Japanese or Korean. */
    private static final float PENDING_ADVANCE = 1.0F;
    /** How many characters in front of and behind a text AWT checks to find out if the first and the last letter are connected with something. */
    private static final int CONTEXT_LENGTH = 5;
    /** Shows marks that have no letter, for example in explanations. */
    private static final int DOTTED_CIRCLE = 0x25CC;

    private final SmoothFont font;
    /** NULL if everything gets drawn with Minecraft's font. */
    @Nullable
    private final FontFamily family;
    private final TextContent content;
    private final LayoutOptions options;
    /** The real letters of the text, so without the forms of {@link ArabicForms}. */
    private final int[] codepoints;
    /** What Minecraft's font draws for every codepoint. NULL if that didn't get calculated yet. */
    @Nullable
    private int[] minecraftCodepoints;
    private final GlyphLayout.Builder layout;
    private final LineBreaker lineBreaker = new LineBreaker();

    /** For every codepoint, the start of the cluster it is in. The arrays below only have values at these positions. */
    private final int[] clusterStarts;
    private final int[] clusterEnds;
    private final boolean[] clusterEmojis;
    /** NULL if the cluster gets drawn with Minecraft's font. */
    private final SmoothFont[] clusterFonts;
    private final int[] clusterFaces;
    /** If the cluster gets read from right to left. NULL if all of them go from left to right. */
    @Nullable
    private final boolean[] clusterDirections;

    /** The characters AWT gets, and the codepoint each of them comes from. */
    private char[] characters = new char[32];
    private int[] characterCodepoints = new int[32];
    /** Where the text starts in {@link #characters}. The ones in front of it don't get drawn. */
    private int firstCharacter;
    /** The end of everything that already got shaped in the current paragraph. */
    private float pen;

    private TextShaper(@NotNull SmoothFont font, @NotNull TextContent content) {
        this.font = font;
        this.family = font.family();
        this.content = content;
        this.options = content.options();
        int length = content.length();
        // Text fields show all letters from left to right
        boolean rightToLeft = content.hasRightToLeft() && (content.order() != TextOrder.TYPED);
        this.codepoints = rightToLeft ? Arrays.stream(content.codepoints(), 0, length).map(ArabicForms::toLetter).toArray() : content.codepoints();
        this.clusterDirections = rightToLeft ? new boolean[length] : null;
        this.layout = new GlyphLayout.Builder(length, content.dynamicColors());
        this.clusterStarts = new int[length];
        this.clusterEnds = new int[length];
        this.clusterEmojis = new boolean[length];
        this.clusterFonts = new SmoothFont[length];
        this.clusterFaces = new int[length];
    }

    /**
     * @param content If it is in {@linkplain TextOrder#READING reading order}, the result only knows the lines and the carets. There are no glyphs, because they would be in the wrong order.
     */
    @NotNull
    static GlyphLayout shape(@NotNull SmoothFont font, @NotNull TextContent content) {
        return (content.length() == 0) ? GlyphLayout.EMPTY : new TextShaper(font, content).shape();
    }

    @NotNull
    private GlyphLayout shape() {
        // Always has to be in the layout, because its textures also contain the pixels for underlines
        if (this.family != null) this.layout.addFont(this.font, 0.0F);
        int length = this.content.length();
        int start = 0;
        while (true) {
            int end = start;
            while ((end < length) && !(this.options.multiline() && (this.codepoints[end] == '\n'))) end++;
            int firstGlyph = this.layout.glyphCount();
            this.shapeParagraph(start, end);
            boolean full = this.placeLines(start, end, firstGlyph, end < length);
            // Text that ends with a line break has an empty line at its end
            if (full || (end == length)) return this.layout.build();
            start = end + 1;
        }
    }

    // ---------------------------------------- Shaping ----------------------------------------

    /**
     * Adds the glyphs of a paragraph as if it was a single line.
     */
    private void shapeParagraph(int start, int end) {
        this.pen = 0.0F;
        int firstGlyph = this.layout.glyphCount();
        for (int cluster = start; cluster < end; cluster = this.clusterEnds[cluster]) {
            this.findCluster(cluster, end);
        }
        if (this.clusterDirections != null) this.connectWords(start, end);
        int cluster = start;
        while (cluster < end) {
            cluster = this.shapeRun(cluster, end);
        }
        this.layout.carets[end] = this.pen;
        if (this.options.letterSpacing() != 0.0F) this.addLetterSpacing(start, end, firstGlyph);
    }

    private void findCluster(int start, int limit) {
        int end = this.isMirrored() ? UnicodeClusters.findVisualEnd(this.codepoints, start, limit) : UnicodeClusters.findEnd(this.codepoints, start, limit);
        this.clusterEnds[start] = end;
        for (int i = start; i < end; i++) {
            this.clusterStarts[i] = start;
        }
        boolean emoji = UnicodeClusters.isEmoji(this.codepoints, start, end);
        GlyphLook look = !emoji ? GlyphLook.TEXT : (((end - start) == 1) ? GlyphLook.EMOJI : GlyphLook.EMOJI_SEQUENCE);
        this.clusterEmojis[start] = emoji;
        this.clusterFaces[start] = FontFamily.MISSING;
        if (this.clusterDirections != null) this.clusterDirections[start] = RightToLeft.isLetter(this.codepoints[this.isMirrored() ? (end - 1) : start]);
        int base = this.findBase(start);
        int codepoint = this.findLetter(base);
        // Every file has spaces, so for marks without a letter, only the mark tells which one is right
        if ((base == start) && ((end - start) > 1) && (Character.isSpaceChar(codepoint) || (codepoint == DOTTED_CIRCLE))) codepoint = this.visibleCodepoint(start + 1);
        int variant = TextContent.variant(this.content.style(base));
        FontDescription description = this.content.font(base);
        if (description != null) {
            SmoothFont styleFont = StyleFonts.get(description);
            FontFamily styleFamily = (styleFont != null) ? styleFont.family() : null;
            if ((styleFamily != null) && this.useFont(start, styleFont, styleFamily.findFace(codepoint, variant, look))) return;
            if (this.minecraftFont(base) != null) return;
        }
        if (this.family != null) this.useFont(start, this.font, this.family.findFace(codepoint, variant, look));
    }

    /**
     * Returns if words from right to left are in reverse order here, so the marks of their letters are in front of them.
     */
    private boolean isMirrored() {
        return (this.clusterDirections != null) && (this.content.order() == TextOrder.VISUAL);
    }

    /**
     * Returns the character that a smooth font has to draw, or the first one if there are two of them.
     */
    private int findLetter(int index) {
        int codepoint = this.visibleCodepoint(index);
        return (this.clusterDirections != null) ? ArabicForms.firstLetter(codepoint) : codepoint;
    }

    private boolean isRightToLeft(int cluster) {
        return (this.clusterDirections != null) && this.clusterDirections[cluster];
    }

    /**
     * Returns the index of the main character of a cluster, like the letter that its accents or vowel points belong to. The style and the font of this character count for the whole cluster. It's the
     * first character, or the last one in words from right to left that are {@linkplain #isMirrored() in reverse order}.
     */
    private int findBase(int cluster) {
        return (this.isMirrored() && this.clusterDirections[cluster]) ? (this.clusterEnds[cluster] - 1) : cluster;
    }

    /**
     * Gives spaces and punctuation the same direction as the words from right to left next to them, so a whole sentence can get shaped at once. Invisible characters can also change the letters next to them.
     */
    private void connectWords(int start, int end) {
        boolean afterWord = false;
        // Where the spaces and the punctuation in front of the current cluster start
        int neutralStart = start;
        for (int cluster = start; cluster < end; cluster = this.clusterEnds[cluster]) {
            boolean word = this.clusterDirections[cluster];
            if (!word && ((this.clusterEnds[cluster] - cluster) == 1) && RightToLeft.isNeutral(this.visibleCodepoint(cluster))) continue;
            this.connectNeutrals(neutralStart, cluster, (neutralStart == start) ? word : afterWord, word);
            afterWord = word;
            neutralStart = this.clusterEnds[cluster];
        }
        this.connectNeutrals(neutralStart, end, afterWord, afterWord);
    }

    /**
     * Gives the spaces and the punctuation in a range the direction from right to left if there is a word in this direction next to them. If there is something else on the other side, like a number,
     * the punctuation that touches it keeps its direction.
     *
     * @param afterWord if there is a word from right to left in front of the range
     * @param beforeWord if there is a word from right to left behind the range
     */
    private void connectNeutrals(int start, int end, boolean afterWord, boolean beforeWord) {
        if (!afterWord && !beforeWord) return;
        int first = start;
        int last = end;
        while (!afterWord && (first < end) && !Character.isWhitespace(this.visibleCodepoint(first))) first++;
        while (!beforeWord && (last > start) && !Character.isWhitespace(this.visibleCodepoint(last - 1))) last--;
        // Without any space, everything belongs to the word
        boolean spaces = (first < end) && (last > start);
        Arrays.fill(this.clusterDirections, spaces ? first : start, spaces ? last : end, true);
    }

    /**
     * Returns the font from the style that Minecraft has to draw a character with, or NULL if there is none.
     *
     * <p>Smooth fonts ignore the fonts in styles and draw the text themselves. The only exceptions are icons, which don't get here, and sprites, because these aren't characters that a font could draw.</p>
     */
    @Nullable
    private FontDescription minecraftFont(int index) {
        FontDescription description = this.content.font(index);
        return ((this.family != null) && (description instanceof FontDescription.Resource)) ? null : description;
    }

    private boolean useFont(int cluster, @NotNull SmoothFont font, int face) {
        if (face == FontFamily.MISSING) return false;
        this.clusterFonts[cluster] = font;
        this.clusterFaces[cluster] = face;
        return true;
    }

    /**
     * Shapes the cluster together with all clusters after it that have the same font and style.
     *
     * @return where the next run starts
     */
    private int shapeRun(int start, int limit) {
        int end = this.clusterEnds[start];
        SmoothFont font = this.clusterFonts[start];
        FontFamily family = (font != null) ? font.family() : null;
        int face = this.clusterFaces[start];
        if ((family == null) || (face < 0)) {
            this.skipCluster(start);
            return end;
        }
        int variant = this.findVariant(start);
        boolean rightToLeft = this.isRightToLeft(start);
        if (this.isColoredEmoji(start, family)) {
            // One at a time, so the others don't change if the font has no picture for one of them
            if (!this.shapeGlyphs(start, end, font, family, face, FontVariant.PLAIN.ordinal(), true)) {
                int textFace = family.findFace(this.visibleCodepoint(start), variant, GlyphLook.TEXT);
                this.clusterFaces[start] = textFace;
                if ((textFace < 0) || !this.shapeGlyphs(start, end, font, family, textFace, variant, false)) {
                    if (textFace == FontFamily.MISSING) this.clusterFonts[start] = null;
                    this.skipCluster(start);
                }
            }
            return end;
        }
        while ((end < limit) && (this.clusterFonts[end] == font) && (this.clusterFaces[end] == face) && (this.findVariant(end) == variant) && (this.isRightToLeft(end) == rightToLeft) && !this.isColoredEmoji(end, family)) {
            end = this.clusterEnds[end];
        }
        if (!this.shapeGlyphs(start, end, font, family, face, variant, false)) {
            for (int cluster = start; cluster < end; cluster = this.clusterEnds[cluster]) {
                this.skipCluster(cluster);
            }
        }
        return end;
    }

    private int findVariant(int cluster) {
        return TextContent.variant(this.content.style(this.findBase(cluster)));
    }

    private boolean isColoredEmoji(int cluster, @NotNull FontFamily family) {
        if (!this.clusterEmojis[cluster]) return false;
        LoadedFace face = family.face(this.clusterFaces[cluster]);
        return (face != null) && face.hasColorGlyphs();
    }

    /**
     * Leaves space for a cluster that gets drawn with Minecraft's font, or whose file still loads.
     */
    private void skipCluster(int cluster) {
        this.layout.carets[cluster] = this.pen;
        if (this.clusterFonts[cluster] != null) {
            this.pen += PENDING_ADVANCE;
            return;
        }
        for (int i = cluster; i < this.clusterEnds[cluster]; i++) {
            int codepoint = this.minecraftCodepoint(i);
            if (codepoint != ArabicForms.NOTHING) this.pen += this.font.environment().minecraftAdvance(codepoint, this.content.createStyle(i, this.minecraftFont(i), false));
        }
    }

    /**
     * Returns what Minecraft's font has to draw for a character, or {@link ArabicForms#NOTHING}.
     */
    private int minecraftCodepoint(int index) {
        if (this.clusterDirections == null) return this.visibleCodepoint(index);
        if (this.minecraftCodepoints == null) {
            // Text that already came in visual order also already has the right forms
            boolean shaped = this.isMirrored() && !this.content.isReordered();
            this.minecraftCodepoints = shaped ? this.content.codepoints() : ArabicForms.shapeForMinecraft(this.content.codepoints(), this.content.length(), this.content.order());
        }
        return toVisibleCodepoint(this.minecraftCodepoints[index]);
    }

    /**
     * Adds the glyphs of a range that a single file can draw.
     *
     * @param needsPictures For colored emojis. If the file has no picture for a part of the range, nothing gets added.
     * @return false if nothing got added, so the caller has to use another file or leave space for the range
     */
    private boolean shapeGlyphs(int start, int end, @NotNull SmoothFont font, @NotNull FontFamily family, int face, int variant, boolean needsPictures) {
        LoadedFace loaded = family.face(face);
        if (loaded == null) return false;
        int synthesizedVariant = family.synthesizedVariant(face, variant);
        boolean rightToLeft = this.isRightToLeft(start);
        boolean reading = this.content.order() == TextOrder.READING;
        // AWT only tilts every glyph on its own, so the marks above and below a letter have to move together with it
        float slant = ((synthesizedVariant & FontVariant.ITALIC_FLAG) != 0) ? LoadedFace.ITALIC_SLANT : 0.0F;
        int charactersEnd = this.collectCharacters(start, end, rightToLeft, rightToLeft && !reading);
        GlyphVector vector = loaded.layoutFont(synthesizedVariant).layoutGlyphVector(LoadedFace.RENDER_CONTEXT, this.characters, this.firstCharacter, charactersEnd, rightToLeft ? Font.LAYOUT_RIGHT_TO_LEFT : Font.LAYOUT_LEFT_TO_RIGHT);
        int glyphCount = vector.getNumGlyphs();
        int[] glyphs = vector.getGlyphCodes(0, glyphCount, null);
        int[] glyphCharacters = vector.getGlyphCharIndices(0, glyphCount, null);
        if (needsPictures) {
            for (int glyph : glyphs) {
                if ((glyph < LoadedFace.FIRST_INVISIBLE_GLYPH) && !loaded.isVisible(glyph)) return false;
            }
        }
        int fontIndex = this.layout.addFont(font, this.getFontOffset(font, family));
        float letterScale = family.letterScale(face);
        // AWT doesn't know how wide glyphs are that only have an image
        float[] positions = loaded.hasImages() ? null : vector.getGlyphPositions(0, glyphCount + 1, null);
        float width = 0.0F;
        // How far everything moves to the right, because colored glyphs in front of it have another size than letters
        float shift = 0.0F;
        for (int i = 0; i < glyphCount; i++) {
            int glyph = glyphs[i];
            int codepointIndex = this.characterCodepoints[this.firstCharacter + glyphCharacters[i]];
            boolean invisible = glyph >= LoadedFace.FIRST_INVISIBLE_GLYPH;
            boolean colored = !invisible && loaded.isColorGlyph(glyph);
            float x = width;
            float y = 0.0F;
            float advance;
            if (positions != null) {
                x = shift + ((positions[i * 2] / LoadedFace.LAYOUT_SIZE) * letterScale);
                y = (positions[(i * 2) + 1] / LoadedFace.LAYOUT_SIZE) * letterScale;
                float unscaledAdvance = (positions[(i + 1) * 2] - positions[i * 2]) / LoadedFace.LAYOUT_SIZE;
                advance = unscaledAdvance * (colored ? family.emojiScale() : letterScale);
                if (colored) shift += unscaledAdvance * (family.emojiScale() - letterScale);
            } else {
                advance = invisible ? 0.0F : (loaded.tableAdvance(glyph) * (colored ? family.emojiScale() : letterScale));
                width += advance;
            }
            int cluster = this.clusterStarts[codepointIndex];
            float caret = this.layout.carets[cluster];
            // From right to left, the marks of a letter come first, but they can be anywhere above and below it, so only the letter itself knows where it starts
            boolean leftmost = rightToLeft ? (codepointIndex == this.findBase(cluster)) : (Float.isNaN(caret) || ((this.pen + x) < caret));
            if (leftmost) this.layout.carets[cluster] = this.pen + x;
            if (invisible || reading) continue;
            int style = this.content.style(codepointIndex);
            byte flags = 0;
            if (colored) {
                flags = GlyphLayout.COLORED;
            } else if (((style & TextContent.OBFUSCATED) != 0) && !Character.isWhitespace(this.codepoints[codepointIndex])) {
                flags = GlyphLayout.OBFUSCATED;
            }
            this.layout.addGlyph(glyph, fontIndex, face, colored ? FontVariant.PLAIN.ordinal() : synthesizedVariant, flags, this.pen + x - (y * slant), y, advance, codepointIndex, style, this.content.shadowColor(codepointIndex));
        }
        if (positions != null) width = shift + ((positions[glyphCount * 2] / LoadedFace.LAYOUT_SIZE) * letterScale);
        // Marks can have a width of their own, so the letter doesn't always start where the text does
        if (rightToLeft) this.layout.carets[reading ? this.clusterStarts[end - 1] : start] = this.pen;
        if (rightToLeft && reading) this.reverseCarets(start, end, this.pen + width);
        this.fillMissingCarets(start, end, this.pen + width);
        this.pen += width;
        return true;
    }

    /**
     * Text in reading order has to get longer with every character, so its carets are the distance from the right side of the range instead of the left one.
     */
    private void reverseCarets(int start, int end, float endCaret) {
        float previousCaret = endCaret;
        for (int cluster = start; cluster < end; cluster = this.clusterEnds[cluster]) {
            float caret = this.layout.carets[cluster];
            this.layout.carets[cluster] = this.pen + (endCaret - previousCaret);
            if (!Float.isNaN(caret)) previousCaret = caret;
        }
    }

    /**
     * Clusters that share one glyph with the cluster in front of them, and invisible ones, get the caret of the next cluster.
     */
    private void fillMissingCarets(int start, int end, float endCaret) {
        float nextCaret = endCaret;
        int cluster = end;
        while (cluster > start) {
            cluster = this.clusterStarts[cluster - 1];
            if (Float.isNaN(this.layout.carets[cluster])) {
                this.layout.carets[cluster] = nextCaret;
            } else {
                nextCaret = this.layout.carets[cluster];
            }
        }
    }

    /**
     * Fills {@link #characters} with a range and the text around it. A word can consist of multiple ranges, for example if some of its letters are bold, but all of its letters still have to be connected.
     *
     * @param reversed If the range is in visual order, but goes from right to left. Things like brackets already look the other way round there, and AWT turns them around too.
     * @return where the range ends in {@link #characters}
     */
    private int collectCharacters(int start, int end, boolean rightToLeft, boolean reversed) {
        // Only these languages have letters that get connected
        int contextLength = rightToLeft ? CONTEXT_LENGTH : 0;
        int contextStart = Math.max(0, start - contextLength);
        int contextEnd = Math.min(this.content.length(), end + contextLength);
        int count = reversed ? this.addCharacters(0, end, contextEnd, true) : this.addCharacters(0, contextStart, start, false);
        this.firstCharacter = count;
        int charactersEnd = this.addCharacters(count, start, end, reversed);
        count = reversed ? this.addCharacters(charactersEnd, contextStart, start, true) : this.addCharacters(charactersEnd, end, contextEnd, false);
        // Everything behind it is only left from other texts
        this.characters[count] = 0;
        return charactersEnd;
    }

    private int addCharacters(int count, int start, int end, boolean reversed) {
        for (int i = 0; i < (end - start); i++) {
            int index = reversed ? (end - 1 - i) : (start + i);
            int letter = this.findLetter(index);
            count = this.addCharacter(count, reversed ? UCharacter.getMirror(letter) : letter, index);
            if (letter != this.visibleCodepoint(index)) count = this.addCharacter(count, ArabicForms.alefOf(this.codepoints[index]), index);
        }
        return count;
    }

    private int addCharacter(int count, int codepoint, int index) {
        // One character always stays free for the end of the text
        if ((count + 3) > this.characters.length) {
            this.characters = Arrays.copyOf(this.characters, this.characters.length * 2);
            this.characterCodepoints = Arrays.copyOf(this.characterCodepoints, this.characters.length);
        }
        int written = Character.toChars(codepoint, this.characters, count);
        Arrays.fill(this.characterCodepoints, count, count + written, index);
        return count + written;
    }

    /**
     * Line breaks are normal spaces in text that only has one line. Fonts have no glyph for tabs.
     */
    private static int toVisibleCodepoint(int codepoint) {
        return ((codepoint == '\n') || (codepoint == '\t')) ? ' ' : codepoint;
    }

    private int visibleCodepoint(int index) {
        return toVisibleCodepoint(this.codepoints[index]);
    }

    /**
     * Returns how far the glyphs of a font have to move down, so icons are centered on the upper case letters of the text.
     */
    private float getFontOffset(@NotNull SmoothFont font, @NotNull FontFamily family) {
        if ((font == this.font) || !family.isCentered()) return 0.0F;
        FontMetrics metrics = family.metrics();
        return ((metrics.ascent(1.0F) - metrics.descent(1.0F)) - this.font.metrics().capHeight(1.0F)) / 2.0F;
    }

    private void addLetterSpacing(int start, int end, int firstGlyph) {
        float spacing = this.options.letterSpacing();
        int glyph = firstGlyph;
        float distance = 0.0F;
        for (int cluster = start; cluster < end; cluster = this.clusterEnds[cluster]) {
            // The Arabic letters Lam and Alef can share one glyph, so there is no gap between them
            boolean partOfNext = this.isRightToLeft(cluster) && (this.layout.carets[this.clusterEnds[cluster]] == this.layout.carets[cluster]);
            this.layout.carets[cluster] += distance;
            while ((glyph < this.layout.glyphCount()) && (this.layout.glyphCodepoint(glyph) < this.clusterEnds[cluster])) {
                this.layout.moveGlyph(glyph++, distance);
            }
            if (!partOfNext) distance += spacing;
        }
        this.layout.carets[end] += distance;
    }

    // ---------------------------------------- Lines ----------------------------------------

    /**
     * Splits a paragraph into lines, and moves its glyphs and carets into them.
     *
     * @param firstGlyph the first glyph of the paragraph
     * @param moreParagraphs if there is more text after the paragraph
     * @return if the text can't have any more lines
     */
    private boolean placeLines(int start, int end, int firstGlyph, boolean moreParagraphs) {
        float letterSpacing = this.options.letterSpacing();
        this.lineBreaker.breakLines(this.codepoints, this.clusterEnds, this.layout.carets, start, end, this.options.maxWidth(), letterSpacing);
        int glyph = firstGlyph;
        int glyphCount = this.layout.glyphCount();
        int placedGlyphs = firstGlyph;
        for (int line = 0; line < this.lineBreaker.lineCount(); line++) {
            boolean lastOfParagraph = (line + 1) == this.lineBreaker.lineCount();
            boolean full = (this.options.maxLines() > 0) && ((this.layout.lineCount() + 1) >= this.options.maxLines());
            boolean shortened = full && (!lastOfParagraph || moreParagraphs);
            int lineStart = this.lineBreaker.start(line);
            int lineEnd = this.lineBreaker.end(line);
            GlyphLayout ellipsis = null;
            if (shortened) {
                ellipsis = shape(this.font, this.content.createSingleCharacter(ELLIPSIS, Math.max(lineStart, lineEnd - 1)));
                if ((this.options.maxWidth() > 0.0F) && (ellipsis.width > this.options.maxWidth())) ellipsis = GlyphLayout.EMPTY;
                lineEnd = (ellipsis == GlyphLayout.EMPTY) ? lineStart : this.findShortenedEnd(lineStart, end, ellipsis.width);
            }
            float lineX = this.layout.carets[lineStart];
            float width = (lineEnd > lineStart) ? (this.layout.carets[lineEnd] - lineX - letterSpacing) : 0.0F;
            while ((glyph < glyphCount) && (this.layout.glyphCodepoint(glyph) < lineEnd)) {
                this.layout.placeGlyph(glyph++, placedGlyphs++, -lineX);
            }
            int nextStart = lastOfParagraph ? (end + 1) : this.lineBreaker.start(line + 1);
            while ((glyph < glyphCount) && (this.layout.glyphCodepoint(glyph) < nextStart)) glyph++;
            this.placeCarets(lineStart, lineEnd, shortened ? (this.content.length() + 1) : nextStart, lineX, width);
            if (this.content.order() != TextOrder.READING) {
                this.addMinecraftRuns(lineStart, lineEnd);
                if (this.family != null) this.addDecorations(lineStart, lineEnd, width);
            }
            if (shortened) {
                this.layout.removeGlyphs(placedGlyphs);
                this.layout.append(ellipsis, width, lineEnd);
                this.layout.markShortened();
                width += ellipsis.width;
            }
            this.layout.addLine(lineStart, lineEnd, width);
            if (shortened) return true;
        }
        this.layout.removeGlyphs(placedGlyphs);
        return false;
    }

    /**
     * Finds out how much text fits in front of the ellipsis.
     */
    private int findShortenedEnd(int lineStart, int paragraphEnd, float ellipsisWidth) {
        float maxWidth = this.options.maxWidth();
        int fittingEnd = lineStart;
        for (int cluster = lineStart; cluster < paragraphEnd; cluster = this.clusterEnds[cluster]) {
            float width = this.layout.carets[this.clusterEnds[cluster]] - this.layout.carets[lineStart];
            if ((maxWidth > 0.0F) && ((width + ellipsisWidth) > maxWidth)) break;
            // Leaves out spaces in front of the ellipsis
            if (!Character.isWhitespace(this.codepoints[cluster])) fittingEnd = this.clusterEnds[cluster];
        }
        return fittingEnd;
    }

    /**
     * Makes the carets relative to the start of the line. Everything between the visible end of the line and the start of the next one is hidden, so the carets there are at the end of the line.
     */
    private void placeCarets(int lineStart, int lineEnd, int nextStart, float lineX, float width) {
        float[] carets = this.layout.carets;
        for (int i = lineStart; i < Math.min(lineEnd, nextStart); i++) {
            carets[i] -= lineX;
        }
        for (int i = lineEnd; i < nextStart; i++) {
            carets[i] = width;
        }
    }

    private void addMinecraftRuns(int lineStart, int lineEnd) {
        int cluster = lineStart;
        while (cluster < lineEnd) {
            int runStart = cluster;
            while ((cluster < lineEnd) && (this.clusterFonts[cluster] == null)) {
                cluster = this.clusterEnds[cluster];
                // Minecraft's font can't add space between its characters
                if (this.options.letterSpacing() != 0.0F) break;
            }
            if (cluster > runStart) {
                FormattedCharSequence sequence = this.createSequence(runStart, cluster);
                if (sequence != FormattedCharSequence.EMPTY) this.layout.addMinecraftRun(new GlyphLayout.MinecraftRun(this.layout.lineCount(), this.layout.carets[runStart], sequence));
            } else {
                cluster = this.clusterEnds[cluster];
            }
        }
    }

    @NotNull
    private FormattedCharSequence createSequence(int start, int end) {
        int[] codepoints = new int[end - start];
        Style[] styles = new Style[codepoints.length];
        int length = 0;
        for (int i = start; i < end; i++) {
            int codepoint = this.minecraftCodepoint(i);
            if (codepoint == ArabicForms.NOTHING) continue;
            codepoints[length] = codepoint;
            // If a smooth font draws the rest of the text, it also draws the lines for the whole text
            styles[length++] = this.content.createStyle(i, this.minecraftFont(i), this.family == null);
        }
        if (length == 0) return FormattedCharSequence.EMPTY;
        int count = length;
        return sink -> {
            for (int i = 0; i < count; i++) {
                if (!sink.accept(i, styles[i], codepoints[i])) return false;
            }
            return true;
        };
    }

    private void addDecorations(int lineStart, int lineEnd, float width) {
        this.addDecorations(lineStart, lineEnd, width, TextContent.UNDERLINED);
        this.addDecorations(lineStart, lineEnd, width, TextContent.STRIKETHROUGH);
    }

    private void addDecorations(int lineStart, int lineEnd, float width, int styleFlag) {
        int partStart = -1;
        for (int cluster = lineStart; cluster < lineEnd; cluster = this.clusterEnds[cluster]) {
            boolean decorated = (this.content.style(cluster) & styleFlag) != 0;
            if ((partStart >= 0) && (!decorated || !this.content.haveSameColor(partStart, cluster))) {
                this.addDecoration(partStart, this.layout.carets[cluster], styleFlag);
                partStart = -1;
            }
            if (decorated && (partStart < 0)) partStart = cluster;
        }
        if (partStart >= 0) this.addDecoration(partStart, width, styleFlag);
    }

    private void addDecoration(int start, float endX, int styleFlag) {
        this.layout.addDecoration(new GlyphLayout.Decoration(styleFlag == TextContent.UNDERLINED, this.layout.lineCount(), this.layout.carets[start], endX, this.content.style(start), this.content.shadowColor(start)));
    }

}
