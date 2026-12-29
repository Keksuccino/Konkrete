package de.keksuccino.persephone.media.subtitle.ass.script;

import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Turns the text of a drawing into its shape. A drawing consists of commands with coordinates: {@code m} moves the pen and starts a new contour, {@code n} moves it without closing the last one, {@code l} draws lines, {@code b} cubic
 * Bézier curves, {@code s} a B-spline, {@code p} makes it longer, and {@code c} closes it. A command stays active for all coordinates after it. Everything else gets skipped.<br><br>
 *
 * All calculations use whole numbers with a unit of 1/64, because broken and very large drawings depend on how they get rounded and when they overflow.
 */
final class DrawingParser {

    private static final int UNITS = 64;
    /** Drawings with larger coordinates don't get drawn at all. */
    private static final int MAX_COORDINATE = (1 << 28) - 1;

    private static final byte MOVE = 0;
    private static final byte MOVE_OPEN = 1;
    private static final byte LINE = 2;
    /** A point of a curve that isn't the last one. */
    private static final byte CONTROL = 3;
    /** The last point of a curve. The three points before it belong to the curve too, whatever they are. */
    private static final byte CURVE = 4;
    /** Like {@link #CURVE} for a piece of a B-spline. Pieces after the first one share all but the last point with the piece before. */
    private static final byte SPLINE = 5;

    private final NumberReader reader;
    private final byte[] data;
    private final int end;

    /** What to do at every point. */
    private byte[] types = new byte[16];
    private int[] pointsX = new int[16];
    private int[] pointsY = new int[16];
    private int count;
    /** How many points there are without the ones that {@code c} adds. */
    private int writtenCount;

    private final Outline outline = new Outline();
    /** The box around all points. */
    private int left = Integer.MAX_VALUE;
    private int top = Integer.MAX_VALUE;
    private int right = Integer.MIN_VALUE;
    private int bottom = Integer.MIN_VALUE;
    private boolean valid = true;

    private DrawingParser(byte[] data, int start, int end) {
        this.reader = new NumberReader(data, start, end);
        this.data = data;
        this.end = end;
    }

    @NotNull
    static AssShape parse(byte @NotNull [] data, int start, int end) {
        DrawingParser parser = new DrawingParser(data, start, end);
        parser.readCommands();
        parser.draw();
        if (!parser.valid) return new AssShape(new Outline(), 0.0, 0.0);
        // Without any point, the box is upside down, and the overflow makes it 1/64 wide and high
        return new AssShape(parser.outline, (double) (parser.right - parser.left) / UNITS, (double) (parser.bottom - parser.top) / UNITS);
    }

    private void readCommands() {
        boolean moved = false;
        // Where the spline starts that could get closed, or -1
        int splineStart = -1;
        while (this.reader.getPosition() < this.end) {
            int command = this.data[this.reader.getPosition()];
            this.reader.setPosition(this.reader.getPosition() + 1);
            // Nothing can start without the pen being somewhere
            if ((this.count == 0) && (command != 'm') && (command != 'n')) continue;
            switch (command) {
                case 'm' -> {
                    moved = true;
                    this.readPoints(MOVE);
                }
                case 'n' -> {
                    boolean first = this.count == 0;
                    this.readPoints(MOVE_OPEN);
                    // Drawings have to start with m
                    if (first && !moved && (this.count > 0)) {
                        this.count = 0;
                        return;
                    }
                }
                case 'l' -> this.readPoints(LINE);
                case 'b' -> this.readCurves();
                case 's' -> {
                    int start = this.count - 1;
                    splineStart = this.readCurve(SPLINE) ? start : -1;
                    if (splineStart >= 0) this.readPoints(SPLINE);
                }
                case 'p' -> {
                    if (this.writtenCount >= 3) this.readPoints(SPLINE);
                }
                case 'c' -> {
                    if (splineStart >= 0) {
                        for (int i = 0; i < 3; i++) this.add(SPLINE, this.pointsX[splineStart + i], this.pointsY[splineStart + i]);
                    }
                    splineStart = -1;
                }
                default -> {
                }
            }
        }
    }

    private void add(byte type, int x, int y) {
        if (this.count == this.types.length) {
            this.types = Arrays.copyOf(this.types, this.count * 2);
            this.pointsX = Arrays.copyOf(this.pointsX, this.count * 2);
            this.pointsY = Arrays.copyOf(this.pointsY, this.count * 2);
        }
        this.types[this.count] = type;
        this.pointsX[this.count] = x;
        this.pointsY[this.count] = y;
        this.count++;
    }

    /**
     * Reads both coordinates of a point and adds it. If there is only one number left, it's lost.
     */
    private boolean readPoint(byte type) {
        if (!this.reader.readDouble()) return false;
        int x = toUnits(this.reader.getValue());
        if (!this.reader.readDouble()) return false;
        this.add(type, x, toUnits(this.reader.getValue()));
        return true;
    }

    private static int toUnits(double value) {
        return (int) (long) Math.rint(value * UNITS);
    }

    private void readPoints(byte type) {
        while (this.readPoint(type)) this.writtenCount++;
    }

    private void readCurves() {
        while (this.readCurve(CURVE)) {
        }
    }

    /**
     * Reads three points. If there are less, they are lost.
     */
    private boolean readCurve(byte type) {
        int start = this.count;
        for (int i = 0; i < 3; i++) {
            if (!this.readPoint((i < 2) ? CONTROL : type)) {
                this.count = start;
                return false;
            }
        }
        this.writtenCount += 3;
        return true;
    }

    private void draw() {
        boolean started = false;
        int penX = 0;
        int penY = 0;
        for (int i = 0; (i < this.count) && this.valid; i++) {
            int x = this.pointsX[i];
            int y = this.pointsY[i];
            this.left = Math.min(this.left, x);
            this.top = Math.min(this.top, y);
            this.right = Math.max(this.right, x);
            this.bottom = Math.max(this.bottom, y);
            switch (this.types[i]) {
                case MOVE -> {
                    penX = x;
                    penY = y;
                    started = false;
                }
                case MOVE_OPEN -> {
                    penX = x;
                    penY = y;
                }
                case LINE -> {
                    if (!started) this.moveTo(penX, penY);
                    this.check(x, y);
                    this.outline.lineTo(toFloat(x), toFloat(y));
                    started = true;
                }
                case CURVE, SPLINE -> {
                    this.drawCurve(i - 3, this.types[i] == SPLINE, started);
                    started = true;
                }
                default -> {
                }
            }
        }
    }

    private void drawCurve(int first, boolean spline, boolean started) {
        int x0 = this.pointsX[first];
        int y0 = this.pointsY[first];
        int x1 = this.pointsX[first + 1];
        int y1 = this.pointsY[first + 1];
        int x2 = this.pointsX[first + 2];
        int y2 = this.pointsY[first + 2];
        int x3 = this.pointsX[first + 3];
        int y3 = this.pointsY[first + 3];
        if (spline) {
            // The points of a B-spline aren't on the curve, so it gets converted to a Bézier curve
            int dx01 = (x1 - x0) / 3;
            int dy01 = (y1 - y0) / 3;
            int dx12 = (x2 - x1) / 3;
            int dy12 = (y2 - y1) / 3;
            int dx23 = (x3 - x2) / 3;
            int dy23 = (y3 - y2) / 3;
            x0 = x1 + ((dx12 - dx01) >> 1);
            y0 = y1 + ((dy12 - dy01) >> 1);
            x3 = x2 + ((dx23 - dx12) >> 1);
            y3 = y2 + ((dy23 - dy12) >> 1);
            x1 += dx12;
            y1 += dy12;
            x2 -= dx12;
            y2 -= dy12;
        }
        if (!started) this.moveTo(x0, y0);
        this.check(x1, y1);
        this.check(x2, y2);
        this.check(x3, y3);
        this.outline.cubicTo(toFloat(x1), toFloat(y1), toFloat(x2), toFloat(y2), toFloat(x3), toFloat(y3));
    }

    private void moveTo(int x, int y) {
        this.check(x, y);
        this.outline.moveTo(toFloat(x), toFloat(y));
    }

    private void check(int x, int y) {
        if ((Math.abs((long) x) > MAX_COORDINATE) || (Math.abs((long) y) > MAX_COORDINATE)) this.valid = false;
    }

    private static float toFloat(int units) {
        return (float) units / UNITS;
    }

}
