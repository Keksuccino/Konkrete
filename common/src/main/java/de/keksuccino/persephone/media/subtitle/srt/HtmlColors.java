package de.keksuccino.persephone.media.subtitle.srt;

import de.keksuccino.persephone.media.subtitle.vtt.css.ColorNames;
import org.jetbrains.annotations.NotNull;
import java.util.Locale;

/**
 * Reads the colors of HTML.
 */
final class HtmlColors {

    /** What isn't a color. */
    static final int NONE = -1;

    private HtmlColors() {
    }

    /**
     * Reads a name or a hexadecimal number with 3, 6 or 8 digits. The number sign in front of it is often missing. If there are 8 digits, the last two are the alpha, which doesn't count.
     *
     * @return 0xRRGGBB, or {@link #NONE}.
     */
    static int parse(@NotNull String text) {
        String color = text.trim().toLowerCase(Locale.ROOT);
        int named = ColorNames.find(color);
        if (named != ColorNames.NONE) return named;
        if (color.startsWith("#")) {
            color = color.substring(1);
        } else if (color.startsWith("0x")) {
            color = color.substring(2);
        }
        int length = color.length();
        if ((length != 3) && (length != 6) && (length != 8)) return NONE;
        int value = 0;
        for (int i = 0; i < Math.min(6, length); i++) {
            int digit = Character.digit(color.charAt(i), 16);
            if (digit < 0) return NONE;
            // Every digit counts twice if there are only 3
            value = (length == 3) ? ((value << 8) | (digit * 17)) : ((value << 4) | digit);
        }
        return value;
    }

}
