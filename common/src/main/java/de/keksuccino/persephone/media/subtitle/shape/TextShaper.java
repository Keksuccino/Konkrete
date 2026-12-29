package de.keksuccino.persephone.media.subtitle.shape;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.Attachments;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.LookupEngine;
import de.keksuccino.persephone.media.subtitle.shape.script.ScriptShaper;
import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.BitSet;
import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Finds the glyphs for a text and their positions with everything that the font defines for it: ligatures, alternate forms, joined letters, kerning, and marks above and below letters.<br><br>
 *
 * Keeps what it learned about the fonts it was used with, so there should be one for a whole subtitle track. Not thread-safe.
 */
public final class TextShaper {

    private static final int DOTTED_CIRCLE = 0x25CC;
    /** Everything from this character on stands upright in vertical text. The ones before it get rotated. */
    private static final int FIRST_UPRIGHT = 0x02F1;
    private static final int FRACTION_SLASH = 0x2044;

    private final Map<OpenTypeFont, ShapingFont> fonts = new IdentityHashMap<>();
    private final GlyphBuffer buffer = new GlyphBuffer();
    private final LookupEngine engine = new LookupEngine(this.buffer);
    private final GlyphMapper mapper = new GlyphMapper();
    private final MarkPlacer markPlacer = new MarkPlacer();
    /** The glyphs of a vertical run that belong to characters standing upright, before any substitution. */
    private final BitSet uprightGlyphs = new BitSet();
    private ShapingFont lastFont;

    /**
     * Shapes a run: text with one font, one direction and one script. {@link BidiText} finds out what belongs to the same run.
     *
     * @param codepoints The text, at least from contextStart to contextEnd. Doesn't get changed.
     * @param start First character of the run.
     * @param end Behind the last character of the run.
     * @param contextStart Characters from here to start don't get shaped, but they decide if letters at the start of the run are joined with something before them. The same as start if there are none.
     * @param contextEnd The same for the characters behind the run. The same as end if there are none.
     * @param script From {@link BidiText#resolveScripts(int[], int, int, Character.UnicodeScript[])}.
     * @param language A language code like <code>en</code> or <code>zh-Hant</code>, for fonts that have different letters for some languages. Null takes the most common language of the script.
     * @param vertical Takes the glyphs for vertical text, and the vertical advances for everything that stands upright in it. The run is still a horizontal one.
     * @param kerning If the font may change the distance between certain letters.
     * @param ligatures If the font may replace letters with common ligatures. Those that are required to write the script correctly don't depend on it.
     * @param target Gets replaced.
     */
    public void shape(@NotNull OpenTypeFont font, int @NotNull [] codepoints, int start, int end, int contextStart, int contextEnd, @NotNull Character.UnicodeScript script, @Nullable String language, boolean rightToLeft, boolean vertical, boolean kerning, boolean ligatures, @NotNull GlyphRun target) {
        ShapingFont shapingFont = this.getFont(font);
        int options = (rightToLeft ? ShapePlan.RIGHT_TO_LEFT : 0) | (vertical ? ShapePlan.VERTICAL : 0) | (kerning ? ShapePlan.KERNING : 0) | (ligatures ? ShapePlan.LIGATURES : 0);
        ShapePlan plan = shapingFont.getPlan(script, language, options);
        GlyphBuffer buffer = this.buffer;
        buffer.reset(end - start);
        buffer.setContext(codepoints, start, end, contextStart, contextEnd);
        for (int i = start; i < end; i++) {
            buffer.add(codepoints[i], i);
            buffer.masks[i - start] = plan.features.initialMask;
        }
        this.formClusters();
        boolean reversed = !plan.hasNaturalDirection && (rightToLeft || !this.isNumber());
        if (reversed) {
            // Lookups expect the letters in their natural order. The result is the same as the text in its real direction
            this.reverseClusters();
        }
        // The direction of the letters in the buffer
        boolean backwards = rightToLeft != reversed;
        plan.shaper.prepareText(buffer);
        if (rightToLeft) {
            this.mirror(plan);
        }
        this.mapper.map(font, buffer, plan.shaper);
        if (vertical) {
            this.collectUprightGlyphs(font);
        }
        this.setMasks(plan, rightToLeft);
        this.substitute(shapingFont, plan, backwards);
        this.position(shapingFont, plan, vertical, backwards);
        plan.shaper.finish(buffer, font);
        this.write(target, backwards);
        if (buffer.hasIgnorables) {
            this.hideIgnorables(shapingFont.spaceGlyph, target, backwards);
        }
    }

    private ShapingFont getFont(OpenTypeFont font) {
        // Neighbored runs normally have the same font
        if (this.lastFont == null || this.lastFont.font != font) {
            this.lastFont = this.fonts.computeIfAbsent(font, ShapingFont::new);
        }
        return this.lastFont;
    }

    /**
     * Characters that look like a single one have to stay together: letters with their marks, and emojis that consist of several ones.
     */
    private void formClusters() {
        GlyphBuffer buffer = this.buffer;
        boolean found = false;
        for (int i = 0; i < buffer.length; i++) {
            int codepoint = buffer.codepoints[i];
            if (codepoint < 0x300) {
                continue;
            }
            if (isRegionalIndicator(codepoint)) {
                // Two of them are a flag
                if (i > 0 && isRegionalIndicator(buffer.codepoints[i - 1]) && !buffer.isContinuation(i - 1)) {
                    buffer.setContinuation(i);
                }
            } else if (codepoint >= 0x1F3FB && codepoint <= 0x1F3FF || codepoint == 0xFF9E || codepoint == 0xFF9F || codepoint >= 0xE0020 && codepoint <= 0xE007F) {
                // Skin colors, the voice marks of narrow katakana, and tags of flags
                buffer.setContinuation(i);
            } else if (buffer.isJoiner(i)) {
                buffer.setContinuation(i);
                if (i + 1 < buffer.length && CharacterData.isPictograph(buffer.codepoints[i + 1])) {
                    buffer.setContinuation(i + 1);
                    i++;
                }
            }
            found |= buffer.isContinuation(i);
        }
        if (found) {
            int first = 0;
            for (int i = 1; i <= buffer.length; i++) {
                if (i == buffer.length || !buffer.isContinuation(i)) {
                    buffer.mergeClusters(first, i);
                    first = i;
                }
            }
        }
    }

    private static boolean isRegionalIndicator(int codepoint) {
        return codepoint >= 0x1F1E6 && codepoint <= 0x1F1FF;
    }

    /**
     * If the text has digits but no letters. Numbers go from left to right in all scripts.
     */
    private boolean isNumber() {
        boolean found = false;
        for (int i = 0; i < this.buffer.length; i++) {
            int category = this.buffer.getCategory(i);
            if (category >= Character.UPPERCASE_LETTER && category <= Character.OTHER_LETTER) {
                return false;
            }
            found |= category == Character.DECIMAL_DIGIT_NUMBER || isRegionalIndicator(this.buffer.codepoints[i]);
        }
        return found;
    }

    /**
     * Turns the text around, but not the characters that belong together.
     */
    private void reverseClusters() {
        GlyphBuffer buffer = this.buffer;
        int first = 0;
        for (int i = 1; i <= buffer.length; i++) {
            if (i == buffer.length || !buffer.isContinuation(i)) {
                buffer.reverse(first, i);
                first = i;
            }
        }
        buffer.reverse(0, buffer.length);
    }

    /**
     * Replaces brackets and other characters with a direction in text from right to left. If the font only has the normal ones, it can still have a feature for that.
     */
    private void mirror(ShapePlan plan) {
        GlyphBuffer buffer = this.buffer;
        for (int i = 0; i < buffer.length; i++) {
            int codepoint = buffer.codepoints[i];
            int mirrored = CharacterData.getMirrored(codepoint);
            if (mirrored != codepoint && this.lastFont.font.getGlyph(mirrored) != 0) {
                buffer.setCharacter(i, mirrored);
            } else {
                buffer.masks[i] |= plan.mirrorMask;
            }
        }
    }

    private void collectUprightGlyphs(OpenTypeFont font) {
        this.uprightGlyphs.clear();
        // Some shapers add circles later
        this.uprightGlyphs.set(font.getGlyph(DOTTED_CIRCLE));
        this.uprightGlyphs.clear(0);
        for (int i = 0; i < this.buffer.length; i++) {
            // The box for missing characters and replaced spaces belong to the normal glyphs
            if (this.buffer.codepoints[i] >= FIRST_UPRIGHT && this.buffer.glyphs[i] != 0 && this.buffer.getSpaceData(i) == GlyphMapper.NO_SPACE) {
                this.uprightGlyphs.set(this.buffer.glyphs[i]);
            }
        }
    }

    private void setMasks(ShapePlan plan, boolean rightToLeft) {
        if (plan.hasFractions()) {
            this.markFractions(plan, rightToLeft);
        }
        plan.shaper.setMasks(this.buffer);
        if (plan.placesMarks) {
            MarkPlacer.generalizeClasses(this.buffer);
        }
    }

    /**
     * The digits around a fraction slash become small ones.
     */
    private void markFractions(ShapePlan plan, boolean rightToLeft) {
        GlyphBuffer buffer = this.buffer;
        int beforeMask = plan.fractionMask | (rightToLeft ? plan.denominatorMask : plan.numeratorMask);
        int behindMask = plan.fractionMask | (rightToLeft ? plan.numeratorMask : plan.denominatorMask);
        for (int i = 0; i < buffer.length; i++) {
            if (buffer.codepoints[i] != FRACTION_SLASH) {
                continue;
            }
            int first = i;
            while (first > 0 && buffer.getCategory(first - 1) == Character.DECIMAL_DIGIT_NUMBER) {
                first--;
            }
            int last = i;
            while (last + 1 < buffer.length && buffer.getCategory(last + 1) == Character.DECIMAL_DIGIT_NUMBER) {
                last++;
            }
            if (first == i || last == i) {
                continue;
            }
            for (int j = first; j < i; j++) {
                buffer.masks[j] |= beforeMask;
            }
            buffer.masks[i] |= plan.fractionMask;
            for (int j = i + 1; j <= last; j++) {
                buffer.masks[j] |= behindMask;
            }
            i = last;
        }
    }

    private void substitute(ShapingFont font, ShapePlan plan, boolean backwards) {
        this.engine.startRun(font.font, font.definitions, backwards);
        for (int stage = 0; stage < plan.features.getStageCount(); stage++) {
            plan.features.substitute(this.engine, stage);
            plan.shaper.finishStage(stage, this.buffer, this.engine);
        }
    }

    private void position(ShapingFont font, ShapePlan plan, boolean vertical, boolean backwards) {
        GlyphBuffer buffer = this.buffer;
        buffer.clearPositions();
        for (int i = 0; i < buffer.length; i++) {
            int glyph = buffer.glyphs[i];
            buffer.advances[i] = getAdvance(font.font, vertical ? this.uprightGlyphs : null, glyph);
        }
        if (this.mapper.hasReplacedSpaces()) {
            this.setSpaceWidths(font.font);
        }
        ScriptShaper.MarkAdvances markAdvances = plan.shaper.getMarkAdvances();
        // Without any positions, marks still have to sit on the letter in front of them
        boolean movesMarks = !plan.usesPositions && !backwards;
        if (markAdvances == ScriptShaper.MarkAdvances.CLEAR_BEFORE_POSITIONING) {
            this.clearMarkAdvances(movesMarks);
        }
        if (plan.usesPositions) {
            plan.features.position(this.engine);
        }
        if (plan.usesKerningTable && plan.kerningMask != 0) {
            this.engine.applyKerning(font.kerning, plan.kerningMask);
        }
        if (markAdvances == ScriptShaper.MarkAdvances.CLEAR_AFTER_POSITIONING) {
            this.clearMarkAdvances(movesMarks);
        }
        if (buffer.hasIgnorables) {
            for (int i = 0; i < buffer.length; i++) {
                if (buffer.isIgnorable(i)) {
                    buffer.advances[i] = 0;
                    buffer.offsetsX[i] = 0;
                    buffer.offsetsY[i] = 0;
                }
            }
        }
        Attachments.resolve(buffer, backwards);
        if (plan.placesMarks) {
            this.markPlacer.place(font.font, vertical ? this.uprightGlyphs : null, buffer, backwards, plan.has(ShapePlan.RIGHT_TO_LEFT));
        }
    }

    /**
     * @param uprightGlyphs The glyphs that use their vertical advance, or null if the text isn't vertical.
     */
    static int getAdvance(OpenTypeFont font, BitSet uprightGlyphs, int glyph) {
        return (uprightGlyphs != null && uprightGlyphs.get(glyph)) ? font.getScaledVerticalAdvance(glyph) : font.getScaledAdvance(glyph);
    }

    /**
     * Spaces that the font doesn't have got the glyph of the normal space. Only their width is different.
     */
    private void setSpaceWidths(OpenTypeFont font) {
        GlyphBuffer buffer = this.buffer;
        int em = font.scale(font.getUnitsPerEm());
        for (int i = 0; i < buffer.length; i++) {
            int kind = buffer.isLigated(i) ? GlyphMapper.NO_SPACE : buffer.getSpaceData(i);
            switch (kind) {
                case GlyphMapper.NO_SPACE, GlyphMapper.SPACE_NORMAL -> {
                }
                case GlyphMapper.SPACE_4_OF_18_EM -> buffer.advances[i] = (int) (em * 4L / 18);
                case GlyphMapper.SPACE_LIKE_DIGIT -> this.setWidthOf(font, i, "0123456789");
                case GlyphMapper.SPACE_LIKE_PERIOD -> this.setWidthOf(font, i, ".,");
                case GlyphMapper.SPACE_NARROW -> buffer.advances[i] /= 2;
                default -> buffer.advances[i] = (em + kind / 2) / kind;
            }
        }
    }

    /**
     * Gives a space the width of the first of some characters that the font has.
     */
    private void setWidthOf(OpenTypeFont font, int i, String characters) {
        for (int j = 0; j < characters.length(); j++) {
            int glyph = font.getGlyph(characters.charAt(j));
            if (glyph != 0) {
                this.buffer.advances[i] = font.getScaledAdvance(glyph);
                return;
            }
        }
    }

    private void clearMarkAdvances(boolean move) {
        GlyphBuffer buffer = this.buffer;
        for (int i = 0; i < buffer.length; i++) {
            if (buffer.isMark(i)) {
                if (move) {
                    buffer.offsetsX[i] -= buffer.advances[i];
                }
                buffer.advances[i] = 0;
            }
        }
    }

    /**
     * Copies the glyphs in their order on the screen.
     */
    private void write(GlyphRun target, boolean backwards) {
        GlyphBuffer buffer = this.buffer;
        int length = buffer.length;
        target.ensureCapacity(length);
        target.length = length;
        for (int i = 0; i < length; i++) {
            int source = backwards ? length - 1 - i : i;
            target.glyph[i] = buffer.glyphs[source];
            target.cluster[i] = buffer.clusters[source];
            target.advanceX[i] = buffer.advances[source];
            target.offsetX[i] = buffer.offsetsX[source];
            target.offsetY[i] = buffer.offsetsY[source];
        }
    }

    /**
     * Gives invisible characters the glyph of a space, but without a width. If the font has no space, they disappear, and their cluster moves on to a neighbor.
     */
    private void hideIgnorables(int spaceGlyph, GlyphRun target, boolean backwards) {
        int count = 0;
        for (int i = 0; i < target.length; i++) {
            boolean ignorable = this.buffer.isIgnorable(backwards ? target.length - 1 - i : i);
            if (ignorable && spaceGlyph == 0) {
                this.passClusterOn(target, i, count);
                continue;
            }
            target.glyph[count] = ignorable ? spaceGlyph : target.glyph[i];
            target.cluster[count] = target.cluster[i];
            target.advanceX[count] = target.advanceX[i];
            target.offsetX[count] = target.offsetX[i];
            target.offsetY[count++] = target.offsetY[i];
        }
        target.length = count;
    }

    /**
     * @param removed The glyph that disappears.
     * @param end The end of the glyphs that are in front of it and stay.
     */
    private static void passClusterOn(GlyphRun target, int removed, int end) {
        int cluster = target.cluster[removed];
        int next = removed + 1;
        if (next < target.length && target.cluster[next] == cluster) {
            return;
        }
        if (end > 0) {
            int old = target.cluster[end - 1];
            for (int i = end - 1; i >= 0 && cluster < old && target.cluster[i] == old; i--) {
                target.cluster[i] = cluster;
            }
        } else if (next < target.length) {
            int old = target.cluster[next];
            for (int i = next; i < target.length && cluster < old && target.cluster[i] == old; i++) {
                target.cluster[i] = cluster;
            }
        }
    }

}
