package de.keksuccino.persephone.media.subtitle;

import org.jetbrains.annotations.NotNull;

/**
 * A rectangle with visible subtitles. The pixels never change, so the same object always looks the same, and nobody has to upload it again.
 *
 * @param x Position on the {@link SubtitleCanvas}. The image never goes over its edges.
 * @param pixels Row by row without gaps, with 8 bits per channel and premultiplied alpha. The lowest byte is red, then green, blue and alpha, which is the order that GPUs expect in the memory of all common
 * computers. Can have more elements than needed.
 */
public record SubtitleImage(int x, int y, int width, int height, int @NotNull [] pixels) {
}
