package de.keksuccino.persephone.media.subtitle.srt;

import org.jetbrains.annotations.NotNull;

/**
 * How subtitles look that don't bring their own style. {@link de.keksuccino.persephone.media.subtitle.SubtitleOptions#withStyle(SubtitleStyle)} sets it for SRT subtitles and the Timed Text of MP4 files, and
 * {@link de.keksuccino.persephone.media.subtitle.SubtitleOptions#withWebVttStyle(SubtitleStyle)} for WebVTT subtitles. Single subtitles can still change parts of it, for example with tags in their text like
 * {@code <b>} or {@code <font color="red">}.<br><br>
 *
 * All sizes are for a video with a height of {@value #HEIGHT}, and grow and shrink with the video. Colors are 0xAARRGGBB.
 *
 * @param font Name of a font family: "Noto Sans", one that the renderer got as a {@link de.keksuccino.persephone.media.subtitle.font.FontSource}, or one that is installed on the computer, but only if
 * {@link de.keksuccino.persephone.media.subtitle.SubtitleOptions#systemFonts()} is true. The fonts of Minecraft and of resource packs don't work. If there is no font with this name, for example because
 * it's another computer, a font with the same sizes or "Noto Sans" replaces it. Characters that the font doesn't have come from other fonts. Videos can bring fonts with any name, so if there are several fonts
 * with this one, "Noto Sans" of Persephone and the installed ones come first.
 * @param size Size of the font, which is about the height of a line.
 * @param borderColor Color of the outline around the letters.
 * @param border Width of the outline. 0 for none.
 * @param shadowColor Color of the shadow.
 * @param shadow Distance of the shadow to the right and to the bottom. 0 for none.
 * @param margin Distance to the bottom edge of the visible area, which can be the edge of a black bar below the video. Long lines also get wrapped before they reach the left and right edge.
 */
public record SubtitleStyle(@NotNull String font, float size, int color, int borderColor, float border, int shadowColor, float shadow, int margin, boolean bold) {

    /** The height of a video that all sizes are made for. */
    public static final int HEIGHT = 720;

    /** White text with a dark outline, readable on every video. */
    public static final SubtitleStyle DEFAULT = new SubtitleStyle("Noto Sans", 52.0F, 0xFFFFFFFF, 0xFF101010, 2.75F, 0x80000000, 0.0F, 34, false);

}
