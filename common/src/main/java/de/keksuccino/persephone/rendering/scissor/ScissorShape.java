package de.keksuccino.persephone.rendering.scissor;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2fc;
import java.util.Arrays;

/**
 * The area of a scissor in a rotated pose, as a convex polygon. Shapes are immutable. See {@link ScissorShapes} for how they get used.
 *
 * <p>All coordinates are GUI units of the screen and start at the top left. The pose is already part of them, so don't apply it again. Render passes and fragment shaders use pixels that start at the
 * bottom left, so everything has to get converted for them first.</p>
 *
 * <p>Edge {@code i} goes from corner {@code i} to the next one. {@code a * x + b * y + c} is the distance of a point to the edge in GUI units, which is positive on the inner side,
 * so shaders can cut their pixels to the shape with {@link #getEdgeA(int)}, {@link #getEdgeB(int)} and {@link #getEdgeC(int)}.</p>
 */
public final class ScissorShape {

    /** Points this close to an edge still count as inside, so corners exactly on an edge don't get cut off because of rounding. */
    static final float EDGE_TOLERANCE = 1.0E-3F;
    private static final ScissorShape EMPTY = new ScissorShape(new float[0], new float[0]);

    private final float[] cornersX;
    private final float[] cornersY;
    final float[] edgeA;
    final float[] edgeB;
    final float[] edgeC;

    private ScissorShape(float[] cornersX, float[] cornersY) {
        this.cornersX = cornersX;
        this.cornersY = cornersY;
        int size = cornersX.length;
        this.edgeA = new float[size];
        this.edgeB = new float[size];
        this.edgeC = new float[size];
        if (size < 3) return;
        // The sign of the area tells if the corners go clockwise, which decides on which side of the edges the inside is
        double area = 0.0;
        for (int i = 0; i < size; i++) {
            int next = (i + 1) % size;
            area += (double)cornersX[i] * cornersY[next] - (double)cornersX[next] * cornersY[i];
        }
        double winding = (area >= 0.0) ? 1.0 : -1.0;
        for (int i = 0; i < size; i++) {
            int next = (i + 1) % size;
            double edgeX = cornersX[next] - cornersX[i];
            double edgeY = cornersY[next] - cornersY[i];
            double length = Math.sqrt(edgeX * edgeX + edgeY * edgeY);
            if (length <= 0.0) length = 1.0;
            double a = -edgeY * winding / length;
            double b = edgeX * winding / length;
            this.edgeA[i] = (float)a;
            this.edgeB[i] = (float)b;
            this.edgeC[i] = (float)(-(a * cornersX[i] + b * cornersY[i]));
        }
    }

    /**
     * Returns the shape a rectangle has in the given pose.
     */
    @NotNull
    public static ScissorShape ofRectangle(@NotNull Matrix3x2fc pose, float left, float top, float right, float bottom) {
        if ((right <= left) || (bottom <= top)) return EMPTY;
        float[] cornersX = {left, right, right, left};
        float[] cornersY = {top, top, bottom, bottom};
        for (int i = 0; i < 4; i++) {
            float x = cornersX[i];
            float y = cornersY[i];
            cornersX[i] = (pose.m00() * x) + (pose.m10() * y) + pose.m20();
            cornersY[i] = (pose.m01() * x) + (pose.m11() * y) + pose.m21();
        }
        return new ScissorShape(cornersX, cornersY);
    }

    /**
     * Returns the shape with the given corners. They have to form a convex polygon, but it doesn't matter if they go clockwise or not. Fewer than three corners make an empty shape.
     */
    @NotNull
    public static ScissorShape ofConvexPolygon(float @NotNull [] cornersX, float @NotNull [] cornersY) {
        if (cornersX.length != cornersY.length) throw new IllegalArgumentException("Every corner needs an X and a Y coordinate");
        return (cornersX.length < 3) ? EMPTY : new ScissorShape(cornersX.clone(), cornersY.clone());
    }

    @NotNull
    public static ScissorShape ofRectangle(float left, float top, float right, float bottom) {
        if ((right <= left) || (bottom <= top)) return EMPTY;
        return new ScissorShape(new float[]{left, right, right, left}, new float[]{top, top, bottom, bottom});
    }

    /**
     * Returns the part of the screen that both shapes show. NULL is a shape that shows everything.
     */
    @Nullable
    public static ScissorShape intersect(@Nullable ScissorShape first, @Nullable ScissorShape second) {
        if (first == null) return second;
        if (second == null) return first;
        if (first.isEmpty() || second.isEmpty()) return EMPTY;
        // Sutherland-Hodgman: cut the corners of the first shape at every edge of the second one
        float[] xs = first.cornersX;
        float[] ys = first.cornersY;
        int count = xs.length;
        for (int edge = 0; (edge < second.edgeA.length) && (count > 0); edge++) {
            float a = second.edgeA[edge];
            float b = second.edgeB[edge];
            float c = second.edgeC[edge];
            float[] nextXs = new float[count + 1];
            float[] nextYs = new float[count + 1];
            int nextCount = 0;
            for (int i = 0; i < count; i++) {
                int following = (i + 1) % count;
                float distance = a * xs[i] + b * ys[i] + c;
                float followingDistance = a * xs[following] + b * ys[following] + c;
                if (distance >= 0.0F) {
                    nextXs[nextCount] = xs[i];
                    nextYs[nextCount] = ys[i];
                    nextCount++;
                }
                if ((distance >= 0.0F) != (followingDistance >= 0.0F)) {
                    float t = distance / (distance - followingDistance);
                    nextXs[nextCount] = xs[i] + (xs[following] - xs[i]) * t;
                    nextYs[nextCount] = ys[i] + (ys[following] - ys[i]) * t;
                    nextCount++;
                }
            }
            xs = nextXs;
            ys = nextYs;
            count = nextCount;
        }
        if (count < 3) return EMPTY;
        return new ScissorShape(Arrays.copyOf(xs, count), Arrays.copyOf(ys, count));
    }

    /**
     * Returns the shape that this one has in the given pose.
     */
    @NotNull
    public ScissorShape transform(@NotNull Matrix3x2fc pose) {
        int size = this.cornersX.length;
        float[] xs = new float[size];
        float[] ys = new float[size];
        for (int i = 0; i < size; i++) {
            xs[i] = (pose.m00() * this.cornersX[i]) + (pose.m10() * this.cornersY[i]) + pose.m20();
            ys[i] = (pose.m01() * this.cornersX[i]) + (pose.m11() * this.cornersY[i]) + pose.m21();
        }
        return new ScissorShape(xs, ys);
    }

    /**
     * True if the shape shows nothing.
     */
    public boolean isEmpty() {
        return this.cornersX.length < 3;
    }

    /**
     * True if the point is inside of the shape. Points on an edge count as inside. The point has to be a position on the screen in GUI units, like the one of the mouse, and not one in the rotated
     * pose.
     */
    public boolean contains(double x, double y) {
        if (this.isEmpty()) return false;
        for (int i = 0; i < this.edgeA.length; i++) {
            if ((this.edgeA[i] * x + this.edgeB[i] * y + this.edgeC[i]) < -EDGE_TOLERANCE) return false;
        }
        return true;
    }

    /**
     * Also the number of edges.
     */
    public int getCornerCount() {
        return this.cornersX.length;
    }

    /**
     * Where the corner is on the screen, in GUI units.
     */
    public float getCornerX(int index) {
        return this.cornersX[index];
    }

    /**
     * Where the corner is on the screen, in GUI units.
     */
    public float getCornerY(int index) {
        return this.cornersY[index];
    }

    /**
     * The {@code a} of the edge that goes from this corner to the next one. {@code a * x + b * y + c} is the distance of a point on the screen to the edge in GUI units, positive on the inner side.
     */
    public float getEdgeA(int index) {
        return this.edgeA[index];
    }

    /**
     * The {@code b} of the edge that goes from this corner to the next one. {@code a * x + b * y + c} is the distance of a point on the screen to the edge in GUI units, positive on the inner side.
     */
    public float getEdgeB(int index) {
        return this.edgeB[index];
    }

    /**
     * The {@code c} of the edge that goes from this corner to the next one. {@code a * x + b * y + c} is the distance of a point on the screen to the edge in GUI units, positive on the inner side.
     */
    public float getEdgeC(int index) {
        return this.edgeC[index];
    }

    @Override
    public String toString() {
        StringBuilder builder = new StringBuilder("ScissorShape[");
        for (int i = 0; i < this.cornersX.length; i++) {
            if (i > 0) builder.append(", ");
            builder.append('(').append(this.cornersX[i]).append(", ").append(this.cornersY[i]).append(')');
        }
        return builder.append(']').toString();
    }

}
