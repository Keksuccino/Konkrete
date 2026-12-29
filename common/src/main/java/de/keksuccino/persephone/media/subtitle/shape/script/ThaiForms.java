package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;

/**
 * Moves Thai vowels and tones for fonts that have no features for it. They must not hit tall consonants, consonants with a part below the line, or each other. Older fonts have moved versions of the marks
 * as characters in the Private Use Area. Windows and Mac fonts have them at different places.
 */
final class ThaiForms {

    /** The marks that have moved versions. In the strings behind it, the character at the same index is the moved one, for Windows and for Mac. */
    private static final String LOWERED = "\u0E48\u0E49\u0E4A\u0E4B\u0E4C\u0E38\u0E39\u0E3A";
    private static final String LOWERED_WINDOWS = "\uF70A\uF70B\uF70C\uF70D\uF70E\uF718\uF719\uF71A";
    private static final String LOWERED_MAC = "\uF88B\uF88E\uF891\uF894\uF897\uF89B\uF89C\uF89D";
    private static final String LOWERED_LEFT = "\u0E48\u0E49\u0E4A\u0E4B\u0E4C";
    private static final String LOWERED_LEFT_WINDOWS = "\uF705\uF706\uF707\uF708\uF709";
    private static final String LOWERED_LEFT_MAC = "\uF88C\uF88F\uF892\uF895\uF898";
    private static final String LEFT = "\u0E48\u0E49\u0E4A\u0E4B\u0E4C\u0E31\u0E34\u0E35\u0E36\u0E37\u0E47\u0E4D";
    private static final String LEFT_WINDOWS = "\uF713\uF714\uF715\uF716\uF717\uF710\uF701\uF702\uF703\uF704\uF712\uF711";
    private static final String LEFT_MAC = "\uF88A\uF88D\uF890\uF893\uF896\uF884\uF885\uF886\uF887\uF888\uF889\uF899";
    /** Consonants without their part below the line. */
    private static final String SHORTENED = "\u0E0D\u0E10";
    private static final String SHORTENED_WINDOWS = "\uF70F\uF700";
    private static final String SHORTENED_MAC = "\uF89A\uF89E";

    private static final int NO_MARK = 0;
    private static final int VOWEL_ABOVE = 1;
    private static final int VOWEL_BELOW = 2;
    private static final int TONE = 3;

    private ThaiForms() {
    }

    private static int getMarkType(int codepoint) {
        return switch (codepoint) {
            case 0x0E31, 0x0E34, 0x0E35, 0x0E36, 0x0E37, 0x0E47, 0x0E4D, 0x0E4E -> VOWEL_ABOVE;
            case 0x0E38, 0x0E39, 0x0E3A -> VOWEL_BELOW;
            case 0x0E48, 0x0E49, 0x0E4A, 0x0E4B, 0x0E4C -> TONE;
            default -> NO_MARK;
        };
    }

    static void apply(GlyphBuffer buffer, OpenTypeFont font) {
        int base = 0;
        // If the consonant goes up into the place of the marks, and if there still is nothing above or below it
        boolean tall = false;
        boolean freeAbove = false;
        boolean freeBelow = false;
        for (int i = 0; i < buffer.length; i++) {
            int codepoint = buffer.codepoints[i];
            int type = getMarkType(codepoint);
            if (type == NO_MARK) {
                base = i;
                tall = codepoint == 0x0E1B || codepoint == 0x0E1D || codepoint == 0x0E1F;
                freeAbove = codepoint >= 0x0E01 && codepoint <= 0x0E2E;
                freeBelow = freeAbove && codepoint != 0x0E0E && codepoint != 0x0E0F;
                continue;
            }
            if (type == VOWEL_BELOW) {
                if (freeBelow) {
                    replace(buffer, base, font, SHORTENED, SHORTENED_WINDOWS, SHORTENED_MAC);
                } else {
                    replace(buffer, i, font, LOWERED, LOWERED_WINDOWS, LOWERED_MAC);
                }
                freeBelow = false;
                continue;
            }
            if (tall) {
                // The second mark on it still has to stay on the left, but has its normal height
                if (type == TONE && freeAbove) {
                    replace(buffer, i, font, LOWERED_LEFT, LOWERED_LEFT_WINDOWS, LOWERED_LEFT_MAC);
                } else if (type == TONE || freeAbove) {
                    replace(buffer, i, font, LEFT, LEFT_WINDOWS, LEFT_MAC);
                }
                tall = freeAbove;
            } else if (type == TONE && freeAbove) {
                replace(buffer, i, font, LOWERED, LOWERED_WINDOWS, LOWERED_MAC);
            }
            freeAbove = false;
        }
    }

    private static void replace(GlyphBuffer buffer, int i, OpenTypeFont font, String characters, String windows, String mac) {
        int index = characters.indexOf(buffer.codepoints[i]);
        if (index < 0) {
            return;
        }
        // Private characters have no properties, so this one keeps the ones it had
        if (font.getGlyph(windows.charAt(index)) != 0) {
            buffer.codepoints[i] = windows.charAt(index);
        } else if (font.getGlyph(mac.charAt(index)) != 0) {
            buffer.codepoints[i] = mac.charAt(index);
        }
    }

}
