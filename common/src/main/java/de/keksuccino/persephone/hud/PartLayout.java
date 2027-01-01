package de.keksuccino.persephone.hud;

import de.keksuccino.persephone.rendering.transform.GuiAnchor;
import de.keksuccino.persephone.rendering.transform.GuiArea;
import de.keksuccino.persephone.rendering.transform.PoseUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;
import org.joml.Matrix3x2fc;
import org.joml.Vector2f;
import java.util.List;
import java.util.function.Function;

/**
 * Calculates where a part ends up and how it looks like, out of its original place and all changes that affect it.
 *
 * <p>The part keeps a rectangle during the calculation, which starts at the original place. The changes apply to it one after another: first the scale, then the place, then the offset. Rotation, tilt and colors
 * get collected, because their order doesn't matter. The rotation always goes around the center of the final rectangle.</p>
 */
final class PartLayout {

    private static final int WHITE = 0xFFFFFF;

    /** From the original place to the final one, including everything that the parents do. */
    final Matrix3x2f matrix = new Matrix3x2f();
    private final Matrix3x2f ownMatrix = new Matrix3x2f();
    private final Matrix3x2f inverseParentMatrix = new Matrix3x2f();
    private final Vector2f point = new Vector2f();

    private GuiArea original = new GuiArea(0.0F, 0.0F, 0.0F, 0.0F);
    private float x;
    private float y;
    private float scaleX;
    private float scaleY;
    private float rotation;
    private float verticalTilt;
    private float horizontalTilt;
    private float red;
    private float green;
    private float blue;
    private float hiddenAmount;

    /** How much the part and its parents get scaled together. */
    float totalScaleX = 1.0F;
    float totalScaleY = 1.0F;
    float opacity = 1.0F;
    int tint = WHITE;

    /**
     * @param original where the part would be without changes
     * @param changes in the order they apply
     * @param parent NULL if the part has none
     * @param canHide false if changes that hide the part have no effect right now
     * @param otherParts returns the final area of another part, or NULL if it isn't visible or can't be used
     */
    void calculate(@NotNull GuiArea original, @NotNull List<ActiveChange> changes, @Nullable PartLayout parent, boolean canHide, float screenWidth, float screenHeight, @NotNull Function<HudPart, GuiArea> otherParts) {
        this.start(original, parent);
        GuiAnchor pivot = GuiAnchor.closestTo(original, screenWidth, screenHeight);
        for (ActiveChange change : changes) {
            HudChange.Values values = change.to();
            if (values.place() != null) pivot = values.place().ownPoint();
            this.scale(change, (values.pivot() != null) ? values.pivot() : pivot);
            this.place(change, screenWidth, screenHeight, otherParts);
            this.x += change.mix(change.from().offsetX(), values.offsetX(), 0.0F);
            this.y += change.mix(change.from().offsetY(), values.offsetY(), 0.0F);
            if (values.keepOnScreen()) this.keepOnScreen(change.weight(), parent, screenWidth, screenHeight);
            this.changeLook(change);
        }
        if (!canHide) this.hiddenAmount = 0.0F;
        this.finish(parent);
    }

    private void start(@NotNull GuiArea original, @Nullable PartLayout parent) {
        this.original = original;
        this.x = original.x();
        this.y = original.y();
        this.scaleX = 1.0F;
        this.scaleY = 1.0F;
        this.rotation = 0.0F;
        this.verticalTilt = 0.0F;
        this.horizontalTilt = 0.0F;
        this.red = 1.0F;
        this.green = 1.0F;
        this.blue = 1.0F;
        this.opacity = 1.0F;
        this.hiddenAmount = 0.0F;
        this.inverseParentMatrix.identity();
        // A parent with a scale of 0 can't be inverted, but then nothing is visible anyway
        if ((parent != null) && (parent.matrix.determinant() != 0.0F)) parent.matrix.invert(this.inverseParentMatrix);
    }

    private float width() {
        return this.original.width() * this.scaleX;
    }

    private float height() {
        return this.original.height() * this.scaleY;
    }

    private void scale(@NotNull ActiveChange change, @NotNull GuiAnchor pivot) {
        float oldWidth = this.width();
        float oldHeight = this.height();
        this.scaleX *= change.mix(change.from().scaleX(), change.to().scaleX(), 1.0F);
        this.scaleY *= change.mix(change.from().scaleY(), change.to().scaleY(), 1.0F);
        this.x += (oldWidth - this.width()) * pivot.horizontal();
        this.y += (oldHeight - this.height()) * pivot.vertical();
    }

    private void place(@NotNull ActiveChange change, float screenWidth, float screenHeight, @NotNull Function<HudPart, GuiArea> otherParts) {
        HudChange.Place from = change.from().place();
        HudChange.Place to = change.to().place();
        if ((from == null) && (to == null)) return;
        float naturalX = this.x;
        float naturalY = this.y;
        this.moveTo(from, naturalX, naturalY, screenWidth, screenHeight, otherParts);
        float fromX = this.point.x;
        float fromY = this.point.y;
        this.moveTo(to, naturalX, naturalY, screenWidth, screenHeight, otherParts);
        this.x = change.mix(fromX, this.point.x, naturalX);
        this.y = change.mix(fromY, this.point.y, naturalY);
    }

    /**
     * Writes the top left corner that the part would have at the place into {@link #point}. The place is a point on the screen, so if a parent gets moved, this calculates where it is for the parent.
     */
    private void moveTo(@Nullable HudChange.Place place, float naturalX, float naturalY, float screenWidth, float screenHeight, @NotNull Function<HudPart, GuiArea> otherParts) {
        this.point.set(naturalX, naturalY);
        if (place == null) return;
        GuiArea target = (place.other() != null) ? otherParts.apply(place.other()) : new GuiArea(0.0F, 0.0F, screenWidth, screenHeight);
        if (target == null) return;
        this.point.set(target.x() + (target.width() * place.otherPoint().horizontal()) + place.x(), target.y() + (target.height() * place.otherPoint().vertical()) + place.y());
        this.inverseParentMatrix.transformPosition(this.point);
        this.point.sub(this.width() * place.ownPoint().horizontal(), this.height() * place.ownPoint().vertical());
    }

    private void keepOnScreen(float weight, @Nullable PartLayout parent, float screenWidth, float screenHeight) {
        float left = this.x;
        float top = this.y;
        float width = this.width();
        float height = this.height();
        if (parent != null) {
            this.point.set(this.x + (width * 0.5F), this.y + (height * 0.5F));
            parent.matrix.transformPosition(this.point);
            width *= Math.abs(parent.totalScaleX);
            height *= Math.abs(parent.totalScaleY);
            left = this.point.x - (width * 0.5F);
            top = this.point.y - (height * 0.5F);
        }
        this.point.set(getCorrection(left, width, screenWidth) * weight, getCorrection(top, height, screenHeight) * weight);
        this.inverseParentMatrix.transformDirection(this.point);
        this.x += this.point.x;
        this.y += this.point.y;
    }

    private static float getCorrection(float start, float size, float screenSize) {
        if (size > screenSize) return 0.0F;
        if (start < 0.0F) return -start;
        return Math.min(0.0F, screenSize - (start + size));
    }

    private void changeLook(@NotNull ActiveChange change) {
        HudChange.Values from = change.from();
        HudChange.Values to = change.to();
        this.rotation += change.mix(from.rotation(), to.rotation(), 0.0F);
        this.verticalTilt += change.mix(from.verticalTilt(), to.verticalTilt(), 0.0F);
        this.horizontalTilt += change.mix(from.horizontalTilt(), to.horizontalTilt(), 0.0F);
        this.opacity *= change.mix(from.opacity(), to.opacity(), 1.0F);
        this.red *= change.mix(channel(from.tint(), 16), channel(to.tint(), 16), 1.0F);
        this.green *= change.mix(channel(from.tint(), 8), channel(to.tint(), 8), 1.0F);
        this.blue *= change.mix(channel(from.tint(), 0), channel(to.tint(), 0), 1.0F);
        // A change that says nothing about it keeps what the ones before it said
        this.hiddenAmount = mixHiddenAmount(change, this.hiddenAmount);
    }

    private static float mixHiddenAmount(@NotNull ActiveChange change, float before) {
        return change.mix(getHiddenAmount(change.from(), before), getHiddenAmount(change.to(), before), before);
    }

    private static float getHiddenAmount(@NotNull HudChange.Values values, float before) {
        return (values.visible() == null) ? before : (values.visible() ? 0.0F : 1.0F);
    }

    /**
     * True if the changes hide a part completely. This doesn't need its place, so it's already known while the HUD gets drawn.
     */
    static boolean isHidden(@NotNull List<ActiveChange> changes) {
        float amount = 0.0F;
        for (ActiveChange change : changes) amount = mixHiddenAmount(change, amount);
        return amount >= 1.0F;
    }

    private static float channel(int color, int shift) {
        return ((color >> shift) & 0xFF) / 255.0F;
    }

    private void finish(@Nullable PartLayout parent) {
        this.opacity = Math.clamp(this.opacity * (1.0F - Math.clamp(this.hiddenAmount, 0.0F, 1.0F)), 0.0F, 1.0F);
        Matrix3x2f own = this.ownMatrix.identity();
        if ((this.rotation != 0.0F) || (this.verticalTilt != 0.0F) || (this.horizontalTilt != 0.0F)) {
            PoseUtils.rotateAndTilt(own, this.x + (this.width() * 0.5F), this.y + (this.height() * 0.5F), this.rotation, this.verticalTilt, this.horizontalTilt);
        }
        own.translate(this.x - (this.original.x() * this.scaleX), this.y - (this.original.y() * this.scaleY)).scale(this.scaleX, this.scaleY);
        this.totalScaleX = this.scaleX;
        this.totalScaleY = this.scaleY;
        this.matrix.set(own);
        if (parent != null) {
            parent.matrix.mul(own, this.matrix);
            this.totalScaleX *= parent.totalScaleX;
            this.totalScaleY *= parent.totalScaleY;
            this.opacity *= parent.opacity;
            this.red *= channel(parent.tint, 16);
            this.green *= channel(parent.tint, 8);
            this.blue *= channel(parent.tint, 0);
        }
        this.tint = (toByte(this.red) << 16) | (toByte(this.green) << 8) | toByte(this.blue);
    }

    private static int toByte(float channel) {
        return Math.clamp(Math.round(channel * 255.0F), 0, 255);
    }

    /**
     * The final area on the screen without the rotation, which always goes around its center.
     */
    @NotNull
    GuiArea getArea() {
        return transformArea(this.matrix, this.original, Math.abs(this.totalScaleX), Math.abs(this.totalScaleY));
    }

    @NotNull
    private static GuiArea transformArea(@NotNull Matrix3x2fc matrix, @NotNull GuiArea area, float scaleX, float scaleY) {
        float centerX = area.x() + (area.width() * 0.5F);
        float centerY = area.y() + (area.height() * 0.5F);
        float width = area.width() * scaleX;
        float height = area.height() * scaleY;
        float x = (matrix.m00() * centerX) + (matrix.m10() * centerY) + matrix.m20();
        float y = (matrix.m01() * centerX) + (matrix.m11() * centerY) + matrix.m21();
        return new GuiArea(x - (width * 0.5F), y - (height * 0.5F), width, height);
    }

    /**
     * True if a point of the screen is in the part, also if it's rotated.
     */
    boolean contains(double pointX, double pointY) {
        if (this.matrix.determinant() == 0.0F) return false;
        this.matrix.invert(this.ownMatrix).transformPosition(this.point.set((float)pointX, (float)pointY));
        GuiArea area = this.original;
        return (this.point.x >= area.x()) && (this.point.x < area.right()) && (this.point.y >= area.y()) && (this.point.y < area.bottom());
    }

}
