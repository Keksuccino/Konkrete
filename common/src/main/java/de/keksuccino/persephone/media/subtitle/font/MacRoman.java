package de.keksuccino.persephone.media.subtitle.font;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * The encoding of old Macintosh fonts and QuickTime files. Java has it too, but not in every installation.
 */
@ApiStatus.Internal
public final class MacRoman {

    /** The characters from 128 to 255. The ones below are ASCII. */
    private static final String UPPER_HALF = "ÄÅÇÉÑÖÜáàâäãåçéèêëíìîïñóòôöõúùûü†°¢£§•¶ß®©™\u00B4\u00A8≠ÆØ∞±≤≥¥µ∂∑∏π∫ªºΩæø¿¡¬√ƒ≈∆«»…\u00A0ÀÃÕŒœ–—“”‘’÷◊ÿŸ⁄€‹›ﬁﬂ‡·‚„‰ÂÊÁËÈÍÎÏÌÓÔ\uF8FFÒÚÛÙıˆ\u02DC\u00AF\u02D8\u02D9\u02DA\u00B8\u02DD\u02DBˇ";

    private MacRoman() {
    }

    @NotNull
    public static String decode(byte @NotNull [] data, int start, int length) {
        StringBuilder text = new StringBuilder(length);
        for (int i = start; i < start + length; i++) text.append((data[i] >= 0) ? (char) data[i] : UPPER_HALF.charAt(data[i] & 0x7F));
        return text.toString();
    }

    /**
     * @return -1 if the encoding doesn't have the character.
     */
    static int encode(int codepoint) {
        if (codepoint < 128) return codepoint;
        int index = UPPER_HALF.indexOf(codepoint);
        return (index < 0) ? -1 : 128 + index;
    }

}
