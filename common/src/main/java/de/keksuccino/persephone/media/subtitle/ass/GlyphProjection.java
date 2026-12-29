package de.keksuccino.persephone.media.subtitle.ass;

import org.jetbrains.annotations.NotNull;

/**
 * Calculates the matrix that puts a glyph on the screen: it gets sheared, rotated around the three axes, and then looked at by a camera in front of the screen. The rotation happens around the center of the whole event, which also is
 * the point the camera looks at.
 */
final class GlyphProjection {

    /** Distance of the camera in pixels of the video that the author worked with. */
    private static final double CAMERA_DISTANCE = 20000.0 / 64.0;

    private double aspect;
    /** Distance of the camera in 1/64 pixels. */
    private double distance;
    private double shearX;
    private double sinX;
    private double cosX;
    private double sinY;
    private double cosY;
    private double sinZ;
    private double cosZ;
    /** The first two columns after the rotation: where the X and Y axis of a glyph point to. The third value is the depth. */
    private final double[] axisX = new double[3];
    private final double[] axisY = new double[3];
    private final double[] position = new double[3];

    /**
     * Prepares everything that is the same for all glyphs with this style.
     */
    void setStyle(@NotNull TextStyle style, @NotNull EventScale scale, double aspect) {
        this.aspect = aspect;
        this.distance = CAMERA_DISTANCE * 64.0 * scale.layoutY();
        double x = Math.toRadians(style.rotationX);
        double y = Math.toRadians(style.rotationY);
        double z = Math.toRadians(style.rotationZ);
        // With Y going down, positive angles have to turn counterclockwise
        this.sinX = -Math.sin(x);
        this.cosX = Math.cos(x);
        this.sinY = Math.sin(y);
        this.cosY = Math.cos(y);
        this.sinZ = -Math.sin(z);
        this.cosZ = Math.cos(z);
        this.shearX = (style.shearX * style.scaleX) / style.scaleY;
        this.rotate(1.0, (style.shearY * style.scaleY) / style.scaleX, this.axisX);
        this.rotate(this.shearX, 1.0, this.axisY);
    }

    private void rotate(double x, double y, double @NotNull [] target) {
        double x2 = (x * this.cosZ) - (y * this.sinZ);
        double y2 = (x * this.sinZ) + (y * this.cosZ);
        double depth = y2 * this.sinX;
        target[0] = (x2 * this.cosY) - (depth * this.sinY);
        target[1] = y2 * this.cosX;
        target[2] = (x2 * this.sinY) + (depth * this.cosY);
    }

    /**
     * Calculates the matrix for a glyph. It turns positions around the origin of the glyph into positions on the screen, both in 1/64 pixels.
     *
     * @param offsetX Position of the glyph relative to the center of the rotation, in 1/64 pixels.
     * @param ascent Of the glyph. Shearing keeps the top of the line at its place.
     * @param screenX Where the glyph is on the screen without any rotation, in 1/64 pixels.
     * @param matrix Gets 3x3 numbers, row by row. The last row is the depth.
     */
    void project(int offsetX, int offsetY, int ascent, double screenX, double screenY, double @NotNull [] matrix) {
        this.rotate(offsetX + (ascent * this.shearX), offsetY, this.position);
        // Where the center is on the screen
        double centerX = screenX - (offsetX * this.aspect);
        double centerY = screenY - offsetY;
        double scaleX = this.distance * this.aspect;
        for (int column = 0; column < 3; column++) {
            double[] source = (column == 0) ? this.axisX : ((column == 1) ? this.axisY : this.position);
            double depth = (column == 2) ? (source[2] + this.distance) : source[2];
            matrix[column] = (depth * centerX) + (source[0] * scaleX);
            matrix[column + 3] = (depth * centerY) + (source[1] * this.distance);
            matrix[column + 6] = depth;
        }
    }

}
