package de.keksuccino.persephone.media.subtitle.shape;

import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.text.BreakIterator;
import java.util.Arrays;
import java.util.Locale;

import static de.keksuccino.persephone.media.subtitle.shape.unicode.LineBreakData.*;

/**
 * Finds out where a text can get split into lines, with the algorithm of Unicode Standard Annex #14. It knows for example that "12:30", "p.m." and "50 °C" belong together, and that no Japanese line can start with a comma.
 * {@link BreakIterator} isn't enough for that, because its rules are much simpler and split all of these.<br><br>
 *
 * Two things are different from the annex, because its result looks wrong there: a line never ends behind a slash if a letter follows, like in "km/h" and "and/or", and several signs in a row stay together, like in "C++".<br><br>
 *
 * The rules decide about every place between two characters, and the first one that fits wins, so <b>their order matters</b>. Every one of them has its name from the annex next to it. Marks belong to the character before them, and both
 * together are a <b>unit</b> here, so no rule has to care about them.<br><br>
 *
 * The scripts of Thailand, Laos, Myanmar and Cambodia have no spaces between words, so that needs a dictionary. Java only has one for Thai. Lines in the other ones can only end at spaces and punctuation.<br><br>
 *
 * Not thread-safe, because it keeps its memory for the next text.
 */
public final class LineBreaks {

    /** The classes of what is in front of the text and behind it. */
    private static final int START = 62;
    private static final int END = 63;

    private static final long HARD_BREAKS = setOf(BK, CR, LF, NL);
    private static final long LETTERS = setOf(AL, HL);
    private static final long HYPHENS = setOf(HY, HH);
    private static final long EMOJIS_AND_IDEOGRAPHS = setOf(ID, EB, EM);
    private static final long KOREAN = setOf(JL, JV, JT, H2, H3);
    /** Units that keep their marks for themselves, see rule LB9. */
    private static final long WITHOUT_MARKS = HARD_BREAKS | setOf(SP, ZW);
    private static final long BEFORE_OPENING_QUOTE = HARD_BREAKS | setOf(START, OP, QU, GL, SP, ZW);
    private static final long BEHIND_CLOSING_QUOTE = HARD_BREAKS | setOf(SP, GL, WJ, CL, QU, CP, EX, IS, SY, ZW, END);
    private static final long BEFORE_LEADING_HYPHEN = HARD_BREAKS | setOf(START, SP, ZW, CB, GL);

    private static final int DOTTED_CIRCLE = CharacterData.DOTTED_CIRCLE;
    private static final int FIRST_THAI = 0xE00;
    private static final int LAST_THAI = 0xE7F;

    /** NULL until a text needs it. */
    @Nullable
    private BreakIterator thaiWords;
    /** The class of every unit, its character without the marks, and the index of its last character. */
    private int[] classes = new int[64];
    private int[] characters = new int[64];
    private int[] ends = new int[64];
    private int count;

    private static long setOf(int... classes) {
        long set = 0L;
        for (int value : classes) set |= 1L << value;
        return set;
    }

    private static boolean contains(long set, int value) {
        return ((set >>> value) & 1L) != 0L;
    }

    /**
     * @param length How many characters the text has.
     * @param target Gets true for every character that can be the last one of a line, and false for all others. A line ends behind the spaces, not in front of them. The last character is always true.
     */
    public void find(int @NotNull [] text, int length, boolean @NotNull [] target) {
        Arrays.fill(target, 0, length, false);
        if (length == 0) return;
        this.collectUnits(text, length);
        // The last unit that isn't a space
        int visible = -1;
        int flagParts = 0;
        for (int i = 0; i < (this.count - 1); i++) {
            if (this.classes[i] != SP) visible = i;
            flagParts = (this.classes[i] == RI) ? (flagParts + 1) : 0;
            target[this.ends[i]] = this.canEndAfter(i, visible, flagParts, text);
        }
        target[length - 1] = true;
        this.addThaiWords(text, length, target);
    }

    /**
     * Rules LB9 and LB10: marks and joiners belong to the unit before them. Without one that can have marks, they count as a letter.
     */
    private void collectUnits(int[] text, int length) {
        if (this.classes.length < length) {
            int size = Math.max(length, this.classes.length * 2);
            this.classes = new int[size];
            this.characters = new int[size];
            this.ends = new int[size];
        }
        this.count = 0;
        for (int i = 0; i < length; i++) {
            int character = text[i];
            int type = getLineBreakClass(character);
            if ((type == CM) || (type == ZWJ)) {
                if ((this.count > 0) && !contains(WITHOUT_MARKS, this.classes[this.count - 1])) {
                    this.ends[this.count - 1] = i;
                    continue;
                }
                type = AL;
                character = 'A';
            }
            this.classes[this.count] = type;
            this.characters[this.count] = character;
            this.ends[this.count] = i;
            this.count++;
        }
    }

    private int getClass(int unit) {
        if (unit < 0) return START;
        return (unit < this.count) ? this.classes[unit] : END;
    }

    private boolean isType(int unit, byte type) {
        return Character.getType(this.characters[unit]) == type;
    }

    /**
     * If a line can end behind a unit.
     *
     * @param visible The last unit up to this one that isn't a space. -1 if there is none.
     * @param flagParts How many regional indicators follow each other directly before this place.
     */
    private boolean canEndAfter(int unit, int visible, int flagParts, int[] text) {
        int before = this.classes[unit];
        int behind = this.classes[unit + 1];
        int beforeSpaces = this.getClass(visible);
        // LB4, LB5
        if (contains(HARD_BREAKS, before)) return (before != CR) || (behind != LF);
        // LB6, LB7
        if (contains(HARD_BREAKS, behind) || (behind == SP) || (behind == ZW)) return false;
        // LB8
        if (beforeSpaces == ZW) return true;
        // LB8a
        if (getLineBreakClass(text[this.ends[unit]]) == ZWJ) return false;
        // LB11, LB12
        if ((before == WJ) || (behind == WJ) || (before == GL)) return false;
        // LB12a
        if ((behind == GL) && (before != SP) && !contains(HYPHENS, before)) return false;
        // LB13
        if ((behind == CL) || (behind == CP) || (behind == EX) || (behind == SY)) return false;
        // LB14
        if (beforeSpaces == OP) return false;
        // LB15a
        if ((beforeSpaces == QU) && this.isType(visible, Character.INITIAL_QUOTE_PUNCTUATION) && contains(BEFORE_OPENING_QUOTE, this.getClass(visible - 1))) return false;
        // LB15b
        if ((behind == QU) && this.isType(unit + 1, Character.FINAL_QUOTE_PUNCTUATION) && contains(BEHIND_CLOSING_QUOTE, this.getClass(unit + 2))) return false;
        // LB15c, LB15d
        if (behind == IS) return (before == SP) && (this.getClass(unit + 2) == NU);
        // LB16
        if (((beforeSpaces == CL) || (beforeSpaces == CP)) && (behind == NS)) return false;
        // LB17
        if ((beforeSpaces == B2) && (behind == B2)) return false;
        // LB18
        if (before == SP) return true;
        // LB19, LB19a
        if (((behind == QU) && this.staysWithQuoteBehind(unit)) || ((before == QU) && this.staysWithQuoteBefore(unit))) return false;
        // LB20
        if ((before == CB) || (behind == CB)) return true;
        return !this.isWord(unit, before, behind) && !this.isNumber(unit, before, behind) && !this.isSyllable(unit, before, behind) && !this.isEmoji(unit, before, behind, flagParts);
    }

    /**
     * Quotation marks only allow a break between East Asian characters, because all others have spaces around them where a line can end.
     */
    private boolean staysWithQuoteBehind(int unit) {
        return !this.isType(unit + 1, Character.INITIAL_QUOTE_PUNCTUATION) || !isEastAsian(this.characters[unit]) || (this.getClass(unit + 2) == END) || !isEastAsian(this.characters[unit + 2]);
    }

    private boolean staysWithQuoteBefore(int unit) {
        return !this.isType(unit, Character.FINAL_QUOTE_PUNCTUATION) || !isEastAsian(this.characters[unit + 1]) || (unit == 0) || !isEastAsian(this.characters[unit - 1]);
    }

    /**
     * If two units belong together because they are letters, or something that belongs to them.
     */
    private boolean isWord(int unit, int before, int behind) {
        // LB20a
        if (contains(HYPHENS, before) && contains(LETTERS, behind) && contains(BEFORE_LEADING_HYPHEN, this.getClass(unit - 1))) return true;
        // LB21
        if ((behind == BA) || contains(HYPHENS, behind) || (behind == NS) || (before == BB)) return true;
        // LB21a
        if (contains(HYPHENS, before) && (this.getClass(unit - 1) == HL) && (behind != HL)) return true;
        // LB21b, but for all letters and not only for the Hebrew ones
        if ((before == SY) && contains(LETTERS, behind)) return true;
        // LB22
        if (behind == IN) return true;
        // LB23
        if ((contains(LETTERS, before) && (behind == NU)) || ((before == NU) && contains(LETTERS, behind))) return true;
        // LB28, LB29
        if ((contains(LETTERS, before) || (before == IS)) && contains(LETTERS, behind)) return true;
        // LB30
        if ((contains(LETTERS, before) || (before == NU)) && (behind == OP)) return !isEastAsian(this.characters[unit + 1]);
        return (before == CP) && (contains(LETTERS, behind) || (behind == NU)) && !isEastAsian(this.characters[unit]);
    }

    /**
     * If two units are parts of the same number, with everything in front of it and behind it, like {@code $(1,234.50)} and {@code 100%}.
     */
    private boolean isNumber(int unit, int before, int behind) {
        boolean prefix = (before == PR) || (before == PO);
        boolean postfix = (behind == PR) || (behind == PO);
        // This isn't in the annex
        if (prefix && postfix) return true;
        // LB23a
        if (((before == PR) && contains(EMOJIS_AND_IDEOGRAPHS, behind)) || (contains(EMOJIS_AND_IDEOGRAPHS, before) && (behind == PO))) return true;
        // LB24
        if ((prefix && contains(LETTERS, behind)) || (contains(LETTERS, before) && postfix)) return true;
        // LB25
        if (postfix) return this.endsWithNumber(((before == CL) || (before == CP)) ? (unit - 1) : unit);
        if (prefix && (behind == OP)) return this.getClass(unit + ((this.getClass(unit + 2) == IS) ? 3 : 2)) == NU;
        return (behind == NU) && (prefix || (before == HY) || (before == IS) || this.endsWithNumber(unit));
    }

    /**
     * If there is a digit, and maybe points, commas and slashes behind it.
     */
    private boolean endsWithNumber(int unit) {
        while ((this.getClass(unit) == SY) || (this.getClass(unit) == IS)) unit--;
        return this.getClass(unit) == NU;
    }

    /**
     * If two units are parts of the same syllable, in Korean or in scripts like Balinese.
     */
    private boolean isSyllable(int unit, int before, int behind) {
        // LB26
        if ((before == JL) && contains(KOREAN, behind) && (behind != JT)) return true;
        if (((before == JV) || (before == H2)) && ((behind == JV) || (behind == JT))) return true;
        if (((before == JT) || (before == H3)) && (behind == JT)) return true;
        // LB27
        if ((contains(KOREAN, before) && (behind == PO)) || ((before == PR) && contains(KOREAN, behind))) return true;
        // LB28a
        boolean consonantBehind = (behind == AK) || (this.characters[unit + 1] == DOTTED_CIRCLE);
        if (before == AP) return consonantBehind || (behind == AS);
        if (this.isBase(unit)) return (behind == VF) || (behind == VI) || (this.isBase(unit + 1) && (this.getClass(unit + 2) == VF));
        return (before == VI) && consonantBehind && this.isBase(unit - 1);
    }

    /**
     * If a unit is a letter that signs of such a syllable can belong to.
     */
    private boolean isBase(int unit) {
        int type = this.getClass(unit);
        return (type == AK) || (type == AS) || ((type == AL) && (this.characters[unit] == DOTTED_CIRCLE));
    }

    /**
     * If two units are the same emoji.
     */
    private boolean isEmoji(int unit, int before, int behind, int flagParts) {
        // LB30a
        if ((before == RI) && (behind == RI)) return (flagParts & 1) != 0;
        // LB30b
        return (behind == EM) && ((before == EB) || (this.isType(unit, Character.UNASSIGNED) && CharacterData.isPictograph(this.characters[unit])));
    }

    /**
     * For the rules, a Thai text is a single long word, so the ends of the real ones have to get added.
     */
    private void addThaiWords(int[] text, int length, boolean[] target) {
        for (int start = 0; start < length; start++) {
            if (!isThai(text[start])) continue;
            int end = start + 1;
            while ((end < length) && isThai(text[end])) end++;
            if (this.thaiWords == null) this.thaiWords = BreakIterator.getLineInstance(Locale.forLanguageTag("th"));
            this.thaiWords.setText(new String(text, start, end - start));
            // The end of the last word is also the end of the Thai text, and the rules know what comes after that
            for (int word = this.thaiWords.next(); (word != BreakIterator.DONE) && (word < (end - start)); word = this.thaiWords.next()) target[start + word - 1] = true;
            start = end;
        }
    }

    private static boolean isThai(int character) {
        return (character >= FIRST_THAI) && (character <= LAST_THAI);
    }

}
