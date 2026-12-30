package de.keksuccino.persephone.media.video.decoder.color;

import org.jetbrains.annotations.NotNull;

/**
 * Matrices with three rows and three columns that turn colors into other colors. They are arrays with 9 numbers, one row after the other.
 */
public final class ColorMatrices {

    private ColorMatrices() {
    }

    /**
     * Returns the matrix that does the same as {@code first}, and {@code second} after it.
     */
    public static double @NotNull [] chain(double @NotNull [] first, double @NotNull [] second) {
        double[] result = new double[9];
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                for (int i = 0; i < 3; i++) result[(row * 3) + column] += second[(row * 3) + i] * first[(i * 3) + column];
            }
        }
        return result;
    }

    /**
     * Returns the matrix for the opposite direction.
     */
    public static double @NotNull [] invert(double @NotNull [] matrix) {
        double[] result = new double[9];
        double determinant = 0.0D;
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                // With the next two rows and columns, starting again at 0 behind the last one, every cofactor already has the right sign
                int row1 = ((row + 1) % 3) * 3;
                int row2 = ((row + 2) % 3) * 3;
                int column1 = (column + 1) % 3;
                int column2 = (column + 2) % 3;
                double cofactor = (matrix[row1 + column1] * matrix[row2 + column2]) - (matrix[row1 + column2] * matrix[row2 + column1]);
                result[(column * 3) + row] = cofactor;
                if (row == 0) determinant += matrix[column] * cofactor;
            }
        }
        for (int i = 0; i < 9; i++) result[i] /= determinant;
        return result;
    }

}
