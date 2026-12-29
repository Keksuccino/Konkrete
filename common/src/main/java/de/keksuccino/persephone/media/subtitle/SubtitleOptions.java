package de.keksuccino.persephone.media.subtitle;

import de.keksuccino.persephone.media.subtitle.srt.SubtitleStyle;
import org.jetbrains.annotations.NotNull;

/**
 * What can get changed about subtitles.
 *
 * @param style How SRT subtitles look. ASS subtitles bring their own styles and PGS subtitles are images, so they always look like their creator wanted it.
 * @param onlyForced If only the images of PGS tracks get shown that are needed even if somebody understands the language of the video, for example for signs. Many tracks don't have any.
 * @param systemFonts If ASS subtitles can use the fonts of the computer when they want a font that didn't come with them. Without it, they look the same on every computer, but maybe not like they should.
 */
public record SubtitleOptions(@NotNull SubtitleStyle style, boolean onlyForced, boolean systemFonts) {

    public static final SubtitleOptions DEFAULT = new SubtitleOptions(SubtitleStyle.DEFAULT, false, true);

    @NotNull
    public SubtitleOptions withStyle(@NotNull SubtitleStyle style) {
        return new SubtitleOptions(style, this.onlyForced, this.systemFonts);
    }

    @NotNull
    public SubtitleOptions withOnlyForced(boolean onlyForced) {
        return new SubtitleOptions(this.style, onlyForced, this.systemFonts);
    }

    @NotNull
    public SubtitleOptions withSystemFonts(boolean systemFonts) {
        return new SubtitleOptions(this.style, this.onlyForced, systemFonts);
    }

}
