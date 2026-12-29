package de.keksuccino.persephone.media.subtitle.shape;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.aat.Metamorphosis;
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

    /** Everything from this character on stands upright in vertical text. The ones before it get rotated. */
    private static final int FIRST_UPRIGHT = 0x02F1;
    private static final int FRACTION_SLASH = 0x2044;
    /**
     * Longer runs get split. Some steps need time that grows with the square of the length, for example when thousands of marks belong to the same letter, so a single line could stop everything for minutes. Real
     * lines are much shorter.
     */
    private static final int PART_LENGTH = 1024;
    /** No part gets added behind that many glyphs. Texts only get there if a broken font replaces every letter with a lot of glyphs. */
    private static final int MAX_GLYPHS = 1 << 20;

    private final Map<OpenTypeFont, ShapingFont> fonts = new IdentityHashMap<>();
    private final GlyphBuffer buffer = new GlyphBuffer();
    private final LookupEngine engine = new LookupEngine(this.buffer);
    private final GlyphMapper mapper = new GlyphMapper();
    private final MarkPlacer markPlacer = new MarkPlacer();
    /**
     * The glyphs of a vertical run that belong to characters standing upright, before any substitution. Glyphs that the font puts there instead keep their horizontal advance. Vertical signs in subtitles are made
     * for exactly this, and in most fonts it's the same as the vertical one anyway.
     */
    private final BitSet uprightGlyphs = new BitSet();
    private ShapingFont lastFont;

    /**
     * Shapes a run: text with one font, one direction and one script. {@link BidiText} finds out what belongs to the same run.
     *
     * @param codepoints The text, at least from contextStart to contextEnd. Doesn't get changed.
     * @param start First character of the run.
     * @param end Behind the last character of the run.
     * @param contextStart Characters from here to start don't get shaped, but they decide if letters at the start of the run are joined with something before them. The same as start if there are
     * none.
     * @param contextEnd The same for the characters behind the run. The same as end if there are none.
     * @param script From {@link BidiText#resolveScripts(int[], int, int, Character.UnicodeScript[])}.
     * @param language A language code like <code>en</code> or <code>zh-Hant</code>, for fonts that have different letters for some languages. Null takes the most common language of the script.
     * @param rightToLeft If the run gets read from right to left, so if it has an odd level in {@link BidiText#getLevels(int[], int, int, boolean, boolean, byte[])}. That's not the direction of the
     * whole paragraph. The characters always have the order in which they get read, so don't turn them around, and don't mirror brackets. That happens in here.
     * @param vertical Takes the glyphs for vertical text, and the vertical advances for everything that stands upright in it. The run is still a horizontal one.
     * @param kerning If the font may change the distance between certain letters.
     * @param ligatures If the font may replace letters with common ligatures. Those that are required to write the script correctly don't depend on it.
     * @param target Gets replaced.
     */
    public void shape(@NotNull OpenTypeFont font, int @NotNull [] codepoints, int start, int end, int contextStart, int contextEnd, @NotNull Character.UnicodeScript script, @Nullable String language, boolean rightToLeft, boolean vertical, boolean kerning, boolean ligatures, @NotNull GlyphRun target) {
        ShapingFont shapingFont = this.getFont(font);
        int options = (rightToLeft ? ShapePlan.RIGHT_TO_LEFT : 0) | (vertical ? ShapePlan.VERTICAL : 0) | (kerning ? ShapePlan.KERNING : 0) | (ligatures ? ShapePlan.LIGATURES : 0);
        ShapePlan plan = shapingFont.getPlan(script, language, options);
        int partCount = (end - start + PART_LENGTH - 1) / PART_LENGTH;
        target.length = 0;
        for (int i = 0; i < partCount && target.length < MAX_GLYPHS; i++) {
            // The target goes from left to right
            int part = rightToLeft ? partCount - 1 - i : i;
            this.shapePart(shapingFont, plan, codepoints, getPartStart(codepoints, start, end, part), getPartStart(codepoints, start, end, part + 1), contextStart, contextEnd, target);
        }
    }

    /**
     * The first character of a part of a run, which is the one behind a space if there is one in the area.
     */
    private static int getPartStart(int[] codepoints, int start, int end, int part) {
        int position = start + part * PART_LENGTH;
        if (part == 0 || position >= end) {
            return Math.min(position, end);
        }
        for (int i = position; i > position - PART_LENGTH / 2; i--) {
            if (codepoints[i - 1] == ' ') {
                return i;
            }
        }
        return position;
    }

    private void shapePart(ShapingFont shapingFont, ShapePlan plan, int[] codepoints, int start, int end, int contextStart, int contextEnd, GlyphRun target) {
        OpenTypeFont font = shapingFont.font;
        boolean rightToLeft = plan.has(ShapePlan.RIGHT_TO_LEFT);
        boolean vertical = plan.has(ShapePlan.VERTICAL);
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
        this.setMasks(plan, backwards);
        this.substitute(shapingFont, plan, backwards);
        this.position(shapingFont, plan, vertical, backwards);
        plan.shaper.finish(buffer, font);
        target.append(buffer, backwards, shapingFont.spaceGlyph);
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
        if (this.lastFont.metamorphosis == null) {
            // Some shapers add circles later
            this.uprightGlyphs.set(font.getGlyph(CharacterData.DOTTED_CIRCLE));
        }
        this.uprightGlyphs.clear(0);
        for (int i = 0; i < this.buffer.length; i++) {
            // The box for missing characters and replaced spaces belong to the normal glyphs
            if (this.buffer.codepoints[i] >= FIRST_UPRIGHT && this.buffer.glyphs[i] != 0 && this.buffer.getSpaceData(i) == GlyphMapper.NO_SPACE) {
                this.uprightGlyphs.set(this.buffer.glyphs[i]);
            }
        }
    }

    private void setMasks(ShapePlan plan, boolean backwards) {
        if (plan.hasFractions()) {
            this.markFractions(plan, backwards);
        }
        plan.shaper.setMasks(this.buffer);
        if (plan.placesMarks) {
            MarkPlacer.generalizeClasses(this.buffer);
        }
    }

    /**
     * The digits around a fraction slash become small ones. The numerator is always the one on the left.
     */
    private void markFractions(ShapePlan plan, boolean backwards) {
        GlyphBuffer buffer = this.buffer;
        int beforeMask = plan.fractionMask | (backwards ? plan.denominatorMask : plan.numeratorMask);
        int behindMask = plan.fractionMask | (backwards ? plan.numeratorMask : plan.denominatorMask);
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
        if (font.metamorphosis != null) {
            font.metamorphosis.apply(this.buffer, plan.metamorphosisFlags, backwards);
            this.engine.startRun(font.font, font.definitions, backwards);
            Metamorphosis.hideDeletedGlyphs(this.buffer, plan.usesPositions);
            return;
        }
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
        this.mapper.setSpaceWidths();
        if (font.tracking != 0) {
            this.addTracking(font.tracking);
        }
        // Without any positions, marks still have to sit on the letter in front of them. Fonts with morx already are made for that
        boolean movesMarks = !plan.usesPositions && !backwards && font.metamorphosis == null;
        if (plan.markAdvances == ScriptShaper.MarkAdvances.CLEAR_BEFORE_POSITIONING) {
            this.clearMarkAdvances(movesMarks);
        }
        if (plan.usesPositions) {
            plan.features.position(this.engine);
        }
        if (plan.usesKerningTable && plan.kerningMask != 0) {
            font.kerning.apply(this.engine, plan.kerningMask, backwards);
        }
        if (plan.appleKerning != null) {
            plan.appleKerning.apply(this.engine, font.font, buffer, plan.kerningMask, backwards);
        }
        if (plan.markAdvances == ScriptShaper.MarkAdvances.CLEAR_AFTER_POSITIONING) {
            this.clearMarkAdvances(movesMarks);
        }
        if (buffer.hasIgnorables) {
            for (int i = 0; i < buffer.length; i++) {
                if (buffer.isIgnorable(i)) {
                    buffer.advances[i] = 0;
                    buffer.offsetsX[i] = 0;
                }
            }
        }
        Attachments.resolve(buffer, backwards);
        if (plan.placesMarks) {
            this.markPlacer.place(font.font, vertical ? this.uprightGlyphs : null, buffer, backwards, plan.has(ShapePlan.RIGHT_TO_LEFT));
        }
    }

    /**
     * Letters and their marks count as one.
     */
    private void addTracking(int tracking) {
        for (int i = 0; i < this.buffer.length; i++) {
            if (i == 0 || !this.buffer.isContinuation(i)) {
                this.buffer.advances[i] += tracking;
            }
        }
    }

    /**
     * @param uprightGlyphs The glyphs that use their vertical advance, or null if the text isn't vertical.
     */
    static int getAdvance(OpenTypeFont font, BitSet uprightGlyphs, int glyph) {
        return (uprightGlyphs != null && uprightGlyphs.get(glyph)) ? font.getScaledVerticalAdvance(glyph) : font.getScaledAdvance(glyph);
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

}
