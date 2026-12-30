package de.keksuccino.persephone.media.video.decoder.color;

import org.jetbrains.annotations.NotNull;

/**
 * For videos that only need a matrix. It calculates with integers, and without anything that would stop Java from working on several pixels at once.
 */
final class MatrixRowConverter implements RowConverter {

    /** Bits behind the point. The results need 10 more bits and the sign, so more of them don't fit into an int. Sums in between may overflow, that doesn't change the result. */
    private static final int FRACTION_BITS = 20;

    private final int[] matrix = new int[12];
    private final boolean dithered;

    /**
     * @param matrix See {@link de.keksuccino.persephone.media.video.decoder.YuvMatrix#create}.
     * @param dithered If the pixels have more than 8 bits.
     */
    MatrixRowConverter(float @NotNull [] matrix, int maxValue, boolean dithered) {
        this.dithered = dithered;
        double scale = 255.0D * (1 << FRACTION_BITS);
        for (int row = 0; row < 12; row += 4) {
            this.matrix[row] = (int) Math.rint(matrix[row] * scale / maxValue);
            this.matrix[row + 1] = (int) Math.rint(matrix[row + 1] * scale / (maxValue * PlaneRows.CHROMA_SCALE));
            this.matrix[row + 2] = (int) Math.rint(matrix[row + 2] * scale / (maxValue * PlaneRows.CHROMA_SCALE));
            this.matrix[row + 3] = (int) Math.rint(matrix[row + 3] * scale);
        }
    }

    @Override
    public void convert(int @NotNull [] luma, int @NotNull [] u, int @NotNull [] v, int y, int @NotNull [] pixels, int offset, int width) {
        int[] matrix = this.matrix;
        int redY = matrix[0];
        int redU = matrix[1];
        int redV = matrix[2];
        int greenY = matrix[4];
        int greenU = matrix[5];
        int greenV = matrix[6];
        int blueY = matrix[8];
        int blueU = matrix[9];
        int blueV = matrix[10];
        // Without dithering, all pixels add 0.5
        int noise = this.dithered ? Dithering.getRowStart(y) : (1 << (Dithering.FRACTION_BITS - 1));
        int noiseStep = this.dithered ? Dithering.STEP_X : 0;
        for (int x = 0; x < width; x++) {
            int rounding = (noise + (x * noiseStep)) >>> (Dithering.FRACTION_BITS - FRACTION_BITS);
            int red = ((redY * luma[x]) + (redU * u[x]) + (redV * v[x]) + matrix[3] + rounding) >> FRACTION_BITS;
            int green = ((greenY * luma[x]) + (greenU * u[x]) + (greenV * v[x]) + matrix[7] + rounding) >> FRACTION_BITS;
            int blue = ((blueY * luma[x]) + (blueU * u[x]) + (blueV * v[x]) + matrix[11] + rounding) >> FRACTION_BITS;
            red = Math.max(0, Math.min(255, red));
            green = Math.max(0, Math.min(255, green));
            blue = Math.max(0, Math.min(255, blue));
            pixels[offset + x] = 0xFF000000 | (red << 16) | (green << 8) | blue;
        }
    }

}
