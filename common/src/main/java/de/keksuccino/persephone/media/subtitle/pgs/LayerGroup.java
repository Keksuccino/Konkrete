package de.keksuccino.persephone.media.subtitle.pgs;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import de.keksuccino.persephone.media.subtitle.raster.PixelPool;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * Layers that get drawn as one image, because they are so close to each other that their images would overlap. Scaling them together also makes sure that there is no gap between parts that touch each other.
 */
final class LayerGroup {

    /** From the back to the front. */
    final List<Layer> layers = new ArrayList<>(2);
    final FrameGeometry geometry;
    /** The 256 colors of the palette, see {@link PaletteColors}. */
    final int[] colors;
    /** The rectangle around all layers in the frame. */
    int left;
    int top;
    int right;
    int bottom;
    /** The rectangle that the image covers on the canvas. */
    int targetLeft;
    int targetTop;
    int targetRight;
    int targetBottom;
    @Nullable
    SubtitleImage image;
    /** The memory of the image. */
    PixelPool.Buffer buffer;

    private LayerGroup(Layer layer, FrameGeometry geometry, int[] colors) {
        this.layers.add(layer);
        this.geometry = geometry;
        this.colors = colors;
        this.left = layer.x();
        this.top = layer.y();
        this.right = layer.right();
        this.bottom = layer.bottom();
    }

    /**
     * Splits layers into groups. Nothing that is outside of the canvas is in the result.
     */
    @NotNull
    static List<LayerGroup> create(@NotNull List<Layer> layers, int @NotNull [] colors, @NotNull FrameGeometry geometry, @NotNull SubtitleCanvas canvas) {
        // The part of the frame that is on the canvas
        int left = Math.max(0, geometry.x());
        int top = Math.max(0, geometry.y());
        int right = (int) Math.min(canvas.width(), Math.round(geometry.right()));
        int bottom = (int) Math.min(canvas.height(), Math.round(geometry.bottom()));
        List<LayerGroup> groups = new ArrayList<>(layers.size());
        for (Layer layer : layers) {
            LayerGroup group = new LayerGroup(layer, geometry, colors);
            group.updateTarget(left, top, right, bottom);
            // A larger group can touch others that the layer alone didn't touch, so it has to start again
            for (int i = 0; i < groups.size(); i++) {
                LayerGroup other = groups.get(i);
                if (!group.touches(other)) continue;
                group.addBehind(other);
                group.updateTarget(left, top, right, bottom);
                groups.remove(i);
                i = -1;
            }
            if (group.targetLeft < group.targetRight && group.targetTop < group.targetBottom) groups.add(group);
        }
        return groups;
    }

    private void updateTarget(int minLeft, int minTop, int maxRight, int maxBottom) {
        this.targetLeft = Math.max(minLeft, FilterAxis.getTargetStart(this.geometry.x(), this.geometry.scaleX(), this.left));
        this.targetTop = Math.max(minTop, FilterAxis.getTargetStart(this.geometry.y(), this.geometry.scaleY(), this.top));
        this.targetRight = Math.min(maxRight, FilterAxis.getTargetEnd(this.geometry.x(), this.geometry.scaleX(), this.right));
        this.targetBottom = Math.min(maxBottom, FilterAxis.getTargetEnd(this.geometry.y(), this.geometry.scaleY(), this.bottom));
    }

    private boolean touches(LayerGroup other) {
        return this.targetLeft < other.targetRight && other.targetLeft < this.targetRight && this.targetTop < other.targetBottom && other.targetTop < this.targetBottom;
    }

    private void addBehind(LayerGroup other) {
        this.layers.addAll(0, other.layers);
        this.left = Math.min(this.left, other.left);
        this.top = Math.min(this.top, other.top);
        this.right = Math.max(this.right, other.right);
        this.bottom = Math.max(this.bottom, other.bottom);
    }

    int getTargetWidth() {
        return this.targetRight - this.targetLeft;
    }

    int getTargetHeight() {
        return this.targetBottom - this.targetTop;
    }

    /**
     * If the image of the other group shows the same. Only the colors count that the layers really use.
     */
    boolean isSame(@NotNull LayerGroup other) {
        if (!this.geometry.equals(other.geometry) || this.layers.size() != other.layers.size()) return false;
        if (this.targetLeft != other.targetLeft || this.targetTop != other.targetTop || this.targetRight != other.targetRight || this.targetBottom != other.targetBottom) return false;
        for (int i = 0; i < this.layers.size(); i++) {
            Layer layer = this.layers.get(i);
            // The images are the same objects if nothing changed
            if (!layer.equals(other.layers.get(i)) || !layer.image().isSame(this.colors, other.colors)) return false;
        }
        return true;
    }

}
