package de.keksuccino.persephone.media.subtitle.shape;

import de.keksuccino.persephone.media.subtitle.shape.opentype.OpenTypeTags;

/**
 * What the shaper has to know about scripts.
 */
final class ScriptProperties {

    /** ISO 15924 codes of the scripts that get written from right to left, in lower case. */
    private static final String RIGHT_TO_LEFT = "adlm arab armi avst chrs cprt elym gara hatr hebr khar lydi mand mani mend merc mero narb nbat nkoo orkh ougr palm phli phlp phnx prti rohg samr sarb sidt sogd sogo syrc thaa yezi";
    /** The ones that existed in both directions. */
    private static final String BOTH_DIRECTIONS = "hung ital runr tfng";

    /** The language of texts that don't have one, for every script that has a typical one. */
    private static final String LANGUAGES = "arab ar;armn hy;beng bn;cans iu;cher chr;copt cop;cyrl ru;deva hi;geor ka;grek el;gujr gu;guru pa;hang ko;hebr he;hira ja;kana ja;knda kn;laoo lo;latn en;mlym ml;mong mn;orya or;syrc syr;taml ta;telu te;thai th;tibt bo;ethi am;khmr km;mymr my;sinh si;thaa dv;buhd bku;hano hnn;tglg tl;tagb tbw;ugar uga;bugi bug;xpeo peo;sylo syl;nkoo nko;";

    /**
     * If fonts expect that the script goes from right to left.
     */
    static boolean isRightToLeft(Character.UnicodeScript script) {
        return RIGHT_TO_LEFT.contains(OpenTypeTags.getCode(script));
    }

    /**
     * If fonts don't expect any direction.
     */
    static boolean hasBothDirections(Character.UnicodeScript script) {
        return BOTH_DIRECTIONS.contains(OpenTypeTags.getCode(script));
    }

    /**
     * @return A language code, or null if the script has no typical language.
     */
    static String getLanguage(Character.UnicodeScript script) {
        String code = OpenTypeTags.getCode(script);
        int start = LANGUAGES.indexOf(code);
        return (start < 0) ? null : LANGUAGES.substring(start + 5, LANGUAGES.indexOf(';', start));
    }

    private ScriptProperties() {
    }

}
