package de.keksuccino.persephone.rendering.transform;

import org.jetbrains.annotations.NotNull;
import org.joml.Matrix3x2f;

/**
 * Changes the pose of the GUI, which is what {@code graphics.pose()} returns. Push the pose before and pop it afterwards.
 */
public final class PoseUtils {

    private PoseUtils() {
    }

    /**
     * Rotates and tilts everything that gets drawn from now on around the given center. The rotation comes first, and the tilt always goes around the axes that the pose had before, no matter how far
     * the content is rotated.
     *
     * <p>The pose is 2D, so a tilt can't add a perspective. It compresses the content, as if the camera was infinitely far away. Use a {@link RotatedHitbox} to find out if the mouse is over something that got drawn like this.</p>
     *
     * <p>With a tilt of 90 degrees, nothing is visible. If only one of the tilts is between 90 and 270 degrees, the content shows its back. The GPU doesn't draw the back of fills, textures, text and
     * icons, so they disappear. {@link de.keksuccino.persephone.rendering.shape.GuiShapes} and {@link de.keksuccino.persephone.rendering.blur.GuiBlur} stay visible.</p>
     *
     * @param rotation in degrees, clockwise
     * @param verticalTilt in degrees, around the X axis
     * @param horizontalTilt in degrees, around the Y axis
     */
    public static void rotateAndTilt(@NotNull Matrix3x2f pose, float centerX, float centerY, float rotation, float verticalTilt, float horizontalTilt) {
        pose.translate(centerX, centerY);
        if ((verticalTilt != 0.0F) || (horizontalTilt != 0.0F)) {
            // The XY part of the 3D rotation Rx(verticalTilt) * Ry(horizontalTilt). RotatedHitbox inverts the same matrix, so both have to stay the same.
            double vertical = Math.toRadians(verticalTilt);
            double horizontal = Math.toRadians(horizontalTilt);
            float tilt00 = (float)Math.cos(horizontal);
            float tilt10 = (float)(Math.sin(vertical) * Math.sin(horizontal));
            float tilt11 = (float)Math.cos(vertical);
            // Multiplied by hand, so this doesn't allocate a matrix every time
            pose.set((pose.m00() * tilt00) + (pose.m10() * tilt10), (pose.m01() * tilt00) + (pose.m11() * tilt10), pose.m10() * tilt11, pose.m11() * tilt11, pose.m20(), pose.m21());
        }
        if (rotation != 0.0F) pose.rotate((float)Math.toRadians(rotation));
        pose.translate(-centerX, -centerY);
    }

    /**
     * Rotates everything that gets drawn from now on around the given center.
     *
     * @param rotation in degrees, clockwise
     */
    public static void rotateAround(@NotNull Matrix3x2f pose, float centerX, float centerY, float rotation) {
        rotateAndTilt(pose, centerX, centerY, rotation, 0.0F, 0.0F);
    }

}
