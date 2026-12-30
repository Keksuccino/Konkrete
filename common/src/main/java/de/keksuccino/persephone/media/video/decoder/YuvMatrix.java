package de.keksuccino.persephone.media.video.decoder;

import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.decoder.color.ColorMatrices;
import org.jetbrains.annotations.NotNull;

/**
 * Calculates how to turn the YUV pixels of a video into RGB pixels, for shaders and everything else that does it on its own. {@link DecodedPicture#toArgb()} converts a whole picture.
 */
public final class YuvMatrix {

    /** Length of the array of {@link #create}: three rows with four numbers. */
    public static final int VALUES = 12;

    // Matrix coefficients of ITU-T H.273, together with the ones in ColorInfo
    private static final int MATRIX_BT_709 = 1;
    private static final int MATRIX_FCC = 4;
    private static final int MATRIX_BT_601_PAL = 5;
    private static final int MATRIX_BT_601_NTSC = 6;
    private static final int MATRIX_SMPTE_240M = 7;
    private static final int MATRIX_YCGCO = 8;
    /** The largest height of SD videos (PAL DVDs). */
    private static final int MAX_SD_HEIGHT = 576;
    /** HD videos start at this width. Films are often wider than 16:9 and have no black bars, so they can be less high than SD videos, like 1280x536. */
    private static final int MIN_HD_WIDTH = 1280;

    // How much red and blue add to the brightness, from table 4 of H.273
    private static final double[] WEIGHTS_BT_709 = {0.2126D, 0.0722D};
    private static final double[] WEIGHTS_FCC = {0.30D, 0.11D};
    private static final double[] WEIGHTS_BT_601 = {0.299D, 0.114D};
    private static final double[] WEIGHTS_SMPTE_240M = {0.212D, 0.087D};
    private static final double[] WEIGHTS_BT_2020 = {0.2627D, 0.0593D};
    // Equations 54 to 57 of H.273
    private static final double[] FROM_YCGCO = {1, -1, 1, 1, 1, 0, 1, -1, -1};
    // Equations 79 to 84 of H.273
    private static final double[] TO_ICTCP_PQ = {0.5D, 0.5D, 0.0D, 6610 / 4096.0D, -13613 / 4096.0D, 7003 / 4096.0D, 17933 / 4096.0D, -17390 / 4096.0D, -543 / 4096.0D};
    private static final double[] TO_ICTCP_HLG = {0.5D, 0.5D, 0.0D, 3625 / 4096.0D, -7465 / 4096.0D, 3840 / 4096.0D, 9500 / 4096.0D, -9212 / 4096.0D, -288 / 4096.0D};
    /** For planes that already are what's needed, in the order green (or Y), blue and red. */
    private static final double[] FROM_PLANES = {0, 0, 1, 1, 0, 0, 0, 1, 0};

    private YuvMatrix() {
    }

    /**
     * Returns three rows with four numbers each, which turn {@code (Y, U, V, 1)} into red, green and blue:
     * <pre>{@code
     * float[] m = YuvMatrix.create(colors, 8, width, height);
     * float red = (m[0] * y) + (m[1] * u) + (m[2] * v) + m[3];
     * float green = (m[4] * y) + (m[5] * u) + (m[6] * v) + m[7];
     * float blue = (m[8] * y) + (m[9] * u) + (m[10] * v) + m[11];
     * }</pre>
     * Y, U and V have to be from 0 to 1, so a pixel has to get divided by the largest possible value, which is 255 for 8 bits and 1023 for 10 bits. The results are for 0 to 1 too, but they can be outside of that and
     * have to get clamped. For monochrome videos, U and V don't matter.<br><br>
     *
     * For HDR videos and videos with BT.2020 or P3 colors, the results are right for a screen with the same colors, but not for a normal one. {@link DecodedPicture#toArgb()} does everything else that these videos
     * need. With ICtCp, the results aren't red, green and blue yet, and with constant luminance, they are V, Y and U without the offsets of the range. Both are very rare.
     *
     * @param bitDepth Bits per pixel and plane, see {@link de.keksuccino.persephone.media.video.decoder.frame.PixelFormat#bitDepth()}.
     * @param width The original size of the video, also if it gets shown in another one. It only matters if the video doesn't tell its colors, see {@link #guess}.
     * @return An array with {@link #VALUES} numbers, one row after the other.
     */
    public static float @NotNull [] create(@NotNull VideoColors colors, int bitDepth, int width, int height) {
        // Limited range uses 16 to 235 for luma and 16 to 240 for chroma, times 4 for 10 bits, and times 16 for 12 bits. Zero chroma is 128 in both ranges.
        double unit = (1 << (bitDepth - 8)) / (double) ((1 << bitDepth) - 1);
        double lumaScale = colors.fullRange() ? 1.0D : (1.0D / (219.0D * unit));
        double lumaOffset = colors.fullRange() ? 0.0D : (-16.0D / 219.0D);
        int coefficients = findMatrix(colors, width, height);
        double[] matrix = colors.monochrome() ? new double[]{1, 0, 0, 1, 0, 0, 1, 0, 0} : createMatrix(colors, coefficients);
        double chromaScale = colors.fullRange() ? 1.0D : (1.0D / (224.0D * unit));
        double chromaOffset = -128.0D * unit * chromaScale;
        if (coefficients == VideoColors.IDENTITY) {
            chromaScale = lumaScale;
            chromaOffset = lumaOffset;
        } else if (coefficients == MATRIX_YCGCO) {
            // The planes get calculated from red, green and blue with limited range, so all of them have the scale of luma
            chromaScale = lumaScale;
            chromaOffset = -128.0D * unit * lumaScale;
        }
        float[] result = new float[VALUES];
        for (int row = 0; row < 3; row++) {
            double y = matrix[row * 3];
            double u = matrix[(row * 3) + 1];
            double v = matrix[(row * 3) + 2];
            result[row * 4] = (float) (y * lumaScale);
            result[(row * 4) + 1] = (float) (u * chromaScale);
            result[(row * 4) + 2] = (float) (v * chromaScale);
            result[(row * 4) + 3] = (float) ((y * lumaOffset) + ((u + v) * chromaOffset));
        }
        return result;
    }

    /**
     * If a video uses the colors of BT.709 with limited range, like nearly all HD videos.
     *
     * @param width See {@link #create}.
     */
    public static boolean isLimitedBt709(@NotNull VideoColors colors, int width, int height) {
        return (findMatrix(colors, width, height) == MATRIX_BT_709) && !colors.fullRange();
    }

    /**
     * The matrix for Y from 0 to 1, and U and V from -0.5 to 0.5.
     */
    private static double[] createMatrix(VideoColors colors, int coefficients) {
        return switch (coefficients) {
            case VideoColors.IDENTITY, ColorInfo.MATRIX_BT_2020_CONSTANT -> FROM_PLANES;
            case MATRIX_YCGCO -> FROM_YCGCO;
            case ColorInfo.MATRIX_ICTCP -> ColorMatrices.invert((colors.transferCharacteristics() == ColorInfo.TRANSFER_HLG) ? TO_ICTCP_HLG : TO_ICTCP_PQ);
            case MATRIX_FCC -> createMatrix(WEIGHTS_FCC);
            case MATRIX_BT_601_PAL, MATRIX_BT_601_NTSC -> createMatrix(WEIGHTS_BT_601);
            case MATRIX_SMPTE_240M -> createMatrix(WEIGHTS_SMPTE_240M);
            case ColorInfo.MATRIX_BT_2020 -> createMatrix(WEIGHTS_BT_2020);
            default -> createMatrix(WEIGHTS_BT_709);
        };
    }

    /**
     * Solves equations 45 to 47 of H.273 for red, green and blue.
     */
    private static double[] createMatrix(double[] weights) {
        double red = weights[0];
        double blue = weights[1];
        double green = 1.0D - red - blue;
        double redV = 2.0D * (1.0D - red);
        double blueU = 2.0D * (1.0D - blue);
        return new double[]{1.0D, 0.0D, redV, 1.0D, -blueU * blue / green, -redV * red / green, 1.0D, blueU, 0.0D};
    }

    /**
     * The matrix coefficients that get used for a video. If it doesn't tell them, or if they have a number that no real video uses, the other information decides.
     */
    private static int findMatrix(VideoColors colors, int width, int height) {
        return switch (colors.matrixCoefficients()) {
            case VideoColors.IDENTITY, MATRIX_BT_709, MATRIX_FCC, MATRIX_BT_601_PAL, MATRIX_BT_601_NTSC, MATRIX_SMPTE_240M, MATRIX_YCGCO, ColorInfo.MATRIX_BT_2020, ColorInfo.MATRIX_ICTCP -> colors.matrixCoefficients();
            // The formula for constant luminance only exists for normal videos
            case ColorInfo.MATRIX_BT_2020_CONSTANT -> colors.isHdr() ? ColorInfo.MATRIX_BT_2020 : ColorInfo.MATRIX_BT_2020_CONSTANT;
            default -> (colors.isHdr() || (colors.primaries() == ColorInfo.PRIMARIES_BT_2020)) ? ColorInfo.MATRIX_BT_2020 : guess(width, height);
        };
    }

    /**
     * The matrix coefficients that a video without any color information most likely uses: BT.709 if it's at least 1280 pixels wide or higher than 576, otherwise BT.601.
     *
     * @param width The original size of the video.
     */
    public static int guess(int width, int height) {
        return ((width >= MIN_HD_WIDTH) || (height > MAX_SD_HEIGHT)) ? MATRIX_BT_709 : MATRIX_BT_601_NTSC;
    }

}
