package de.keksuccino.persephone.rendering.font;

import com.ibm.icu.text.ArabicShaping;
import com.ibm.icu.text.ArabicShapingException;
import org.jetbrains.annotations.NotNull;
import java.text.Normalizer;

/**
 * Arabic letters look different at the start, in the middle and at the end of a word. Smooth fonts find the right look on their own, but Minecraft's font can't do that, so the game replaces the letters with special characters for every look,
 * the presentation forms. They only exist for the most common letters, and smooth fonts often don't have them. So smooth fonts always need the letters, and Minecraft's font always needs the forms.
 */
final class ArabicForms {

    /** Stands for characters that Minecraft's font doesn't draw, because the character next to them already contains them. */
    static final int NOTHING = -1;

    /** The areas with one or two letters per form. All others are words and decorations, which have no better replacement. */
    private static final int FIRST_EXTENDED_FORM = 0xFB50;
    private static final int LAST_EXTENDED_FORM = 0xFBFF;
    private static final int FIRST_FORM = 0xFE70;
    private static final int LAST_FORM = 0xFEFC;
    /** The letters Lam and Alef always get drawn as one character if they follow each other. */
    private static final int FIRST_LAM_ALEF = 0xFEF5;
    private static final int LAM = 0x644;
    private static final int TATWEEL = 0x640;

    private static final char[] EXTENDED_LETTERS = findLetters(FIRST_EXTENDED_FORM, LAST_EXTENDED_FORM);
    private static final char[] LETTERS = findLetters(FIRST_FORM, LAST_FORM);

    private ArabicForms() {
    }

    /**
     * Creates a table with the letter for every form from the first to the last one. Forms that stand for more than one letter stay as they are. For marks like vowel points, Unicode adds a space or a
     * connecting line that they are shown on, which gets removed here.
     */
    @NotNull
    private static char[] findLetters(int first, int last) {
        char[] letters = new char[(last - first) + 1];
        for (int i = 0; i < letters.length; i++) {
            String text = Normalizer.normalize(Character.toString(first + i), Normalizer.Form.NFKC);
            boolean mark = (text.length() == 2) && ((text.charAt(0) == ' ') || (text.charAt(0) == TATWEEL));
            letters[i] = mark ? text.charAt(1) : ((text.length() == 1) ? text.charAt(0) : (char)(first + i));
        }
        return letters;
    }

    /**
     * Returns the letter of a form, and every other character as it is. The forms for Lam and Alef stay, because they stand for two letters, see {@link #alefOf(int)}.
     */
    static int toLetter(int codepoint) {
        if ((codepoint < FIRST_EXTENDED_FORM) || (codepoint > LAST_FORM)) return codepoint;
        if (codepoint <= LAST_EXTENDED_FORM) return EXTENDED_LETTERS[codepoint - FIRST_EXTENDED_FORM];
        return (codepoint >= FIRST_FORM) ? LETTERS[codepoint - FIRST_FORM] : codepoint;
    }

    /**
     * Returns the Alef in a form for Lam and Alef, which is the second letter of the two.
     *
     * @return 0 for everything else
     */
    static int alefOf(int codepoint) {
        if ((codepoint < FIRST_LAM_ALEF) || (codepoint > LAST_FORM)) return 0;
        return switch ((codepoint - FIRST_LAM_ALEF) / 2) {
            case 0 -> 0x622;
            case 1 -> 0x623;
            case 2 -> 0x625;
            default -> 0x627;
        };
    }

    /**
     * Returns the first letter a smooth font has to draw for a character.
     */
    static int firstLetter(int codepoint) {
        return (alefOf(codepoint) != 0) ? LAM : codepoint;
    }

    /**
     * Replaces letters with their forms like the game does it, so Minecraft's font draws them like everywhere else.
     *
     * @param order can't be {@link TextOrder#TYPED}
     * @return one character for every codepoint, or {@link #NOTHING}
     */
    @NotNull
    static int[] shapeForMinecraft(@NotNull int[] codepoints, int length, @NotNull TextOrder order) {
        char[] characters = new char[length];
        for (int i = 0; i < length; i++) {
            characters[i] = Character.isBmpCodePoint(codepoints[i]) ? (char)codepoints[i] : '\uFFFD';
        }
        // Without this option, Lam and Alef would become a single character. It puts a space in the place of the Alef.
        int options = ArabicShaping.LETTERS_SHAPE | ArabicShaping.LAMALEF_NEAR;
        try {
            new ArabicShaping(options | ((order == TextOrder.VISUAL) ? ArabicShaping.TEXT_DIRECTION_VISUAL_LTR : ArabicShaping.TEXT_DIRECTION_LOGICAL)).shape(characters, 0, length);
        } catch (ArabicShapingException ex) {
            // The game draws the letters as they are then
            return codepoints;
        }
        int[] result = new int[length];
        for (int i = 0; i < length; i++) {
            boolean hidden = (codepoints[i] == UnicodeClusters.ZERO_WIDTH_JOINER) || ((characters[i] == ' ') && RightToLeft.isLetter(codepoints[i]));
            result[i] = hidden ? NOTHING : (Character.isBmpCodePoint(codepoints[i]) ? characters[i] : codepoints[i]);
        }
        return result;
    }

}
