package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.YuvMatrix;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Calculates the numbers that {@code video.fsh} needs to turn the YUV pixels of a video into RGB pixels.
 */
final class VideoColorConversion {

    /** Size of the {@code VideoInfo} block of the shader: four vec4. */
    static final int FLOATS = YuvMatrix.VALUES + 4;

    private VideoColorConversion() {
    }

    /**
     * Returns the content of the {@code VideoInfo} block: three rows that turn {@code (Y, U, V, 1)} into red, green and blue, and the scale and offset
     * that turn a pixel position of the picture into a texture coordinate of the chroma planes. The shader reads all pixels as values from 0 to 1.
     */
    static float @NotNull [] create(@NotNull VideoColors colors, int width, int height) {
        float[] info = Arrays.copyOf(YuvMatrix.create(colors, 8, width, height), FLOATS);
        // A chroma pixel covers 2x2 luma pixels. Its center is at the left luma pixels, vertically between both of them, or at the upper ones when it's colocated.
        // Moving the sampling position by a quarter of a chroma pixel makes up for that, compared to a center in the middle of all four.
        int chromaWidth = (width + 1) >> 1;
        int chromaHeight = (height + 1) >> 1;
        info[12] = 0.5F / chromaWidth;
        info[13] = 0.5F / chromaHeight;
        info[14] = 0.25F / chromaWidth;
        info[15] = (0.25F - (0.5F * colors.findChromaPosition().y)) / chromaHeight;
        return info;
    }

}
