package de.keksuccino.persephone.media.subtitle.srt;

import org.jetbrains.annotations.NotNull;

/**
 * How subtitles look that don't bring their own style. All sizes are for a video with a height of {@value #HEIGHT}, and grow and shrink with the video.<br><br>
 *
 * Colors are 0xAARRGGBB.
 *
 * @param font Name of the font family.
 * @param size Size of the font, which is about the height of a line.
 * @param borderColor Color of the outline around the letters.
 * @param border Width of the outline. 0 for none.
 * @param shadowColor Color of the shadow.
 * @param shadow Distance of the shadow to the right and to the bottom. 0 for none.
 * @param margin Distance to the edges of the video.
 */
public record SubtitleStyle(@NotNull String font, float size, int color, int borderColor, float border, int shadowColor, float shadow, int margin, boolean bold) {

    /** The height of a video that all sizes are made for. */
    public static final int HEIGHT = 720;

    /** White text with a dark outline, readable on every video. */
    public static final SubtitleStyle DEFAULT = new SubtitleStyle("Noto Sans", 52.0F, 0xFFFFFFFF, 0xFF101010, 2.75F, 0x80000000, 0.0F, 34, false);

}
