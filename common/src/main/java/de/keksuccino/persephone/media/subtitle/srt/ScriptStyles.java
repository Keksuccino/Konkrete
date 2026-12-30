package de.keksuccino.persephone.media.subtitle.srt;

import de.keksuccino.persephone.media.subtitle.ass.script.AssStyle;
import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * Turns the look that the user wants into the style of a script. All text formats that get turned into scripts start with it, so they look the same.
 */
@ApiStatus.Internal
public final class ScriptStyles {

    private static final int BOTTOM_CENTER = 2;
    /** The direction of every line depends on its first letter. */
    private static final int AUTOMATIC_DIRECTION = -1;
    /**
     * The width that belongs to {@link SubtitleStyle#HEIGHT} for the margins at the sides, which are a bit larger in wide videos. It's a video with 4:3, because that's what scripts of SubRip files
     * always got made for.
     */
    private static final int WIDTH = 960;

    private ScriptStyles() {
    }

    /**
     * Makes the default style of a script. Everything in it is in units of the script.
     *
     * @param width Width of the resolution of the script.
     */
    @NotNull
    public static AssStyle create(@NotNull SubtitleStyle style, int width, int height) {
        double scale = (double) height / SubtitleStyle.HEIGHT;
        int color = toScriptColor(style.color());
        int marginSide = (int) Math.round(style.margin() * ((double) width / WIDTH));
        int marginBottom = (int) Math.round(style.margin() * scale);
        return new AssStyle("Default", SubtitleFonts.ofOptions(style.font()), style.size() * scale, color, color, toScriptColor(style.borderColor()), toScriptColor(style.shadowColor()), style.bold() ? 700 : 400, false, false, false, 1.0, 1.0, 0.0, 0.0, 1, style.border() * scale, style.shadow() * scale, BOTTOM_CENTER, marginSide, marginSide, marginBottom, AUTOMATIC_DIRECTION);
    }

    /**
     * Scripts have red in the lowest byte, and the alpha is the other way around.
     */
    private static int toScriptColor(int color) {
        return (Integer.reverseBytes(color) >>> 8) | ((255 - (color >>> 24)) << 24);
    }

}
