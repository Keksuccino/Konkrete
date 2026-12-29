package de.keksuccino.persephone.media.subtitle;

import de.keksuccino.persephone.media.subtitle.srt.SubtitleStyle;
import org.jetbrains.annotations.NotNull;

/**
 * Settings for subtitles, for {@link SubtitleRenderers} and {@link de.keksuccino.persephone.media.video.player.VideoPlayer#setSubtitleOptions(SubtitleOptions)}. Every option only counts for some of
 * the formats.
 *
 * @param style How SRT subtitles look. ASS subtitles bring their own styles and PGS subtitles are images, so they always look like their creator wanted it.
 * @param onlyForced Only for PGS: shows nothing but the images that are marked as forced. These are for people who understand the language of the video, for example translations of signs. Many tracks
 * don't have any, and stay empty then.
 * @param systemFonts Only for ASS and SRT: if they can use the fonts that are installed on the computer. Otherwise, the Noto fonts of Persephone replace all fonts that didn't come with the subtitles.
 * Then they look the same on every computer, but maybe not like they should.
 */
public record SubtitleOptions(@NotNull SubtitleStyle style, boolean onlyForced, boolean systemFonts) {

    /** SRT subtitles with {@link SubtitleStyle#DEFAULT}, all images of PGS tracks, and the fonts of the computer. */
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
