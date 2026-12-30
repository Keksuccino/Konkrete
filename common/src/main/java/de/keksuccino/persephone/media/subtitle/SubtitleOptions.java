package de.keksuccino.persephone.media.subtitle;

import de.keksuccino.persephone.media.subtitle.srt.SubtitleStyle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Settings for subtitles, for {@link SubtitleRenderers} and {@link de.keksuccino.persephone.media.video.player.VideoPlayer#setSubtitleOptions(SubtitleOptions)}. Every option only counts for some of
 * the formats.<br><br>
 *
 * <b>Which option decides about the look:</b> {@link #style()} for SRT subtitles and the Timed Text of MP4 files, and {@link #webVttStyle()} for WebVTT subtitles. The two are independent, so
 * {@link #withStyle(SubtitleStyle)} changes nothing about WebVTT subtitles. To give all of them the same look, set both. ASS subtitles bring their own styles and PGS subtitles are images, so they always
 * look like their creator wanted it.
 *
 * @param style How SRT subtitles and Timed Text look. Timed Text can bring its own fonts, colors and places, and they count more. What programs write there without anybody having chosen it doesn't count.
 * @param webVttStyle How WebVTT subtitles look. NULL for the look of web browsers: white text in black boxes that let the video shine through a bit. A style replaces the font with its size and color, removes the
 * boxes, and adds the outline and the shadow. In both cases, WebVTT subtitles can bring a style sheet, and what it says counts more.
 * @param onlyForced Only for PGS and Timed Text: shows nothing but the subtitles that are marked as forced. These are for people who understand the language of the video, for example translations of signs. Many
 * tracks don't have any, and stay empty then.
 * @param systemFonts If subtitles can use the fonts that are installed on the computer. Otherwise, the Noto fonts of Persephone replace all fonts that didn't come with the subtitles. Then they look the same
 * on every computer, but maybe not like they should. Doesn't matter for PGS.
 */
public record SubtitleOptions(@NotNull SubtitleStyle style, @Nullable SubtitleStyle webVttStyle, boolean onlyForced, boolean systemFonts) {

    /** SRT subtitles and Timed Text with {@link SubtitleStyle#DEFAULT}, WebVTT subtitles like in a browser, all images of PGS tracks, and the fonts of the computer. */
    public static final SubtitleOptions DEFAULT = new SubtitleOptions(SubtitleStyle.DEFAULT, null, false, true);

    @NotNull
    public SubtitleOptions withStyle(@NotNull SubtitleStyle style) {
        return new SubtitleOptions(style, this.webVttStyle, this.onlyForced, this.systemFonts);
    }

    /**
     * @param webVttStyle NULL for the look of web browsers.
     */
    @NotNull
    public SubtitleOptions withWebVttStyle(@Nullable SubtitleStyle webVttStyle) {
        return new SubtitleOptions(this.style, webVttStyle, this.onlyForced, this.systemFonts);
    }

    @NotNull
    public SubtitleOptions withOnlyForced(boolean onlyForced) {
        return new SubtitleOptions(this.style, this.webVttStyle, onlyForced, this.systemFonts);
    }

    @NotNull
    public SubtitleOptions withSystemFonts(boolean systemFonts) {
        return new SubtitleOptions(this.style, this.webVttStyle, this.onlyForced, systemFonts);
    }

}
