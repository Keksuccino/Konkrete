package de.keksuccino.persephone.media.video.decoder.color;

import org.jetbrains.annotations.NotNull;

/**
 * The red, green and blue that all colors of a video are mixed from. The positions are the ones of the CIE 1931 color diagram, from table 2 of ITU-T H.273. White is D65 in all of them.
 */
enum ColorPrimaries {

    /** Normal screens and videos. sRGB has the same ones. */
    BT_709(0.640D, 0.330D, 0.300D, 0.600D, 0.150D, 0.060D),
    /** HDR videos. No screen can show all of these colors. */
    BT_2020(0.708D, 0.292D, 0.170D, 0.797D, 0.131D, 0.046D),
    /** Many phones and Apple screens. */
    DISPLAY_P3(0.680D, 0.320D, 0.265D, 0.690D, 0.150D, 0.060D);

    private static final double WHITE_X = 0.3127D;
    private static final double WHITE_Y = 0.3290D;

    private final double redX;
    private final double redY;
    private final double greenX;
    private final double greenY;
    private final double blueX;
    private final double blueY;

    ColorPrimaries(double redX, double redY, double greenX, double greenY, double blueX, double blueY) {
        this.redX = redX;
        this.redY = redY;
        this.greenX = greenX;
        this.greenY = greenY;
        this.blueX = blueX;
        this.blueY = blueY;
    }

    /**
     * Returns the matrix that turns linear light of this red, green and blue into the one of other primaries.
     */
    double @NotNull [] convertTo(@NotNull ColorPrimaries other) {
        return ColorMatrices.chain(this.toXyz(), ColorMatrices.invert(other.toXyz()));
    }

    /**
     * Returns the matrix that turns linear light of this red, green and blue into XYZ, the colors that the diagram is made from.
     */
    private double[] toXyz() {
        double[] colors = {
                this.redX / this.redY, this.greenX / this.greenY, this.blueX / this.blueY,
                1.0D, 1.0D, 1.0D,
                (1.0D - this.redX - this.redY) / this.redY, (1.0D - this.greenX - this.greenY) / this.greenY, (1.0D - this.blueX - this.blueY) / this.blueY
        };
        double whiteX = WHITE_X / WHITE_Y;
        double whiteZ = (1.0D - WHITE_X - WHITE_Y) / WHITE_Y;
        // How much of every color makes white
        double[] inverse = ColorMatrices.invert(colors);
        for (int column = 0; column < 3; column++) {
            double amount = (inverse[column * 3] * whiteX) + inverse[(column * 3) + 1] + (inverse[(column * 3) + 2] * whiteZ);
            for (int row = 0; row < 3; row++) colors[(row * 3) + column] *= amount;
        }
        return colors;
    }

}
