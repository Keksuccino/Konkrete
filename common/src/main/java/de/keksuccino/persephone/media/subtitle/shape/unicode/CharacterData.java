package de.keksuccino.persephone.media.subtitle.shape.unicode;

/**
 * Properties of characters. Everything that Java knows itself comes from {@link Character}.
 */
public final class CharacterData {

    /** Stands for a missing letter that marks belong to. */
    public static final int DOTTED_CIRCLE = 0x25CC;

    /** Results of {@link #getJoiningType(int)}. Left and right are the sides on the screen, so letters with the type right only connect to the letter before them. */
    public static final int JOINS_NEVER = 0;
    public static final int JOINS_LEFT = 1;
    public static final int JOINS_RIGHT = 2;
    public static final int JOINS_BOTH = 3;
    /** The Syriac letter alaph, which has forms of its own. */
    public static final int JOINS_ALAPH = 4;
    /** The Syriac letters dalath and rish. They join like {@link #JOINS_RIGHT}, but alaph has a special form behind them. */
    public static final int JOINS_DALATH_RISH = 5;
    /** Marks and invisible characters. The letters around them join as if they weren't there. */
    public static final int JOINS_TRANSPARENT = 6;

    /** Combining classes from Unicode that don't depend on the script. The mark sits at this place next to the letter. */
    public static final int CLASS_ATTACHED_BELOW_LEFT = 200;
    public static final int CLASS_ATTACHED_BELOW = 202;
    public static final int CLASS_ATTACHED_ABOVE = 214;
    public static final int CLASS_ATTACHED_ABOVE_RIGHT = 216;
    public static final int CLASS_BELOW_LEFT = 218;
    public static final int CLASS_BELOW = 220;
    public static final int CLASS_BELOW_RIGHT = 222;
    public static final int CLASS_ABOVE_LEFT = 228;
    public static final int CLASS_ABOVE = 230;
    public static final int CLASS_ABOVE_RIGHT = 232;
    public static final int CLASS_DOUBLE_BELOW = 233;
    public static final int CLASS_DOUBLE_ABOVE = 234;

    /**
     * Replaces the combining classes 10 to 35. Unicode gave every Hebrew and Arabic mark its own class, but not in the order in which fonts expect them. The Hebrew order is the one of the SBL Hebrew
     * font manual: first the dots of shin, then dagesh and rafe, then the vowels. In Arabic, shadda has to come before the vowels.
     */
    private static final byte[] REORDERED_CLASSES = {22, 15, 16, 17, 23, 18, 19, 20, 21, 14, 24, 12, 25, 13, 10, 11, 26, 28, 29, 30, 31, 32, 33, 27, 34, 35};

    /**
     * The number that decides about the order of marks behind the same letter. 0 for everything that must keep its place. It's the Canonical_Combining_Class with changes for scripts where fonts need
     * another order.
     */
    public static int getCombiningClass(int codepoint) {
        if (codepoint < 0x300) {
            return 0;
        }
        int combiningClass = UnicodeTables.find(UnicodeTables.COMBINING_CLASSES, codepoint);
        if (combiningClass < 0) {
            return 0;
        }
        if (combiningClass >= 10 && combiningClass <= 35) {
            return REORDERED_CLASSES[combiningClass - 10];
        }
        return switch (combiningClass) {
            // The length marks of Telugu and the Thai vowels below the letter come before the virama, which has 9
            case 84 -> 4;
            case 91 -> 5;
            case 103 -> 3;
            // The Tibetan vowel u comes before the ones above the letter
            case 130 -> 132;
            case 132 -> 131;
            default -> switch (codepoint) {
                // The Tai Tham sakot and the Tibetan padma gdan come last
                case 0x1A60, 0xFC6 -> 254;
                // The Tibetan tsa phru comes before the vowels
                case 0xF39 -> 127;
                default -> combiningClass;
            };
        };
    }

    /**
     * The character that looks like the mirror image of another one, or the same one if there is none. Text from right to left uses it for brackets.
     */
    public static int getMirrored(int codepoint) {
        int[] table = UnicodeTables.MIRRORED;
        int low = 0;
        int high = table.length - 1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            int candidate = table[middle] >>> 16;
            if (candidate == codepoint) {
                return table[middle] & 0xFFFF;
            }
            if (candidate < codepoint) {
                low = middle + 1;
            } else {
                high = middle - 1;
            }
        }
        return codepoint;
    }

    /**
     * How a letter connects to its neighbors in Arabic and other scripts that work the same way.
     */
    public static int getJoiningType(int codepoint) {
        int type = UnicodeTables.find(UnicodeTables.JOINING_TYPES, codepoint);
        if (type >= 0) {
            return type;
        }
        int category = Character.getType(codepoint);
        return (category == Character.NON_SPACING_MARK || category == Character.ENCLOSING_MARK || category == Character.FORMAT) ? JOINS_TRANSPARENT : JOINS_NEVER;
    }

    /**
     * If a character is invisible when the font doesn't do anything special with it, like joiners, direction marks and variation selectors. That's the property Default_Ignorable_Code_Point without the
     * Hangul fillers, which have a width.
     */
    public static boolean isDefaultIgnorable(int codepoint) {
        return switch (codepoint >> 8) {
            case 0x00 -> codepoint == 0xAD;
            case 0x03 -> codepoint == 0x34F;
            case 0x06 -> codepoint == 0x61C;
            case 0x17 -> codepoint == 0x17B4 || codepoint == 0x17B5;
            case 0x18 -> codepoint >= 0x180B && codepoint <= 0x180F;
            case 0x20 -> codepoint >= 0x200B && codepoint <= 0x200F || codepoint >= 0x202A && codepoint <= 0x202E || codepoint >= 0x2060 && codepoint <= 0x206F;
            case 0xFE -> codepoint <= 0xFE0F || codepoint == 0xFEFF;
            case 0xFF -> codepoint >= 0xFFF0 && codepoint <= 0xFFF8;
            case 0x1D1 -> codepoint >= 0x1D173 && codepoint <= 0x1D17A;
            default -> codepoint >= 0xE0000 && codepoint <= 0xE0FFF;
        };
    }

    /**
     * @param category The general category with the numbers of {@link Character}.
     */
    public static boolean isMark(int category) {
        return category == Character.NON_SPACING_MARK || category == Character.COMBINING_SPACING_MARK || category == Character.ENCLOSING_MARK;
    }

    /**
     * If a character asks for a variant of the one before it that is listed in the character map of the font. The selectors of Mongolian are different, they work with substitutions.
     */
    public static boolean isVariationSelector(int codepoint) {
        return codepoint >= 0xFE00 && codepoint <= 0xFE0F || codepoint >= 0xE0100 && codepoint <= 0xE01EF;
    }

    /**
     * If a character is an emoji or could become one.
     */
    public static boolean isPictograph(int codepoint) {
        if (codepoint < 0x2000) {
            return codepoint == 0xA9 || codepoint == 0xAE;
        }
        return isInRanges(UnicodeTables.PICTOGRAPHS, codepoint);
    }

    /**
     * If a character stands upright in vertical text, like Chinese ones, and doesn't lie on its side like Latin letters.
     */
    public static boolean isUpright(int codepoint) {
        return isInRanges(UnicodeTables.UPRIGHT, codepoint);
    }

    /**
     * @param table The first and the last character of every range, sorted.
     */
    private static boolean isInRanges(int[] table, int codepoint) {
        // The first character of a range that starts behind the character has an even index
        int low = 0;
        int high = table.length;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (table[middle] + (middle & 1) <= codepoint) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return (low & 1) != 0;
    }

    private CharacterData() {
    }

}
