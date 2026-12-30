package de.keksuccino.persephone.debug.video;

import de.keksuccino.persephone.media.subtitle.SubtitleOptions;
import de.keksuccino.persephone.media.subtitle.srt.SubtitleStyle;
import org.jetbrains.annotations.NotNull;

/**
 * {@link SubtitleOptions} whose parts can change one by one. Starts with the defaults.
 */
final class SubtitleSettings {

    String font = SubtitleStyle.DEFAULT.font();
    float size = SubtitleStyle.DEFAULT.size();
    int color = SubtitleStyle.DEFAULT.color();
    int borderColor = SubtitleStyle.DEFAULT.borderColor();
    float border = SubtitleStyle.DEFAULT.border();
    int shadowColor = SubtitleStyle.DEFAULT.shadowColor();
    float shadow = SubtitleStyle.DEFAULT.shadow();
    int margin = SubtitleStyle.DEFAULT.margin();
    boolean bold = SubtitleStyle.DEFAULT.bold();
    /** If WebVTT subtitles also get this style, instead of the look of web browsers. */
    boolean styleForWebVtt = SubtitleOptions.DEFAULT.webVttStyle() != null;
    boolean onlyForced = SubtitleOptions.DEFAULT.onlyForced();
    boolean systemFonts = SubtitleOptions.DEFAULT.systemFonts();

    @NotNull
    SubtitleOptions toOptions() {
        SubtitleStyle style = new SubtitleStyle(this.font, this.size, this.color, this.borderColor, this.border, this.shadowColor, this.shadow, this.margin, this.bold);
        return new SubtitleOptions(style, this.styleForWebVtt ? style : null, this.onlyForced, this.systemFonts);
    }

}
