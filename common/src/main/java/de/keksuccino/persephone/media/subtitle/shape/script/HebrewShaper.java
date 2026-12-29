package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.FeatureMap;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.opentype.OpenTypeTags;
import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;
import de.keksuccino.persephone.media.subtitle.shape.unicode.Compositions;
import org.jetbrains.annotations.NotNull;

/**
 * Hebrew letters can have several points at the same time. Older fonts can't place them, but have finished letters with points instead.
 */
final class HebrewShaper extends ScriptShaper {

    /** The block with the finished letters. Normal compositions never create them. */
    private static final int FIRST_PRESENTATION_FORM = 0xFB1D;
    private static final int LAST_PRESENTATION_FORM = 0xFB4E;

    /** Combining classes after {@link CharacterData#getCombiningClass(int)}. */
    private static final int CLASS_PATAH = 20;
    private static final int CLASS_QAMATS = 21;
    private static final int CLASS_SHEVA = 22;
    private static final int CLASS_HIRIQ = 23;
    private static final int CLASS_METEG = 25;

    private boolean hasMarkPositions;

    @Override
    public void initialize(@NotNull FeatureMap features, @NotNull OpenTypeFont font) {
        this.hasMarkPositions = features.getMask("mark") != 0;
    }

    @Override
    public int getRequiredPositionScript() {
        return OpenTypeTags.of("hebr");
    }

    @Override
    public int compose(@NotNull Compositions compositions, int first, int second) {
        int composed = compositions.compose(first, second);
        if (composed != 0 || this.hasMarkPositions || second < 0x05B4 || second > 0x05C2) {
            return composed;
        }
        for (int candidate = FIRST_PRESENTATION_FORM; candidate <= LAST_PRESENTATION_FORM; candidate++) {
            long parts = compositions.decompose(candidate);
            if (parts == ((long) first << 32 | second)) {
                return candidate;
            }
        }
        // The dots of shin come before dagesh here, which is the other way around in the decompositions
        if (second == 0x05BC) {
            return (first == 0xFB2A) ? 0xFB2C : (first == 0xFB2B) ? 0xFB2D : 0;
        }
        return 0;
    }

    @Override
    public void reorderMarks(@NotNull GlyphBuffer buffer, int start, int end) {
        for (int i = start + 2; i < end; i++) {
            int first = buffer.getCombiningClass(i - 2);
            int second = buffer.getCombiningClass(i - 1);
            int third = buffer.getCombiningClass(i);
            // In these combinations, meteg stands between both vowels
            if ((first == CLASS_PATAH || first == CLASS_QAMATS) && (second == CLASS_SHEVA || second == CLASS_HIRIQ) && (third == CLASS_METEG || third == CharacterData.CLASS_BELOW)) {
                buffer.mergeClusters(i - 1, i + 1);
                buffer.rotate(i, i - 1);
                break;
            }
        }
    }

}
