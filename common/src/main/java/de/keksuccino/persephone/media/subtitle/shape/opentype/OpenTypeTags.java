package de.keksuccino.persephone.media.subtitle.shape.opentype;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/**
 * The tags of 4 characters with which OpenType fonts name scripts and languages.
 */
public final class OpenTypeTags {

    /** All scripts with their ISO 15924 codes. The tag of a script normally is this code in lower case. */
    private static final String SCRIPT_CODES = "Adlm Aghb Ahom Arab Armi Armn Avst Bali Bamu Bass Batk Beng Berf Bhks Bopo Brah Brai Bugi Buhd Cakm Cans Cari Cham Cher Chrs Copt Cpmn Cprt Cyrl Deva Diak Dogr Dsrt Dupl Egyp Elba " +
            "Elym Ethi Gara Geor Glag Gong Gonm Goth Gran Grek Gujr Gukh Guru Hang Hani Hano Hatr Hebr Hira Hluw Hmng Hmnp Hung Ital Java Jurc Kali Kana Kawi Khar Khmr Khoj Kits Knda Krai Kthi " +
            "Lana Laoo Latn Lepc Limb Lina Linb Lisu Lyci Lydi Mahj Maka Mand Mani Marc Medf Mend Merc Mero Mlym Modi Mong Mroo Mtei Mult Mymr Nagm Nand Narb Nbat Newa Nkoo Nshu Ogam Olck Onao " +
            "Orkh Orya Osge Osma Ougr Palm Pauc Pcun Perm Phag Phli Phlp Phnx Plrd Prti Rjng Rohg Runr Samr Sarb Saur Seal Sgnw Shaw Shrd Sidd Sidt Sind Sinh Sogd Sogo Sora Soyo Sund Sunu Sylo " +
            "Syrc Tagb Takr Tale Talu Taml Tang Tavt Tayo Telu Tfng Tglg Thaa Thai Tibt Tirh Tnsa Todr Tols Toto Tutg Ugar Vaii Vith Wara Wcho Xpeo Xsux Yezi Yiii Zanb ";

    /** The languages with their ISO 639 code, followed by their tags from the registry of OpenType, the best one first. */
    private static final String LANGUAGES = ";" + "aa AFR;ab ABK;ae;af AFK;ak AKA;am AMH;an ARG;ar ARA;as ASM;av AVR;ay AYM;az AZE;ba BSH;be BEL;bg BGR;bh;bi BIS CPP;bm BMB;bn BEN;bo TIB;br BRE;bs BOS;ca CAT;ce CHE;ch CHA;co COS;" +
            "cr CRE;cs CSY;cu CSL;cv CHU;cy WEL;da DAN;de DEU;dv DIV DHV;dz DZN;ee EWE;el ELL;en ENG;eo NTO;es ESP;et ETI;eu EUQ;fa FAR;ff FUL;fi FIN;fil PIL;fj FJI;fo FOS;fr FRA;fy FRI;" +
            "ga IRI IRT;gd GAE;gl GAL;gn GUA;gu GUJ;gv MNX;ha HAU;he IWR;hi HIN;ho HMO CPP;hr HRV;ht HAI CPP;hu HUN;hy HYE0 HYE;hz HER;ia INA;id IND MLY;ie ILE;ig IBO;ii YIM;ik IPK;io IDO;" +
            "is ISL;it ITA;iu INU INUK;iw IWR;ja JAN;ji JII;jv JAV;ka KAT;kg KON0;ki KIK;kj KUA;kk KAZ;kl GRN;km KHM;kn KAN;ko KOR KOH;kr KNR;ks KSH;ku KUR;kv KOM;kw COR;ky KIR;la LAT;lb LTZ;" +
            "lg LUG;li LIM;ln LIN;lo LAO;lt LTH;lu LUB;lv LVI;mg MLG;mh MAH;mi MRI;mk MKD;ml MAL MLR;mn MNG;mo MOL ROM;mr MAR;ms MLY;mt MTS;my BRM;na NAU;nb NOR;nd NDB;ne NEP;ng NDG;nko;nl NLD;" +
            "nn NYN;no NOR;nr NDB;nv NAV ATH;ny CHI;oc OCI;oj OJB;om ORO;or ORI;os OSS;pa PAN;pi PAL;pl PLK;ps PAS;pt PTG;qu QUZ;rm RMS;rn RUN;ro ROM;ru RUS;rw RUA;sa SAN;sc SRD;sd SND;se NSM;" +
            "sg SGO;sh BOS HRV SRB;si SNH;sk SKY;sl SLV;sm SMO;sn SNA0;so SML;sq SQI;sr SRB;ss SWZ;st SOT;su SUN;sv SVE;sw SWK;ta TAM;te TEL;tg TAJ;th THA;ti TGY;tk TKM;tl TGL;tn TNA;to TGN;" +
            "tr TRK;ts TSG;tt TAT;tw TWI AKA;ty THT;ug UYG;uk UKR;ur URD;uz UZB;ve VEN;vi VIT;vo VOL;wa WLN;wo WLF;xh XHS;yi JII;yo YBA;za ZHA;zh ZHS;zu ZUL;";

    private static final Map<Character.UnicodeScript, String> SCRIPTS = readScripts();

    private static final int[] NO_TAGS = new int[0];

    private static Map<Character.UnicodeScript, String> readScripts() {
        Map<Character.UnicodeScript, String> result = new EnumMap<>(Character.UnicodeScript.class);
        for (String code : SCRIPT_CODES.split(" ")) {
            try {
                result.put(Character.UnicodeScript.forName(code), code.toLowerCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                // This version of Java doesn't know the script yet, so no character has it
            }
        }
        return result;
    }

    /**
     * @param tag Up to 4 characters. Missing ones are spaces.
     */
    public static int of(@NotNull String tag) {
        int result = 0;
        for (int i = 0; i < 4; i++) {
            result = result << 8 | ((i < tag.length()) ? tag.charAt(i) & 0xFF : ' ');
        }
        return result;
    }

    /**
     * The ISO 15924 code of a script in lower case, or <code>zyyy</code> for everything that isn't a real script.
     */
    @NotNull
    public static String getCode(@NotNull Character.UnicodeScript script) {
        return SCRIPTS.getOrDefault(script, "zyyy");
    }

    /**
     * The tags that fonts can use for a script, the best one first. The scripts of India got new tags when their rules changed, and the number at the end is the version of these rules.
     */
    public static int @NotNull [] getScripts(@NotNull Character.UnicodeScript script) {
        String code = SCRIPTS.get(script);
        if (code == null) {
            return NO_TAGS;
        }
        String versioned = switch (code) {
            case "beng" -> "bng";
            case "deva" -> "dev";
            case "gujr" -> "gjr";
            case "guru" -> "gur";
            case "knda" -> "knd";
            case "mlym" -> "mlm";
            case "orya" -> "ory";
            case "taml" -> "tml";
            case "telu" -> "tel";
            default -> null;
        };
        if (versioned != null) {
            return new int[] {of(versioned + "3"), of(versioned + "2"), of(code)};
        }
        return switch (code) {
            case "mymr" -> new int[] {of("mym2"), of(code)};
            // Both scripts of Japan share one
            case "hira" -> new int[] {of("kana")};
            // These only have 3 or 2 letters
            case "laoo" -> new int[] {of("lao")};
            case "nkoo" -> new int[] {of("nko")};
            case "vaii" -> new int[] {of("vai")};
            case "yiii" -> new int[] {of("yi")};
            default -> new int[] {of(code)};
        };
    }

    /**
     * The tags for a language code like <code>en</code> or <code>zh-Hant</code>, the best one first.
     */
    public static int @NotNull [] getLanguages(@Nullable String language) {
        if (language == null) {
            return NO_TAGS;
        }
        String[] parts = language.toLowerCase(Locale.ROOT).replace('_', '-').split("-");
        String code = (parts.length == 0) ? "" : parts[0];
        if (code.equals("zh")) {
            // Traditional Chinese has different letters in Taiwan, Hong Kong and Macau
            for (int i = parts.length - 1; i > 0; i--) {
                switch (parts[i]) {
                    case "hk" -> {
                        return new int[] {of("ZHH")};
                    }
                    case "mo" -> {
                        return new int[] {of("ZHTM"), of("ZHH")};
                    }
                    case "hant", "tw" -> {
                        return new int[] {of("ZHT")};
                    }
                    default -> {
                    }
                }
            }
        }
        int start = LANGUAGES.indexOf(";" + code);
        int codeEnd = start + 1 + code.length();
        if (code.length() < 2 || start < 0 || LANGUAGES.charAt(codeEnd) != ' ' && LANGUAGES.charAt(codeEnd) != ';') {
            // Codes with 3 letters normally are the tag themselves
            return (code.length() == 3) ? new int[] {of(code.toUpperCase(Locale.ROOT))} : NO_TAGS;
        }
        String tags = LANGUAGES.substring(codeEnd, LANGUAGES.indexOf(';', codeEnd)).trim();
        return tags.isEmpty() ? NO_TAGS : Arrays.stream(tags.split(" ")).mapToInt(OpenTypeTags::of).toArray();
    }

    private OpenTypeTags() {
    }

}
