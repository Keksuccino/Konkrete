package de.keksuccino.persephone.media.subtitle;

import org.jetbrains.annotations.NotNull;

/**
 * A rectangle with visible subtitles, made by {@link SubtitleRenderer#render(long, SubtitleCanvas)}. As long as {@code render} returns the same object, it looks the same and doesn't have to get
 * uploaded again.<br><br>
 *
 * <b>The pixels belong to the renderer.</b> Never write into them, and copy or upload them before the second call of {@code render} after the last one that returned this image. After that, the array
 * can contain the pixels of other subtitles.
 *
 * @param x Position on the {@link SubtitleCanvas}. The image never goes over its edges.
 * @param pixels Row by row without gaps: the pixel in a column and row is at {@code (row * width) + column}. Can have more elements than needed. Colors are 0xAABBGGRR, so red and blue are the other
 * way around than in most colors of Minecraft. In the memory of all common computers, that's the order RGBA, which GPUs expect. The alpha is premultiplied, so soft edges get too dark without a
 * pipeline for that, like {@code GuiPipeline.TEXTURED_PREMULTIPLIED_ALPHA}.
 */
public record SubtitleImage(int x, int y, int width, int height, int @NotNull [] pixels) {
}
