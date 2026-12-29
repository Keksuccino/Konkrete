package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.FeatureMap;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import org.jetbrains.annotations.NotNull;

/**
 * Thai and Lao. The vowel am is a single character, but consists of a circle above the letter before it and of another vowel behind that letter. Tone marks, which come before it in the text, have to be
 * above the circle.
 */
final class ThaiShaper extends ScriptShaper {

    private final boolean replacesForms;
    private OpenTypeFont font;

    /**
     * @param replacesForms If the font has no features for Thai, so that the shaper has to move the marks.
     */
    ThaiShaper(boolean replacesForms) {
        this.replacesForms = replacesForms;
    }

    @Override
    public void initialize(@NotNull FeatureMap features, @NotNull OpenTypeFont font) {
        this.font = font;
    }

    @Override
    public boolean hasFallbackPositions() {
        return false;
    }

    @Override
    public void prepareText(@NotNull GlyphBuffer buffer) {
        boolean found = false;
        for (int i = 0; i < buffer.length; i++) {
            found |= isAm(buffer.codepoints[i]);
        }
        if (found) {
            splitAm(buffer);
        }
        if (this.replacesForms) {
            ThaiForms.apply(buffer, this.font);
        }
    }

    private static void splitAm(GlyphBuffer buffer) {
        buffer.startOutput();
        while (buffer.index < buffer.length) {
            int codepoint = buffer.codepoints[buffer.index];
            if (!isAm(codepoint)) {
                buffer.next();
                continue;
            }
            int circle = buffer.insert();
            int vowel = buffer.insert();
            buffer.index++;
            if (circle < 0 || vowel < 0) {
                continue;
            }
            // Both scripts have the same order of characters
            buffer.setCharacter(circle, codepoint - 0x0E33 + 0x0E4D);
            buffer.setContinuation(circle);
            buffer.setCharacter(vowel, codepoint - 1);
            int start = circle;
            while (start > 0 && isAbove(buffer.codepoints[start - 1])) {
                start--;
            }
            if (start < circle) {
                buffer.mergeOutputClusters(start, vowel + 1);
                buffer.rotate(circle, start);
            } else if (start > 0) {
                // The circle belongs to the letter in front of it
                buffer.mergeOutputClusters(start - 1, vowel + 1);
            }
        }
        buffer.finishOutput();
    }

    /**
     * The Thai or Lao vowel am. The blocks of both scripts have the same structure, only 0x80 apart.
     */
    private static boolean isAm(int codepoint) {
        return (codepoint & ~0x80) == 0x0E33;
    }

    /**
     * Vowels and tones above the letter.
     */
    private static boolean isAbove(int codepoint) {
        int thai = codepoint & ~0x80;
        return thai >= 0x0E34 && thai <= 0x0E37 || thai >= 0x0E47 && thai <= 0x0E4E || thai == 0x0E31 || thai == 0x0E3B;
    }

}
