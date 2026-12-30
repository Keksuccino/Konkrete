package de.keksuccino.persephone.media.subtitle.vtt.css;

import de.keksuccino.persephone.media.subtitle.font.OpenTypeFont;
import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import de.keksuccino.persephone.media.subtitle.srt.SubtitleStyle;
import org.jetbrains.annotations.NotNull;
import java.util.List;

/**
 * How the text of cues looks before anything in the file changes it.
 *
 * @param text The style that all cues inherit from.
 * @param hasBoxes If there are boxes behind the text.
 */
public record NormalStyle(@NotNull CueStyle text, boolean hasBoxes) {

    private static final int BOLD = 700;

    /**
     * The look of web browsers (section 7.4 of the WebVTT specification): white text in dark boxes.
     */
    @NotNull
    public static NormalStyle ofBrowser(@NotNull Viewport viewport) {
        return new NormalStyle(create(PropertyValues.DEFAULT_FAMILY, viewport.getFontSize()), true);
    }

    /**
     * The look that the options of the renderer ask for.
     *
     * @param scale How many pixels of the canvas one pixel of the style has.
     */
    @NotNull
    public static NormalStyle of(@NotNull SubtitleStyle options, double scale, @NotNull SubtitleFonts fonts) {
        int weight = options.bold() ? BOLD : 400;
        // The options have the height of a line, but style sheets work with the size of an em
        String family = SubtitleFonts.ofOptions(options.font());
        OpenTypeFont font = fonts.select(List.of(family), weight, false, fonts.getLanguage()).getMain().font();
        CueStyle style = create(family, (options.size() * scale * font.getUnitsPerEm()) / font.getLineHeight());
        style.color = options.color();
        style.fontWeight = weight;
        style.letterBorder = Math.max(0.0, options.border() * scale);
        style.letterBorderColor = options.borderColor();
        double shadow = options.shadow() * scale;
        if (shadow > 0.0) style.shadows = List.of(new TextShadow(shadow, shadow, 0.0, CssColor.of(options.shadowColor())));
        return new NormalStyle(style, false);
    }

    @NotNull
    private static CueStyle create(@NotNull String font, double fontSize) {
        CueStyle style = new CueStyle();
        style.reset();
        style.color = 0xFFFFFFFF;
        style.visible = true;
        style.fontFamilies = List.of(font);
        style.fontSize = fontSize;
        style.fontWeight = 400;
        style.lineHeight = Double.NaN;
        style.whiteSpace = WhiteSpace.PRE_LINE;
        style.shadows = List.of();
        style.rubyOver = true;
        return style;
    }

}
