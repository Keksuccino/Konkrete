package de.keksuccino.persephone.media.video.decoder;

import org.jetbrains.annotations.NotNull;

/**
 * Calculates how to turn the YUV pixels of a video into RGB pixels, for shaders and everything else that does it on its own. {@link DecodedPicture#toArgb()} converts a whole picture.
 */
public final class YuvMatrix {

    /** Length of the array of {@link #create}: three rows with four numbers. */
    public static final int VALUES = 12;

    // Matrix coefficients of ITU-T H.273. From FCC to BT.601, all of them use the weights of BT.601.
    private static final int MATRIX_BT_709 = 1;
    private static final int MATRIX_FCC = 4;
    private static final int MATRIX_BT_601 = 6;
    /** Videos without color information use BT.601 up to this height (PAL DVDs), and BT.709 above it. */
    private static final int MAX_SD_HEIGHT = 576;

    private YuvMatrix() {
    }

    /**
     * Returns three rows with four numbers each, which turn {@code (Y, U, V, 1)} into red, green and blue:
     * <pre>{@code
     * float[] m = YuvMatrix.create(colors, height);
     * float red = (m[0] * y) + (m[1] * u) + (m[2] * v) + m[3];
     * float green = (m[4] * y) + (m[5] * u) + (m[6] * v) + m[7];
     * float blue = (m[8] * y) + (m[9] * u) + (m[10] * v) + m[11];
     * }</pre>
     * Y, U and V have to be from 0 to 1, so a byte has to get divided by 255. The results are for 0 to 1 too, but they can be outside of that and have to get clamped. For monochrome videos, U and V
     * don't matter.<br><br>
     *
     * This only knows BT.601, BT.709 and RGB. Videos with any other matrix, like the one of BT.2020, get the numbers of BT.709, so their colors aren't right.
     *
     * @param height The original height of the video, also if it gets shown in another size. It only matters if the video doesn't tell its colors: up to a height of 576 it gets BT.601 then, and
     *               BT.709 above it.
     * @return An array with {@link #VALUES} numbers, one row after the other.
     */
    public static float @NotNull [] create(@NotNull VideoColors colors, int height) {
        // Limited range uses 16 to 235 for luma and 16 to 240 for chroma. Zero chroma is 128 in both ranges.
        double lumaScale = colors.fullRange() ? 1.0D : (255.0D / 219.0D);
        double lumaOffset = colors.fullRange() ? 0.0D : (-16.0D / 219.0D);
        double chromaScale = colors.fullRange() ? 1.0D : (255.0D / 224.0D);
        double chromaOffset = chromaScale * (-128.0D / 255.0D);
        float[] matrix = new float[VALUES];
        if (colors.monochrome()) {
            for (int row = 0; row < 3; row++) {
                putRow(matrix, row, lumaScale, 0.0D, 0.0D, lumaOffset);
            }
            return matrix;
        }
        if (colors.matrixCoefficients() == VideoColors.IDENTITY) {
            // The planes are green, blue and red, and all of them use the range of luma
            putRow(matrix, 0, 0.0D, 0.0D, lumaScale, lumaOffset);
            putRow(matrix, 1, lumaScale, 0.0D, 0.0D, lumaOffset);
            putRow(matrix, 2, 0.0D, lumaScale, 0.0D, lumaOffset);
            return matrix;
        }
        // How much red and blue add to the brightness, BT.601 or BT.709
        boolean sd = isSd(colors.matrixCoefficients(), height);
        double kr = sd ? 0.299D : 0.2126D;
        double kb = sd ? 0.114D : 0.0722D;
        double kg = 1.0D - kr - kb;
        double redV = 2.0D * (1.0D - kr);
        double blueU = 2.0D * (1.0D - kb);
        double greenU = -blueU * kb / kg;
        double greenV = -redV * kr / kg;
        putRow(matrix, 0, lumaScale, 0.0D, redV * chromaScale, lumaOffset + (redV * chromaOffset));
        putRow(matrix, 1, lumaScale, greenU * chromaScale, greenV * chromaScale, lumaOffset + ((greenU + greenV) * chromaOffset));
        putRow(matrix, 2, lumaScale, blueU * chromaScale, 0.0D, lumaOffset + (blueU * chromaOffset));
        return matrix;
    }

    /**
     * The matrix coefficients that a video without color information most likely uses: BT.601 up to a height of 576, and BT.709 above it.
     *
     * @param height The original height of the video.
     */
    public static int guess(int height) {
        return (height <= MAX_SD_HEIGHT) ? MATRIX_BT_601 : MATRIX_BT_709;
    }

    /**
     * If a video uses the colors of BT.709 with limited range, like nearly all HD videos.
     *
     * @param height See {@link #create(VideoColors, int)}.
     */
    public static boolean isLimitedBt709(@NotNull VideoColors colors, int height) {
        int matrix = (colors.matrixCoefficients() == VideoColors.UNSPECIFIED) ? guess(height) : colors.matrixCoefficients();
        return (matrix == MATRIX_BT_709) && !colors.fullRange();
    }

    private static boolean isSd(int matrixCoefficients, int height) {
        if (matrixCoefficients == VideoColors.UNSPECIFIED) matrixCoefficients = guess(height);
        return (matrixCoefficients >= MATRIX_FCC) && (matrixCoefficients <= MATRIX_BT_601);
    }

    private static void putRow(float @NotNull [] matrix, int row, double y, double u, double v, double offset) {
        matrix[row * 4] = (float) y;
        matrix[(row * 4) + 1] = (float) u;
        matrix[(row * 4) + 2] = (float) v;
        matrix[(row * 4) + 3] = (float) offset;
    }

}
