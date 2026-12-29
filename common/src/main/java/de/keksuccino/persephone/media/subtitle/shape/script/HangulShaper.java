package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.FeatureMap;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;
import org.jetbrains.annotations.NotNull;

/**
 * Korean syllables normally are single characters. They can also consist of jamos, which are the letters for the leading consonant (L), the vowel (V) and the trailing consonant (T). The font either has a
 * glyph for the whole syllable, or features that make the jamos fit together.
 */
final class HangulShaper extends ScriptShaper {

    private static final int L_BASE = 0x1100;
    private static final int V_BASE = 0x1161;
    /** One before the first trailing consonant, because 0 stands for none. */
    private static final int T_BASE = 0x11A7;
    private static final int S_BASE = 0xAC00;
    private static final int L_COUNT = 19;
    private static final int V_COUNT = 21;
    private static final int T_COUNT = 28;
    private static final int S_COUNT = L_COUNT * V_COUNT * T_COUNT;

    /** Values for {@link GlyphBuffer#setScriptData(int, int)}. */
    private static final int LEADING = 1;
    private static final int VOWEL = 2;
    private static final int TRAILING = 3;

    private OpenTypeFont font;
    private final int[] masks = new int[TRAILING + 1];

    @Override
    public void collectFeatures(@NotNull FeatureMap.Builder builder) {
        builder.add("ljmo", 0);
        builder.add("vjmo", 0);
        builder.add("tjmo", 0);
    }

    @Override
    public void initialize(@NotNull FeatureMap features, @NotNull OpenTypeFont font) {
        this.font = font;
        this.masks[LEADING] = features.getMask("ljmo");
        this.masks[VOWEL] = features.getMask("vjmo");
        this.masks[TRAILING] = features.getMask("tjmo");
    }

    @Override
    @NotNull
    public MarkAdvances getMarkAdvances() {
        return MarkAdvances.KEEP;
    }

    @Override
    @NotNull
    public CompositionMode getCompositionMode() {
        return CompositionMode.NONE;
    }

    private static boolean isLeading(int codepoint) {
        return codepoint >= 0x1100 && codepoint <= 0x115F || codepoint >= 0xA960 && codepoint <= 0xA97C;
    }

    private static boolean isVowel(int codepoint) {
        return codepoint >= 0x1160 && codepoint <= 0x11A7 || codepoint >= 0xD7B0 && codepoint <= 0xD7C6;
    }

    private static boolean isTrailing(int codepoint) {
        return codepoint >= 0x11A8 && codepoint <= 0x11FF || codepoint >= 0xD7CB && codepoint <= 0xD7FB;
    }

    /**
     * The jamos that syllables with an own character consist of. All others are old ones.
     */
    private static boolean isModernLeading(int codepoint) {
        return codepoint >= L_BASE && codepoint < L_BASE + L_COUNT;
    }

    private static boolean isModernVowel(int codepoint) {
        return codepoint >= V_BASE && codepoint < V_BASE + V_COUNT;
    }

    private static boolean isModernTrailing(int codepoint) {
        return codepoint > T_BASE && codepoint < T_BASE + T_COUNT;
    }

    private static boolean isSyllable(int codepoint) {
        return codepoint >= S_BASE && codepoint < S_BASE + S_COUNT;
    }

    private static boolean isToneMark(int codepoint) {
        return codepoint == 0x302E || codepoint == 0x302F;
    }

    @Override
    public void prepareText(@NotNull GlyphBuffer buffer) {
        buffer.startOutput();
        // The syllable in the output that a tone mark can belong to. Empty if both are the same
        int start = 0;
        int end = 0;
        while (buffer.index < buffer.length) {
            int codepoint = buffer.codepoints[buffer.index];
            if (isToneMark(codepoint)) {
                this.placeToneMark(buffer, codepoint, start, end);
                start = end = buffer.outputLength;
                continue;
            }
            start = buffer.outputLength;
            if (isLeading(codepoint) && buffer.index + 1 < buffer.length && isVowel(buffer.codepoints[buffer.index + 1])) {
                end = this.prepareJamos(buffer, codepoint);
            } else if (isSyllable(codepoint)) {
                end = this.prepareSyllable(buffer, codepoint);
            } else {
                buffer.next();
                // A dotted circle stands for any syllable
                end = (codepoint == CharacterData.DOTTED_CIRCLE) ? start + 1 : start;
            }
        }
        buffer.finishOutput();
    }

    /**
     * Tone marks come behind the syllable in the text, but stand in front of it. Fonts where the mark has no width can move it themselves.
     */
    private void placeToneMark(GlyphBuffer buffer, int codepoint, int start, int end) {
        int glyph = this.font.getGlyph(codepoint);
        boolean hasWidth = glyph == 0 || this.font.getAdvance(glyph) != 0;
        if (start < end && end == buffer.outputLength) {
            buffer.next();
            if (hasWidth) {
                buffer.mergeOutputClusters(start, end + 1);
                buffer.rotate(end, start);
            }
        } else if (this.font.getGlyph(CharacterData.DOTTED_CIRCLE) != 0) {
            // There is no syllable
            insertCharacter(buffer, hasWidth ? codepoint : CharacterData.DOTTED_CIRCLE, 0);
            insertCharacter(buffer, hasWidth ? CharacterData.DOTTED_CIRCLE : codepoint, 0);
            buffer.index++;
        } else {
            buffer.next();
        }
    }

    /**
     * A leading consonant, a vowel, and maybe a trailing consonant.
     *
     * @return The end of the syllable in the output.
     */
    private int prepareJamos(GlyphBuffer buffer, int leading) {
        int start = buffer.outputLength;
        int vowel = buffer.codepoints[buffer.index + 1];
        int trailing = (buffer.index + 2 < buffer.length && isTrailing(buffer.codepoints[buffer.index + 2])) ? buffer.codepoints[buffer.index + 2] : 0;
        int count = (trailing == 0) ? 2 : 3;
        if (isModernLeading(leading) && isModernVowel(vowel) && (trailing == 0 || isModernTrailing(trailing))) {
            int syllable = S_BASE + (leading - L_BASE) * V_COUNT * T_COUNT + (vowel - V_BASE) * T_COUNT + ((trailing == 0) ? 0 : trailing - T_BASE);
            if (this.font.getGlyph(syllable) != 0) {
                buffer.mergeClusters(buffer.index, buffer.index + count);
                buffer.setCharacter(buffer.index, syllable);
                buffer.next();
                buffer.index += count - 1;
                return start + 1;
            }
        }
        for (int i = 0; i < count; i++) {
            buffer.setScriptData(buffer.index, LEADING + i);
            buffer.next();
        }
        buffer.mergeOutputClusters(start, buffer.outputLength);
        return buffer.outputLength;
    }

    /**
     * A syllable with an own character, and maybe a trailing consonant behind it. Gets taken apart if the font doesn't have it.
     *
     * @return The end of the syllable in the output. The start if it isn't one that can have a tone mark.
     */
    private int prepareSyllable(GlyphBuffer buffer, int syllable) {
        int start = buffer.outputLength;
        boolean hasGlyph = this.font.getGlyph(syllable) != 0;
        int index = syllable - S_BASE;
        int leading = L_BASE + index / (V_COUNT * T_COUNT);
        int vowel = V_BASE + index / T_COUNT % V_COUNT;
        int trailing = T_BASE + index % T_COUNT;
        int next = (buffer.index + 1 < buffer.length) ? buffer.codepoints[buffer.index + 1] : 0;
        if (trailing == T_BASE && isModernTrailing(next)) {
            int combined = syllable + next - T_BASE;
            if (this.font.getGlyph(combined) != 0) {
                buffer.mergeClusters(buffer.index, buffer.index + 2);
                buffer.setCharacter(buffer.index, combined);
                buffer.next();
                buffer.index++;
                return start + 1;
            }
        }
        // An old trailing consonant only fits to the jamos of the syllable
        boolean hasOldTrailing = hasGlyph && trailing == T_BASE && isTrailing(next);
        if ((!hasGlyph || hasOldTrailing) && this.font.getGlyph(leading) != 0 && this.font.getGlyph(vowel) != 0 && (trailing == T_BASE || this.font.getGlyph(trailing) != 0)) {
            insertCharacter(buffer, leading, LEADING);
            insertCharacter(buffer, vowel, VOWEL);
            if (trailing != T_BASE) {
                insertCharacter(buffer, trailing, TRAILING);
            }
            buffer.index++;
            if (hasOldTrailing) {
                buffer.setScriptData(buffer.index, TRAILING);
                buffer.next();
            }
            buffer.mergeOutputClusters(start, buffer.outputLength);
            return buffer.outputLength;
        }
        buffer.next();
        return hasGlyph ? start + 1 : start;
    }

    private static void insertCharacter(GlyphBuffer buffer, int codepoint, int data) {
        int target = buffer.insert();
        if (target >= 0) {
            buffer.setCharacter(target, codepoint);
            buffer.setScriptData(target, data);
        }
    }

    @Override
    public void setMasks(@NotNull GlyphBuffer buffer) {
        for (int i = 0; i < buffer.length; i++) {
            buffer.masks[i] |= this.masks[buffer.getScriptData(i)];
        }
    }

}
