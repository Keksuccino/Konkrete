package de.keksuccino.persephone.media.subtitle.raster;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * A shape made of closed contours with lines and curves, for glyphs and drawings. Gets reused, so its arrays only grow. The coordinates are pixels, or units of a font before it gets scaled. Y goes down.<br><br>
 *
 * Every contour starts with {@link #moveTo} and ends when the next one starts. All of them count as closed, with a straight line back to the start if it's missing. After adding another outline or
 * transforming this one, call {@link #moveTo} before the next line or curve. Otherwise, the new contour starts at the point of the last call, and that point didn't get transformed.<br><br>
 *
 * The direction of a contour matters where contours overlap, because the nonzero rule decides what is inside: two with the same direction become one shape, and two with opposite directions cut holes
 * into each other. {@link #isClockwise()} tells the direction.<br><br>
 *
 * An outline that comes from {@link OutlineStroker} has several parts, see {@link #startPart()}. Contours only affect each other inside of the same part. What is visible in the end is everything that is inside of at least one of them.
 */
public final class Outline {

    static final byte MOVE = 0;
    static final byte LINE = 1;
    static final byte QUADRATIC = 2;
    static final byte CUBIC = 3;
    static final byte PART = 4;
    /** How many points belong to each command. */
    static final int[] POINTS = {1, 1, 2, 3, 0};

    /** {@link #embolden} doesn't move the tip of angles that are sharper than this. It's the cosine between the directions of both lines. */
    private static final double MIN_BOLD_COSINE = -0.9375;
    /** The smallest depth for {@link #transformPerspective}. */
    private static final double MIN_DEPTH = 0.1;

    byte[] commands = new byte[32];
    int commandCount;
    /** X and Y of all points of all commands, one after another. */
    float[] coordinates = new float[128];
    int coordinateCount;
    private float startX;
    private float startY;
    private boolean contourOpen;

    /**
     * Removes everything, but keeps the memory.
     */
    public void clear() {
        this.commandCount = 0;
        this.coordinateCount = 0;
        this.startX = 0.0F;
        this.startY = 0.0F;
        this.contourOpen = false;
    }

    /**
     * If there is nothing that could get drawn. A contour without any line or curve doesn't count, but a line without a length does, because it has a border.
     */
    public boolean isEmpty() {
        for (int i = 0; i < this.commandCount; i++) {
            if ((this.commands[i] != MOVE) && (this.commands[i] != PART)) return false;
        }
        return true;
    }

    /**
     * Ends the contour and starts a new one.
     */
    public void moveTo(float x, float y) {
        // Contours without any line or curve don't get stored
        if ((this.commandCount > 0) && (this.commands[this.commandCount - 1] == MOVE)) {
            this.commandCount--;
            this.coordinateCount -= 2;
        }
        int target = this.append(MOVE, 2);
        this.coordinates[target] = x;
        this.coordinates[target + 1] = y;
        this.startX = x;
        this.startY = y;
        this.contourOpen = true;
    }

    public void lineTo(float x, float y) {
        this.openContour();
        int target = this.append(LINE, 2);
        this.coordinates[target] = x;
        this.coordinates[target + 1] = y;
    }

    /**
     * Adds a quadratic Bézier curve.
     *
     * @param controlX The control point. The curve ends at the other one.
     */
    public void quadTo(float controlX, float controlY, float x, float y) {
        this.openContour();
        int target = this.append(QUADRATIC, 4);
        this.coordinates[target] = controlX;
        this.coordinates[target + 1] = controlY;
        this.coordinates[target + 2] = x;
        this.coordinates[target + 3] = y;
    }

    /**
     * Adds a cubic Bézier curve.
     *
     * @param controlX1 The first control point. The curve ends at the last one.
     */
    public void cubicTo(float controlX1, float controlY1, float controlX2, float controlY2, float x, float y) {
        this.openContour();
        int target = this.append(CUBIC, 6);
        this.coordinates[target] = controlX1;
        this.coordinates[target + 1] = controlY1;
        this.coordinates[target + 2] = controlX2;
        this.coordinates[target + 3] = controlY2;
        this.coordinates[target + 4] = x;
        this.coordinates[target + 5] = y;
    }

    /**
     * Ends the contour. Lines and curves that follow without {@link #moveTo} belong to a new contour that starts at the same point. Not needed when a new contour or nothing follows.
     */
    public void close() {
        this.contourOpen = false;
    }

    /**
     * Ends the contour and starts a new part. What gets added from here on doesn't cut holes into the parts before, and isn't cut by them.
     */
    void startPart() {
        this.append(PART, 0);
        this.contourOpen = false;
    }

    /**
     * Adds a rectangle as a contour of its own. It goes clockwise on the screen, or counterclockwise if top and bottom are swapped. If it overlaps with other contours, it needs the same direction as
     * them, see {@link #isClockwise()}. Otherwise, both cut holes into each other.
     */
    public void addRectangle(float left, float top, float right, float bottom) {
        this.moveTo(left, top);
        this.lineTo(right, top);
        this.lineTo(right, bottom);
        this.lineTo(left, bottom);
        this.close();
    }

    /**
     * Adds a copy of another outline.
     */
    public void add(@NotNull Outline other) {
        this.add(other, 1.0, 0.0, 0.0, 0.0, 1.0, 0.0);
    }

    /**
     * Adds a transformed copy of another outline. Its contours belong to the current part, until it has parts of its own. A point gets moved to {@code (xx * x + xy * y + dx, yx * x + yy * y + dy)}.
     */
    public void add(@NotNull Outline other, double xx, double xy, double dx, double yx, double yy, double dy) {
        int count = other.coordinateCount;
        int target = this.reserve(other.commandCount, count);
        System.arraycopy(other.commands, 0, this.commands, this.commandCount, other.commandCount);
        System.arraycopy(other.coordinates, 0, this.coordinates, target, count);
        this.commandCount += other.commandCount;
        this.coordinateCount += count;
        transform(this.coordinates, target, this.coordinateCount, xx, xy, dx, yx, yy, dy);
        this.contourOpen = false;
    }

    /**
     * Moves all points to {@code (xx * x + xy * y + dx, yx * x + yy * y + dy)}.
     */
    public void transform(double xx, double xy, double dx, double yx, double yy, double dy) {
        transform(this.coordinates, 0, this.coordinateCount, xx, xy, dx, yx, yy, dy);
        this.contourOpen = false;
    }

    private static void transform(float[] coordinates, int start, int end, double xx, double xy, double dx, double yx, double yy, double dy) {
        for (int i = start; i < end; i += 2) {
            double x = coordinates[i];
            double y = coordinates[i + 1];
            coordinates[i] = (float) ((xx * x) + (xy * y) + dx);
            coordinates[i + 1] = (float) ((yx * x) + (yy * y) + dy);
        }
    }

    /**
     * Applies a 3x3 matrix, row by row in the array, and divides X and Y by the third value, which is the depth. Depths below 0.1 count as 0.1, so nothing gets infinitely large. The control points of the curves get
     * moved like all others. That's not exact, but close enough when a curve is small compared to its distance.
     */
    public void transformPerspective(double @NotNull [] matrix) {
        for (int i = 0; i < this.coordinateCount; i += 2) {
            double x = this.coordinates[i];
            double y = this.coordinates[i + 1];
            double scale = 1.0 / Math.max(MIN_DEPTH, (matrix[6] * x) + (matrix[7] * y) + matrix[8]);
            this.coordinates[i] = (float) (((matrix[0] * x) + (matrix[1] * y) + matrix[2]) * scale);
            this.coordinates[i + 1] = (float) (((matrix[3] * x) + (matrix[4] * y) + matrix[5]) * scale);
        }
        this.contourOpen = false;
    }

    /**
     * Rounds all coordinates to whole numbers.
     */
    public void round() {
        for (int i = 0; i < this.coordinateCount; i++) this.coordinates[i] = (float) Math.rint(this.coordinates[i]);
        this.contourOpen = false;
    }

    /**
     * Finds the box around all points. The control points of curves count too, so it can be larger than the visible shape, but never smaller.
     *
     * @param bounds Gets left, top, right and bottom. All of them are 0 if the outline is empty.
     * @return False if the outline is empty.
     */
    public boolean getBounds(float @NotNull [] bounds) {
        int end = this.getPointCount() * 2;
        if (end == 0) {
            Arrays.fill(bounds, 0, 4, 0.0F);
            return false;
        }
        float left = Float.POSITIVE_INFINITY;
        float top = Float.POSITIVE_INFINITY;
        float right = Float.NEGATIVE_INFINITY;
        float bottom = Float.NEGATIVE_INFINITY;
        for (int i = 0; i < end; i += 2) {
            float x = this.coordinates[i];
            float y = this.coordinates[i + 1];
            left = Math.min(left, x);
            right = Math.max(right, x);
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
        }
        bounds[0] = left;
        bounds[1] = top;
        bounds[2] = right;
        bounds[3] = bottom;
        return true;
    }

    /**
     * If the contours around the outside go clockwise on the screen, like in TrueType fonts. The ones of PostScript fonts go the other way around. Holes always have the opposite direction. True if there is no area.
     */
    public boolean isClockwise() {
        double area = 0.0;
        int point = 0;
        for (int i = 0; i < this.commandCount; i++) {
            if (this.commands[i] != MOVE) continue;
            int end = this.getContourEnd(i, point);
            int last = end - 1;
            for (int next = point; next < end; next++) {
                area += ((double) this.getX(last) * this.getY(next)) - ((double) this.getX(next) * this.getY(last));
                last = next;
            }
            point = end;
        }
        return area >= 0.0;
    }

    /**
     * Makes the shape thicker, for fonts that have no bold version. All of its edges move outwards by half of the strength. Only the tips of very sharp angles stay where they are, because they would
     * move too far. The new coordinates are whole numbers, so this needs an outline in small units, like 1/64 pixels.
     *
     * @param strength How much wider and higher the shape gets, in steps of 2. Anything below 2 only rounds the coordinates. The shape grows to the right and to the top, so its left and bottom edges
     * stay where they are.
     */
    public void embolden(float strength) {
        double half = Math.floor(strength * 0.5);
        double outwards = this.isClockwise() ? half : -half;
        int point = 0;
        for (int i = 0; i < this.commandCount; i++) {
            if (this.commands[i] != MOVE) continue;
            int end = this.getContourEnd(i, point);
            this.emboldenContour(point, end, outwards);
            point = end;
        }
        this.transform(1.0, 0.0, half, 0.0, 1.0, -half);
    }

    /**
     * @param outwards How far the points move, positive for clockwise contours.
     */
    private void emboldenContour(int start, int end, double outwards) {
        int count = end - start;
        // Points at the same place move together, so the first step has to be one with a length
        int first = start;
        while ((first < end) && this.isSamePoint(first, (first > start) ? (first - 1) : (end - 1))) first++;
        if (first == end) return;
        float firstX = this.getX(first);
        float firstY = this.getY(first);
        double inX = firstX - this.getX((first > start) ? (first - 1) : (end - 1));
        double inY = firstY - this.getY((first > start) ? (first - 1) : (end - 1));
        double inLength = Math.sqrt((inX * inX) + (inY * inY));
        for (int done = 0; done < count;) {
            int point = start + ((first - start + done) % count);
            float x = this.getX(point);
            float y = this.getY(point);
            int same = 1;
            while (((done + same) < count) && this.isSamePoint(start + ((first - start + done + same) % count), point)) same++;
            boolean last = (done + same) == count;
            int next = start + ((first - start + done + same) % count);
            double outX = (last ? firstX : this.getX(next)) - x;
            double outY = (last ? firstY : this.getY(next)) - y;
            double outLength = Math.sqrt((outX * outX) + (outY * outY));
            double cosine = ((inX * outX) + (inY * outY)) / (inLength * outLength);
            // Sharp tips would move too far, so they stay
            if (cosine > MIN_BOLD_COSINE) {
                double sine = ((inX * outY) - (inY * outX)) / (inLength * outLength);
                double shortest = Math.min(inLength, outLength);
                // At inner corners, a point must not go behind the end of the next line
                double inner = -outwards * sine;
                double distance = (inner <= (shortest * (1.0 + cosine))) ? (outwards / (1.0 + cosine)) : (-shortest / sine);
                double offsetX = ((inY / inLength) + (outY / outLength)) * distance;
                double offsetY = -((inX / inLength) + (outX / outLength)) * distance;
                for (int i = 0; i < same; i++) {
                    int target = (start + ((first - start + done + i) % count)) * 2;
                    this.coordinates[target] = (float) Math.rint(x + offsetX);
                    this.coordinates[target + 1] = (float) Math.rint(y + offsetY);
                }
            }
            inX = outX;
            inY = outY;
            inLength = outLength;
            done += same;
        }
    }

    private boolean isSamePoint(int a, int b) {
        return (this.getX(a) == this.getX(b)) && (this.getY(a) == this.getY(b));
    }

    /**
     * @param command The {@link #MOVE} of the contour.
     * @param point Its first point.
     * @return The first point after it.
     */
    private int getContourEnd(int command, int point) {
        do {
            point += POINTS[this.commands[command++]];
        } while ((command < this.commandCount) && (this.commands[command] != MOVE));
        return point;
    }

    /**
     * How many points {@link #getX(int)} and {@link #getY(int)} know. That's all of them, also the control points of curves.
     */
    public int getPointCount() {
        boolean unused = (this.commandCount > 0) && (this.commands[this.commandCount - 1] == MOVE);
        return (this.coordinateCount / 2) - (unused ? 1 : 0);
    }

    public float getX(int point) {
        return this.coordinates[point * 2];
    }

    public float getY(int point) {
        return this.coordinates[(point * 2) + 1];
    }

    /**
     * How many bytes of memory the arrays need, for caches.
     */
    public int getMemorySize() {
        return this.commands.length + (this.coordinates.length * Float.BYTES);
    }

    private void openContour() {
        if (!this.contourOpen) this.moveTo(this.startX, this.startY);
    }

    /**
     * @return Where the coordinates of the command belong.
     */
    private int append(byte command, int coordinates) {
        int target = this.reserve(1, coordinates);
        this.commands[this.commandCount++] = command;
        this.coordinateCount += coordinates;
        return target;
    }

    private int reserve(int commands, int coordinates) {
        if ((this.commandCount + commands) > this.commands.length) this.commands = Arrays.copyOf(this.commands, Math.max(this.commandCount + commands, this.commands.length * 2));
        if ((this.coordinateCount + coordinates) > this.coordinates.length) this.coordinates = Arrays.copyOf(this.coordinates, Math.max(this.coordinateCount + coordinates, this.coordinates.length * 2));
        return this.coordinateCount;
    }

}
