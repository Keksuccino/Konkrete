package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.ChromaPosition;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.YuvMatrix;
import de.keksuccino.persephone.media.video.decoder.color.ConstantLuminance;
import de.keksuccino.persephone.media.video.decoder.color.LightMapping;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Calculates the numbers that {@code video.fsh} needs to turn the YUV pixels of a video into RGB pixels.
 */
final class VideoColorConversion {

    /** Size of the {@code VideoInfo} block of the shader: nine vec4. */
    static final int FLOATS = 36;
    private static final int CHROMA_TRANSFORM = 12;
    private static final int LIGHT_MATRIX = 16;
    private static final int LIGHT_INFO = 28;
    private static final int CONSTANT_LUMINANCE_SCALES = 32;

    private VideoColorConversion() {
    }

    /**
     * Returns the content of the {@code VideoInfo} block, see the shader for the meaning of the numbers.
     *
     * @param mapping NULL if the video doesn't need one. The last 20 numbers are 0 then, and the shader doesn't use them.
     */
    static float @NotNull [] create(@NotNull VideoColors colors, @Nullable LightMapping mapping, @NotNull PixelFormat format, int width, int height) {
        float[] info = new float[FLOATS];
        putMatrix(info, YuvMatrix.create(colors, format.bitDepth(), width, height), format);
        ChromaPosition position = colors.findChromaPosition();
        info[CHROMA_TRANSFORM] = getChromaScale(format.chromaShiftX(), format.planeWidth(1, width));
        info[CHROMA_TRANSFORM + 1] = getChromaScale(format.chromaShiftY(), format.planeHeight(1, height));
        info[CHROMA_TRANSFORM + 2] = getChromaOffset(format.chromaShiftX(), format.planeWidth(1, width), position.x);
        info[CHROMA_TRANSFORM + 3] = getChromaOffset(format.chromaShiftY(), format.planeHeight(1, height), position.y);
        if (mapping != null) {
            for (int i = 0; i < 9; i++) info[LIGHT_MATRIX + ((i / 3) * 4) + (i % 3)] = (float) mapping.lightMatrix[i];
            info[LIGHT_INFO] = mapping.gamma;
            info[LIGHT_INFO + 1] = mapping.gamutEdge;
            info[LIGHT_INFO + 2] = mapping.highlightScale;
            info[CONSTANT_LUMINANCE_SCALES] = (float) ConstantLuminance.RED_SCALE_LOW;
            info[CONSTANT_LUMINANCE_SCALES + 1] = (float) ConstantLuminance.RED_SCALE_HIGH;
            info[CONSTANT_LUMINANCE_SCALES + 2] = (float) ConstantLuminance.BLUE_SCALE_LOW;
            info[CONSTANT_LUMINANCE_SCALES + 3] = (float) ConstantLuminance.BLUE_SCALE_HIGH;
        }
        return info;
    }

    /**
     * The matrix is for pixels from 0 to 1. That's what the shader reads for 8 bits, but not for more.
     */
    private static void putMatrix(float[] info, float[] matrix, PixelFormat format) {
        System.arraycopy(matrix, 0, info, 0, YuvMatrix.VALUES);
        if (format.bitDepth() == 8) return;
        float scale = HalfFloatPixels.SCALE / format.maxValue();
        float zero = HalfFloatPixels.getZero(format.bitDepth());
        for (int row = 0; row < YuvMatrix.VALUES; row += 4) {
            for (int plane = 0; plane < 3; plane++) {
                info[row + plane] *= scale;
                info[row + 3] -= info[row + plane] * zero;
            }
        }
    }

    /**
     * From luma pixels to texture coordinates, which go from 0 to 1.
     */
    private static float getChromaScale(int shift, int chromaSize) {
        return 1.0F / (chromaSize << shift);
    }

    /**
     * Without an offset, the center of a chroma pixel would be in the middle of its two luma pixels. If it's at the first one, the sampling position has to move by a quarter of a chroma pixel to make up for that.
     *
     * @param position See {@link ChromaPosition#x}.
     */
    private static float getChromaOffset(int shift, int chromaSize, float position) {
        return (shift == 0) ? 0.0F : ((0.25F - (0.5F * position)) / chromaSize);
    }

}
