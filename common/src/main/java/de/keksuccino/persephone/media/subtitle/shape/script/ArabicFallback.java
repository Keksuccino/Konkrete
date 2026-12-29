package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.shape.opentype.FeatureMap;
import de.keksuccino.persephone.media.subtitle.shape.opentype.LayoutTable;
import de.keksuccino.persephone.media.subtitle.shape.opentype.LookupEngine;
import de.keksuccino.persephone.media.subtitle.shape.opentype.SubstitutionBuilder;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Joins Arabic letters for fonts that have no features for it. Unicode has characters for all forms of the letters and for many ligatures (Arabic Presentation Forms), and older fonts have glyphs for them.
 * This class makes the lookups out of them that the font should have had.
 */
final class ArabicFallback {

    /** The blocks with the forms of single letters. Forms of the same letter follow each other in the order isolated, final, initial, medial. */
    private static final int[] LETTER_RANGES = {0xFB50, 0xFBB1, 0xFBD3, 0xFBE9, 0xFBFC, 0xFBFF, 0xFE80, 0xFEF4};
    /** Alef maksura is the only letter that has its initial and medial form at another place, starting here. */
    private static final int ALEF_MAKSURA_INITIAL = 0xFBE8;
    /** The letter u with hamza only has an isolated form. Java takes it apart, because it also stands for two letters. */
    private static final int U_HAMZA = 0x0677;
    private static final int U_HAMZA_ISOLATED = 0xFBDD;

    private static final int ISOLATED = 0;
    private static final int FINAL = 1;
    private static final int INITIAL = 2;
    private static final int MEDIAL = 3;
    private static final int FORM_COUNT = 4;

    /** The common ligatures, sorted by the form of the whole. The font doesn't need to have all of them. */
    private static final String ISOLATED_LIGATURES = "\uFC08\uFC0E\uFC12\uFC32\uFC3F\uFC40\uFC41\uFC42\uFC43\uFC44\uFC4E\uFEF5\uFEF7\uFEF9\uFEFB";
    private static final String FINAL_LIGATURES = "\uFC6A\uFC6D\uFC6F\uFC70\uFC73\uFC75\uFC86\uFC8F\uFC91\uFC94\uFEF6\uFEF8\uFEFA\uFEFC";
    private static final String INITIAL_LIGATURES = "\uFC9C\uFC9D\uFC9E\uFC9F\uFCA1\uFCA2\uFCA3\uFCA4\uFCA8\uFCAA\uFCAC\uFCB0\uFCC9\uFCCA\uFCCB\uFCCC\uFCCD\uFCCE\uFCCF\uFCD0\uFCD1\uFCD2\uFCD3\uFCD5\uFCDA\uFCDB\uFCDC\uFCDD\uFD30";
    /** Lam, meem and hah at the start of a word. */
    private static final int LAM_MEEM_HAH = 0xFD88;
    /** Shadda together with a vowel. */
    private static final String MARK_LIGATURES = "\uFC5E\uFC60\uFC61\uFC62";
    private static final int SHADDA = 0x0651;

    private final OpenTypeFont font;
    /** For every letter its forms, 0 if there is none. */
    private final Map<Integer, int[]> forms = new HashMap<>();
    private final LayoutTable table;
    private final List<FeatureMap.Use> uses = new ArrayList<>();

    /**
     * If this class can replace a feature.
     */
    static boolean supports(String feature) {
        return feature.equals("isol") || feature.equals("fina") || feature.equals("medi") || feature.equals("init");
    }

    static boolean isNeeded(FeatureMap features) {
        return features.needsFallback("isol") && features.needsFallback("fina") && features.needsFallback("medi") && features.needsFallback("init");
    }

    ArabicFallback(FeatureMap features, OpenTypeFont font) {
        this.font = font;
        this.collectForms();
        SubstitutionBuilder builder = new SubstitutionBuilder();
        this.addForms(builder, INITIAL, features.getMask("init"));
        this.addForms(builder, MEDIAL, features.getMask("medi"));
        this.addForms(builder, FINAL, features.getMask("fina"));
        this.addForms(builder, ISOLATED, features.getMask("isol"));
        int ligatureMask = features.getMask("rlig");
        // Longer ligatures come first, because the shorter ones would take their letters away
        this.addLigature(builder, LAM_MEEM_HAH, INITIAL, MEDIAL, MEDIAL);
        this.addUse(builder.finishLigatures(true), ligatureMask);
        this.addLigatures(builder, ISOLATED_LIGATURES, INITIAL, FINAL);
        this.addLigatures(builder, FINAL_LIGATURES, MEDIAL, FINAL);
        this.addLigatures(builder, INITIAL_LIGATURES, INITIAL, MEDIAL);
        this.addUse(builder.finishLigatures(true), ligatureMask);
        for (int i = 0; i < MARK_LIGATURES.length(); i++) {
            // Their decomposition is a space, the vowel and shadda. In the text, shadda comes first
            int ligature = MARK_LIGATURES.charAt(i);
            builder.addLigature(this.getGlyph(ligature), this.getGlyph(SHADDA), this.getGlyph(getLetters(ligature).charAt(1)));
        }
        this.addUse(builder.finishLigatures(false), ligatureMask);
        this.table = new LayoutTable(new FontTable(builder.build()), false);
    }

    /**
     * The letters that a presentation form consists of. Letters with hamza stay single characters.
     */
    private static String getLetters(int form) {
        return Normalizer.normalize(Character.toString(form), Normalizer.Form.NFKC);
    }

    private int getGlyph(int codepoint) {
        return this.font.getGlyph(codepoint);
    }

    private void collectForms() {
        this.forms.put(U_HAMZA, new int[] {U_HAMZA_ISOLATED, 0, 0, 0});
        for (int range = 0; range < LETTER_RANGES.length; range += 2) {
            int previous = -1;
            int form = ISOLATED;
            for (int codepoint = LETTER_RANGES[range]; codepoint <= LETTER_RANGES[range + 1]; codepoint++) {
                String letters = getLetters(codepoint);
                int letter = letters.charAt(0);
                if (codepoint == ALEF_MAKSURA_INITIAL) {
                    form = INITIAL;
                } else {
                    form = (letter == previous) ? form + 1 : ISOLATED;
                }
                previous = letter;
                if (letters.length() == 1 && form < FORM_COUNT) {
                    this.forms.computeIfAbsent(letter, key -> new int[FORM_COUNT])[form] = codepoint;
                }
            }
        }
    }

    private void addForms(SubstitutionBuilder builder, int form, int mask) {
        for (Map.Entry<Integer, int[]> entry : this.forms.entrySet()) {
            int codepoint = entry.getValue()[form];
            if (codepoint != 0) {
                builder.addSingle(this.getGlyph(entry.getKey()), this.getGlyph(codepoint));
            }
        }
        this.addUse(builder.finishSingles(true), mask);
    }

    private void addLigatures(SubstitutionBuilder builder, String ligatures, int... letterForms) {
        for (int i = 0; i < ligatures.length(); i++) {
            this.addLigature(builder, ligatures.charAt(i), letterForms);
        }
    }

    private void addLigature(SubstitutionBuilder builder, int ligature, int... letterForms) {
        String letters = getLetters(ligature);
        int[] components = new int[letterForms.length];
        for (int i = 0; i < components.length; i++) {
            int[] available = this.forms.get((int) letters.charAt(i));
            components[i] = (available == null) ? 0 : this.getGlyph(available[letterForms[i]]);
        }
        builder.addLigature(this.getGlyph(ligature), components);
    }

    private void addUse(int lookup, int mask) {
        this.uses.add(new FeatureMap.Use(lookup, mask, FeatureMap.MANUAL_JOINERS));
    }

    void apply(LookupEngine engine) {
        for (FeatureMap.Use use : this.uses) {
            engine.apply(this.table, use);
        }
    }

}
