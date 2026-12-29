package de.keksuccino.persephone.media.subtitle.shape.script;

import de.keksuccino.persephone.media.subtitle.shape.opentype.FeatureMap;
import de.keksuccino.persephone.media.subtitle.shape.opentype.GlyphBuffer;
import de.keksuccino.persephone.media.subtitle.shape.unicode.CharacterData;

/**
 * Finds out which form a letter has in Arabic and all other scripts with joined letters.
 */
final class ArabicJoining {

    /** The features of the forms, in the order in which they get applied. The index of a feature is the number of its form. */
    static final String[] FEATURES = {"isol", "fina", "fin2", "fin3", "medi", "med2", "init"};

    static final int ISOLATED = 0;
    static final int FINAL = 1;
    /** Forms of the Syriac letter alaph: behind a letter that doesn't join, and behind dalath and rish. */
    static final int FINAL_2 = 2;
    static final int FINAL_3 = 3;
    static final int MEDIAL = 4;
    static final int MEDIAL_2 = 5;
    static final int INITIAL = 6;
    /** Not a letter. Everything above is free for other uses. */
    static final int NONE = 7;

    /** What the previous letter allows. */
    private static final int STATE_NOTHING = 0;
    private static final int STATE_SEPARATE = 1;
    private static final int STATE_ISOLATED = 2;
    private static final int STATE_FINAL = 3;
    private static final int STATE_ALAPH = 4;
    private static final int STATE_ALAPH_2 = 5;
    private static final int STATE_DALATH_RISH = 6;

    private final int[] masks = new int[NONE + 1];

    void initialize(FeatureMap features) {
        for (int i = 0; i < FEATURES.length; i++) {
            this.masks[i] = features.getMask(FEATURES[i]);
        }
    }

    int getMask(int form) {
        return this.masks[form];
    }

    /**
     * Stores the form of every glyph with {@link GlyphBuffer#setScriptData(int, int)}.
     */
    void join(GlyphBuffer buffer) {
        int state = STATE_NOTHING;
        for (int i = 0; i < buffer.textBeforeLength; i++) {
            int type = CharacterData.getJoiningType(buffer.textBefore[i]);
            if (type != CharacterData.JOINS_TRANSPARENT) {
                state = getNextState(state, type);
                break;
            }
        }
        int previous = -1;
        for (int i = 0; i < buffer.length; i++) {
            int type = CharacterData.getJoiningType(buffer.codepoints[i]);
            if (type == CharacterData.JOINS_TRANSPARENT) {
                buffer.setScriptData(i, NONE);
                continue;
            }
            if (previous >= 0) {
                buffer.setScriptData(previous, getChangedForm(state, type, buffer.getScriptData(previous)));
            }
            buffer.setScriptData(i, getForm(state, type));
            state = getNextState(state, type);
            previous = i;
        }
        for (int i = 0; i < buffer.textBehindLength; i++) {
            int type = CharacterData.getJoiningType(buffer.textBehind[i]);
            if (type != CharacterData.JOINS_TRANSPARENT) {
                if (previous >= 0) {
                    buffer.setScriptData(previous, getChangedForm(state, type, buffer.getScriptData(previous)));
                }
                break;
            }
        }
        // The selectors of Mongolian choose a variant of the form that the letter before them has
        for (int i = 1; i < buffer.length; i++) {
            int codepoint = buffer.codepoints[i];
            if (codepoint >= 0x180B && codepoint <= 0x180D || codepoint == 0x180F) {
                buffer.setScriptData(i, buffer.getScriptData(i - 1));
            }
        }
    }

    /**
     * The form of a letter as long as nothing is known about the next one.
     */
    private static int getForm(int state, int type) {
        if (type == CharacterData.JOINS_NEVER) {
            return NONE;
        }
        if (type == CharacterData.JOINS_LEFT) {
            return ISOLATED;
        }
        if (type == CharacterData.JOINS_ALAPH) {
            if (state == STATE_SEPARATE || state == STATE_ALAPH || state == STATE_ALAPH_2) {
                return FINAL_2;
            }
            if (state == STATE_DALATH_RISH) {
                return FINAL_3;
            }
        }
        return (state == STATE_ISOLATED || state == STATE_FINAL) ? FINAL : ISOLATED;
    }

    /**
     * The form of the previous letter after its next one is known.
     *
     * @param form The one that it had until now.
     */
    private static int getChangedForm(int state, int type, int form) {
        if (type == CharacterData.JOINS_NEVER || type == CharacterData.JOINS_LEFT) {
            return form;
        }
        return switch (state) {
            case STATE_ISOLATED -> INITIAL;
            case STATE_FINAL -> MEDIAL;
            case STATE_ALAPH -> MEDIAL_2;
            case STATE_ALAPH_2 -> ISOLATED;
            default -> form;
        };
    }

    private static int getNextState(int state, int type) {
        return switch (type) {
            case CharacterData.JOINS_NEVER -> STATE_NOTHING;
            case CharacterData.JOINS_LEFT -> STATE_ISOLATED;
            case CharacterData.JOINS_RIGHT -> STATE_SEPARATE;
            case CharacterData.JOINS_BOTH -> (state == STATE_ISOLATED || state == STATE_FINAL) ? STATE_FINAL : STATE_ISOLATED;
            case CharacterData.JOINS_ALAPH -> switch (state) {
                case STATE_NOTHING -> STATE_SEPARATE;
                case STATE_ISOLATED, STATE_FINAL -> STATE_ALAPH;
                default -> STATE_ALAPH_2;
            };
            default -> STATE_DALATH_RISH;
        };
    }

}
