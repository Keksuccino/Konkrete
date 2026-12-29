package de.keksuccino.persephone.rendering.transform;

import de.keksuccino.persephone.math.GeometryUtils;
import org.joml.Matrix3x2f;

/**
 * Finds out if the mouse is over a rectangle that got rotated and tilted around its center with {@link PoseUtils#rotateAndTilt(Matrix3x2f, float, float, float, float, float)}.
 *
 * <pre>{@code
 * private final RotatedHitbox hitbox = new RotatedHitbox();
 *
 * this.hitbox.setRotation(this.rotation, 0.0F, 0.0F);
 * boolean hovered = this.hitbox.contains(mouseX, mouseY, x, y, width, height);
 * }</pre>
 *
 * <p>The hitbox only remembers the rotation. The rectangle is a parameter, so it can move and change its size at any time.
 * Rectangles that can't be seen because they get looked at exactly from the side, like with a tilt of 90 degrees, count as not rotated.</p>
 */
public final class RotatedHitbox {

    private static final double MIN_DETERMINANT = 1.0E-6D;

    private float rotation;
    private float verticalTilt;
    private float horizontalTilt;
    private boolean transformed;
    private double inverse00;
    private double inverse01;
    private double inverse10;
    private double inverse11;

    /**
     * All angles are in degrees. This is cheap when they didn't change, so it can get called every frame.
     */
    public void setRotation(float rotation, float verticalTilt, float horizontalTilt) {
        if ((this.rotation == rotation) && (this.verticalTilt == verticalTilt) && (this.horizontalTilt == horizontalTilt)) return;
        this.rotation = rotation;
        this.verticalTilt = verticalTilt;
        this.horizontalTilt = horizontalTilt;
        this.transformed = false;
        if ((rotation == 0.0F) && (verticalTilt == 0.0F) && (horizontalTilt == 0.0F)) return;

        double sinX = Math.sin(Math.toRadians(verticalTilt));
        double cosX = Math.cos(Math.toRadians(verticalTilt));
        double sinY = Math.sin(Math.toRadians(horizontalTilt));
        double cosY = Math.cos(Math.toRadians(horizontalTilt));
        double sinZ = Math.sin(Math.toRadians(rotation));
        double cosZ = Math.cos(Math.toRadians(rotation));

        // The XY part of Rx(verticalTilt) * Ry(horizontalTilt) * Rz(rotation), the same matrix PoseUtils#rotateAndTilt applies.
        // This part has to get inverted, not the 3D rotation, because the tilt compresses the rectangle on the screen.
        double m00 = cosY * cosZ;
        double m01 = -cosY * sinZ;
        double m10 = (sinX * sinY * cosZ) + (cosX * sinZ);
        double m11 = (cosX * cosZ) - (sinX * sinY * sinZ);
        double determinant = (m00 * m11) - (m01 * m10);
        if (!Double.isFinite(determinant) || (Math.abs(determinant) < MIN_DETERMINANT)) return;
        this.inverse00 = m11 / determinant;
        this.inverse01 = -m01 / determinant;
        this.inverse10 = -m10 / determinant;
        this.inverse11 = m00 / determinant;
        this.transformed = true;
    }

    /**
     * True if the mouse is over the rotated rectangle. The right and bottom edges don't belong to it.
     *
     * <p>If the pose also got moved or scaled before {@link PoseUtils#rotateAndTilt(Matrix3x2f, float, float, float, float, float)}, the position of the mouse has to be converted for that first,
     * because the hitbox only knows the rotation.</p>
     *
     * @param mouseX the position on the screen. One that already belongs to the rotated pose, like from {@link de.keksuccino.persephone.rendering.GuiMouse}, would get rotated twice.
     * @param mouseY see {@code mouseX}
     * @param x the position of the rectangle without the rotation. The center of the rectangle has to be the center that it got rotated around.
     * @param y see {@code x}
     */
    public boolean contains(double mouseX, double mouseY, double x, double y, double width, double height) {
        return GeometryUtils.isInRect(this.toLocalX(mouseX, mouseY, x, y, width, height), this.toLocalY(mouseX, mouseY, x, y, width, height), x, y, width, height);
    }

    /**
     * Turns a point of the screen into the X coordinate it would have if the rectangle wasn't rotated, for example to find out where a slider got clicked.
     * The point can be outside of the rectangle, like when the mouse leaves it while dragging.
     *
     * @param mouseX the position on the screen, not one that already belongs to the rotated pose
     * @param mouseY see {@code mouseX}
     * @param x the position of the rectangle without the rotation
     * @param y see {@code x}
     */
    public double toLocalX(double mouseX, double mouseY, double x, double y, double width, double height) {
        if (!this.transformed) return mouseX;
        double centerX = x + (width / 2.0D);
        double centerY = y + (height / 2.0D);
        return centerX + (this.inverse00 * (mouseX - centerX)) + (this.inverse01 * (mouseY - centerY));
    }

    /**
     * Turns a point of the screen into the Y coordinate it would have if the rectangle wasn't rotated, see {@link #toLocalX(double, double, double, double, double, double)}.
     */
    public double toLocalY(double mouseX, double mouseY, double x, double y, double width, double height) {
        if (!this.transformed) return mouseY;
        double centerX = x + (width / 2.0D);
        double centerY = y + (height / 2.0D);
        return centerY + (this.inverse10 * (mouseX - centerX)) + (this.inverse11 * (mouseY - centerY));
    }

    /**
     * False if the rectangle isn't rotated, or if it can't be seen because of its tilt.
     */
    public boolean isTransformed() {
        return this.transformed;
    }

    public float getRotation() {
        return this.rotation;
    }

    public float getVerticalTilt() {
        return this.verticalTilt;
    }

    public float getHorizontalTilt() {
        return this.horizontalTilt;
    }

}
