package de.keksuccino.persephone.rendering;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2fc;

/**
 * What {@link GuiGraphicsExtractor} thinks where the mouse is. Use {@link GuiMouse} instead of this.
 *
 * @param mouseX the position that widgets see
 * @param mouseY the position that widgets see
 * @param screenX the position on the screen, no matter which pose is active
 * @param screenY the position on the screen, no matter which pose is active
 * @param pose maps the positions that widgets see to the screen, or NULL if they are the same
 */
@ApiStatus.Internal
public record GuiMouseOverride(int mouseX, int mouseY, double screenX, double screenY, @Nullable Matrix3x2fc pose) {

    // Points are whole units, so their center gets mapped. Their corner could end up in the unit next to them because of rounding.
    private static final float CENTER = 0.5F;

    /**
     * Maps a position that a widget sees to the screen, where scissors are.
     */
    public int toScreenX(int x, int y) {
        return (this.pose == null) ? x : Mth.floor(mapX(this.pose, x + CENTER, y + CENTER));
    }

    /**
     * Same as {@link #toScreenX(int, int)}, but for the Y coordinate.
     */
    public int toScreenY(int x, int y) {
        return (this.pose == null) ? y : Mth.floor(mapY(this.pose, x + CENTER, y + CENTER));
    }

    /**
     * The opposite of {@link #toScreenX(int, int)}. Positions stay the same in collapsed poses, where nothing is visible.
     */
    public int toLocalX(int x, int y) {
        double localX = (this.pose != null) ? unmapX(this.pose, x + CENTER, y + CENTER) : x;
        return Double.isFinite(localX) ? Mth.floor(localX) : x;
    }

    /**
     * Same as {@link #toLocalX(int, int)}, but for the Y coordinate.
     */
    public int toLocalY(int x, int y) {
        double localY = (this.pose != null) ? unmapY(this.pose, x + CENTER, y + CENTER) : y;
        return Double.isFinite(localY) ? Mth.floor(localY) : y;
    }

    @NotNull
    static GuiMouseOverride ofPosition(int mouseX, int mouseY, @Nullable GuiMouseOverride outer) {
        Matrix3x2fc pose = (outer != null) ? outer.pose : null;
        if (pose == null) return new GuiMouseOverride(mouseX, mouseY, mouseX + CENTER, mouseY + CENTER, null);
        return new GuiMouseOverride(mouseX, mouseY, mapX(pose, mouseX + CENTER, mouseY + CENTER), mapY(pose, mouseX + CENTER, mouseY + CENTER), pose);
    }

    /**
     * @param pose must not change anymore
     */
    @NotNull
    static GuiMouseOverride ofPose(int mouseX, int mouseY, @NotNull Matrix3x2fc pose, @Nullable GuiMouseOverride outer) {
        double screenX = (outer != null) ? outer.screenX : (mouseX + CENTER);
        double screenY = (outer != null) ? outer.screenY : (mouseY + CENTER);
        double localX = unmapX(pose, screenX, screenY);
        double localY = unmapY(pose, screenX, screenY);
        // Nothing in a collapsed pose is visible, so the mouse can't be over it. Minecraft uses -1 for that as well.
        if (!Double.isFinite(localX) || !Double.isFinite(localY)) return new GuiMouseOverride(-1, -1, screenX, screenY, pose);
        return new GuiMouseOverride(Mth.floor(localX), Mth.floor(localY), screenX, screenY, pose);
    }

    private static double mapX(@NotNull Matrix3x2fc pose, float x, float y) {
        return ((double)pose.m00() * x) + ((double)pose.m10() * y) + pose.m20();
    }

    private static double mapY(@NotNull Matrix3x2fc pose, float x, float y) {
        return ((double)pose.m01() * x) + ((double)pose.m11() * y) + pose.m21();
    }

    /**
     * @return Not finite if the pose is collapsed.
     */
    private static double unmapX(@NotNull Matrix3x2fc pose, double screenX, double screenY) {
        return (((screenX - pose.m20()) * pose.m11()) - ((screenY - pose.m21()) * pose.m10())) / getDeterminant(pose);
    }

    private static double unmapY(@NotNull Matrix3x2fc pose, double screenX, double screenY) {
        return (((screenY - pose.m21()) * pose.m00()) - ((screenX - pose.m20()) * pose.m01())) / getDeterminant(pose);
    }

    private static double getDeterminant(@NotNull Matrix3x2fc pose) {
        return ((double)pose.m00() * pose.m11()) - ((double)pose.m10() * pose.m01());
    }

}
