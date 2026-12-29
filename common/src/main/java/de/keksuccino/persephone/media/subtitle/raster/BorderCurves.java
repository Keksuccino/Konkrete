package de.keksuccino.persephone.media.subtitle.raster;

import org.jetbrains.annotations.NotNull;

/**
 * Finds curves that run beside a curve with the distance of the border. That's not possible exactly, so a curve gets split until the error is small enough.<br><br>
 *
 * The offset from the source to its border, measured in the space where the border has a radius of 1, is a curve too. It should have a length of 1 everywhere (radial error) and a right angle to the
 * direction of the source (angular error). The square of its length, and its products with the direction of the source, are curves again. A curve never leaves the area between its control points, so
 * a few of these points are enough to estimate both errors, without going along the curve.<br><br>
 *
 * At the inside of a bend that is tighter than the radius, the border would go backwards. These parts get replaced by lines that stay inside of the shape.
 */
final class BorderCurves {

    /** Every step cuts the length of the curve in half, so nothing needs more than that. */
    private static final int MAX_LEVEL = 40;
    /** How many numbers each level of the recursion needs for the two halves of its curve. */
    private static final int LEVEL_SIZE = 36;
    /** Where the direction vectors and the normals of the halves start. In front of them are up to 7 points. */
    private static final int DIRECTIONS = 14;
    private static final int NORMALS = 24;

    /**
     * The first of the flags that tell what {@link #fitCubic} found out about the border at the inside of a bend. This one means that the piece between both control points of the border goes
     * forwards, measured along the sum of the directions at the start and the end.
     */
    private static final int CROSSING = 1;
    /** The piece from the start of the border to its first control point goes backwards, compared with the source. */
    private static final int BACKWARDS_AT_START = 2;
    /** The piece from the second control point of the border to its end goes backwards, compared with the source. */
    private static final int BACKWARDS_AT_END = 4;
    /** The second control point of the border is behind its start, seen in the direction that the source has at the start. */
    private static final int CLIPPED_AT_START = 8;
    /** The first control point of the border is already ahead of its end, seen in the direction that the source has at the end. */
    private static final int CLIPPED_AT_END = 16;

    /**
     * All levels one after another. A level has points (X and Y), directions (X and Y), which are the differences of the points after turning them by 90 degrees and dividing them by the radius, and normals (X, Y and the length that the
     * direction had). A curve is just three positions in this array.
     */
    private final double[] work = new double[(MAX_LEVEL + 2) * LEVEL_SIZE];
    private double maxQuadraticError;
    private double maxCubicError;
    private double maxAngle;
    private double minLength;
    /** The offsets of the control points that a fit found. */
    private double offsetX1;
    private double offsetY1;
    private double offsetX2;
    private double offsetY2;

    /**
     * @param error The tolerance relative to the larger radius.
     */
    void setError(double error) {
        this.maxQuadraticError = 8.0 * (1.0 + error) * (1.0 + error);
        this.maxCubicError = 390.0 * error * error;
        this.maxAngle = Math.sqrt(2.0 * error);
        this.minLength = error / 4.0;
    }

    /**
     * Sets a point of the next curve.
     */
    void setPoint(int index, double x, double y) {
        this.work[index * 2] = x;
        this.work[(index * 2) + 1] = y;
    }

    /**
     * Sets the direction from a point of the next curve to the one after it. It has to be turned by 90 degrees and divided by the radius before, so it points to the left side like the normals:
     * {@code (y / radiusY, -x / radiusX)} for a difference of {@code (x, y)}.
     *
     * @param index The one of the first of both points. If they are at the same place at the start or the end of the curve, use the next point that isn't, because the normal needs a direction.
     */
    void setDirection(int index, double x, double y) {
        this.work[DIRECTIONS + (index * 2)] = x;
        this.work[DIRECTIONS + (index * 2) + 1] = y;
    }

    void addQuadratic(@NotNull BorderSide side) {
        this.normalize(DIRECTIONS, NORMALS);
        this.normalize(DIRECTIONS + 2, NORMALS + 3);
        boolean first = side.isContourEmpty();
        side.startSegment(this.work[0], this.work[1], this.work[NORMALS], this.work[NORMALS + 1]);
        this.splitQuadratic(side, 0, DIRECTIONS, NORMALS, 1, first);
    }

    void addCubic(@NotNull BorderSide side) {
        this.normalize(DIRECTIONS, NORMALS);
        this.normalize(DIRECTIONS + 4, NORMALS + 3);
        boolean first = side.isContourEmpty();
        side.startSegment(this.work[0], this.work[1], this.work[NORMALS], this.work[NORMALS + 1]);
        this.splitCubic(side, 0, DIRECTIONS, NORMALS, 1, first);
    }

    /**
     * Turns a direction into a normal.
     *
     * @return The length of the direction. If it's too short, the normal isn't usable.
     */
    private double normalize(int direction, int normal) {
        double x = this.work[direction];
        double y = this.work[direction + 1];
        double length = Math.sqrt((x * x) + (y * y));
        this.work[normal] = x / length;
        this.work[normal + 1] = y / length;
        this.work[normal + 2] = length;
        return length;
    }

    private void copyNormal(int source, int target, double lengthFactor) {
        this.work[target] = this.work[source];
        this.work[target + 1] = this.work[source + 1];
        this.work[target + 2] = this.work[source + 2] * lengthFactor;
    }

    /**
     * Writes the center between two pairs of numbers.
     */
    private void average(int a, int b, int target) {
        this.work[target] = (this.work[a] + this.work[b]) * 0.5;
        this.work[target + 1] = (this.work[a + 1] + this.work[b + 1]) * 0.5;
    }

    private void half(int source, int target) {
        this.work[target] = this.work[source] * 0.5;
        this.work[target + 1] = this.work[source + 1] * 0.5;
    }

    private void copyPoint(int source, int target) {
        this.work[target] = this.work[source];
        this.work[target + 1] = this.work[source + 1];
    }

    private double dot(int a, int b) {
        return (this.work[a] * this.work[b]) + (this.work[a + 1] * this.work[b + 1]);
    }

    private double cross(int a, int b) {
        return (this.work[a] * this.work[b + 1]) - (this.work[a + 1] * this.work[b]);
    }

    /**
     * @param points Where the curve is in {@link #work}, with its directions and its two normals.
     * @param level Where its halves can be stored.
     * @param first If the curve is the start of the contour.
     */
    private void splitQuadratic(BorderSide side, int points, int directions, int normals, int level, boolean first) {
        double[] work = this.work;
        int end = normals + 3;
        double cosine = this.dot(normals, end);
        double sine = this.cross(normals, end);
        double startLength = work[normals + 2];
        double endLength = work[end + 2];
        boolean fits = true;
        if (side.isInside(sine)) {
            double turn = Math.abs(sine);
            // How far the curve gets in the direction of its end, and in the one of its start. Divided by the turn, that's the distance from the start (or the end) to the point where the normals of both ends cross.
            double startReserve = (startLength * cosine) + endLength;
            double endReserve = (endLength * cosine) + startLength;
            // How far each end is away from the tangent of the other one
            double startDepth = startLength * turn;
            double endDepth = endLength * turn;
            if ((startReserve < turn) && (endReserve < turn)) {
                // The normals cross before they reach the border. Half of the squared distance between both ends is smaller than the depth of an end if the circle with the radius of the border around that end covers the border of the other one.
                double chord = ((startReserve * endLength) + (endReserve * startLength)) * 0.5;
                if ((chord < startDepth) && (chord < endDepth)) {
                    this.replaceWithLines(side, points, points + 4, normals, end, startReserve, endReserve, turn, first);
                    return;
                }
                fits = false;
            } else if (((cosine + startDepth) < 1.0) && ((cosine + endDepth) < 1.0)) {
                // Each end of the border is on the wrong side of the tangent of the other one, so it goes backwards somewhere between them
                fits = false;
            }
        }
        if (fits && this.fitQuadratic(cosine, sine, normals)) {
            side.continueWith(Outline.QUADRATIC, work[points], work[points + 1]);
            side.setControl(work[points + 2], work[points + 3], this.offsetX1, this.offsetY1);
            side.endSegment(work[end], work[end + 1]);
            return;
        }

        int next = level * LEVEL_SIZE;
        int nextDirections = next + DIRECTIONS;
        int nextNormals = next + NORMALS;
        this.copyPoint(points, next);
        this.average(points, points + 2, next + 2);
        this.average(points + 2, points + 4, next + 6);
        this.average(next + 2, next + 6, next + 4);
        this.copyPoint(points + 4, next + 8);
        this.half(directions, nextDirections);
        this.half(directions + 2, nextDirections + 4);
        this.average(nextDirections, nextDirections + 4, nextDirections + 2);
        if (!(this.normalize(nextDirections + 2, nextNormals + 3) >= this.minLength) || (level == MAX_LEVEL)) {
            // The curve turns around in its center
            side.continueWith(Outline.LINE, work[points], work[points + 1]);
            side.startSegment(work[next + 4], work[next + 5], work[end], work[end + 1]);
            side.continueWith(Outline.LINE, work[next + 4], work[next + 5]);
            side.endSegment(work[end], work[end + 1]);
            return;
        }
        this.copyNormal(normals, nextNormals, 0.5);
        this.copyNormal(end, nextNormals + 6, 0.5);
        this.splitQuadratic(side, next, nextDirections, nextNormals, level + 1, first);
        this.splitQuadratic(side, next + 4, nextDirections + 2, nextNormals + 3, level + 1, false);
    }

    /**
     * Leaves out a curve that is completely inside of the border.
     */
    private void replaceWithLines(BorderSide side, int start, int end, int startNormal, int endNormal, double startReserve, double endReserve, double turn, boolean first) {
        double[] work = this.work;
        side.skip(work[start], work[start + 1], first);
        if ((startReserve < 0.0) || (endReserve < 0.0)) {
            side.startPiece(Outline.LINE, work[start], work[start + 1], 0.0, 0.0);
            side.startPiece(Outline.LINE, work[end], work[end + 1], 0.0, 0.0);
        } else {
            // Where the lines across to both ends meet
            double factor = startReserve / turn;
            side.startPiece(Outline.LINE, work[start], work[start + 1], work[startNormal] * factor, work[startNormal + 1] * factor);
        }
        side.endSegment(work[endNormal], work[endNormal + 1]);
    }

    /**
     * Finds the control point for a quadratic curve beside a quadratic curve.
     *
     * @return False if the error is too large.
     */
    private boolean fitQuadratic(double cosine, double sine, int normals) {
        double[] work = this.work;
        // The radial error is the largest at the center of the curve, where the square of the length is (3 + cosine)^2 / (8 * (1 + cosine))
        if (!(((3.0 + cosine) * (3.0 + cosine)) < (this.maxQuadraticError * (1.0 + cosine)))) return false;
        double factor = 1.0 / (1.0 + cosine);
        double startLength = work[normals + 2];
        double endLength = work[normals + 5];
        // The angular error at the two inner control points of the product. At the outer ones, the angle is always exact.
        double startDot = (2.0 * startLength) + (endLength * cosine);
        double startCross = ((2.0 * startLength * factor) - endLength) * sine;
        double endDot = (2.0 * endLength) + (startLength * cosine);
        double endCross = ((2.0 * endLength * factor) - startLength) * sine;
        if (!((Math.abs(startCross) < (this.maxAngle * startDot)) && (Math.abs(endCross) < (this.maxAngle * endDot)))) return false;
        this.offsetX1 = (work[normals] + work[normals + 3]) * factor;
        this.offsetY1 = (work[normals + 1] + work[normals + 4]) * factor;
        return true;
    }

    /**
     * The same as {@link #splitQuadratic}, but a cubic curve can also have an inflection point or a loop, so there are more special cases.
     */
    private void splitCubic(BorderSide side, int points, int directions, int normals, int level, boolean first) {
        double[] work = this.work;
        int end = normals + 3;
        double cosine = this.dot(normals, end);
        double sine = this.cross(normals, end);
        double startLength = work[normals + 2];
        double endLength = work[end + 2];
        int middle = directions + 2;
        // The piece between both control points, seen from the start and from the end: how far it goes forwards, and how far to the side
        double startDot = this.dot(normals, middle);
        double endDot = this.dot(end, middle);
        double startCross = this.cross(normals, middle);
        double endCross = this.cross(end, middle);
        boolean inside = side.isInside(sine);
        boolean fits = (startDot + endDot) > 0.0;
        int required = 0;
        int expected = 0;
        if (fits && inside) {
            // The same numbers as for quadratic curves, but with the piece between both control points. The direction turns the curve so that it always bends to the same side.
            double direction = (sine < 0.0) ? -1.0 : 1.0;
            double turn = Math.abs(sine);
            double startReserve = (startLength * cosine) + endLength + endDot;
            double endReserve = (endLength * cosine) + startLength + startDot;
            double startDepth = ((startLength * sine) - endCross) * direction;
            double endDepth = ((endLength * sine) + startCross) * direction;
            if ((startReserve < turn) && (endReserve < turn)) {
                double chord = (((startReserve + endDot) * endLength) + ((endReserve + startDot) * startLength) + this.dot(middle, middle)) * 0.5;
                if ((chord < startDepth) && (chord < endDepth) && isInsideCircle(chord, startReserve, endReserve, startDepth, endDepth, startLength, endLength)) {
                    this.replaceWithLines(side, points, points + 6, normals, end, startReserve, endReserve, turn, first);
                    return;
                }
                fits = false;
            } else {
                // The border can only be one curve if its shape is the expected one. What that is depends on where the source bends to at both ends. If these are different sides, it has an inflection point.
                boolean startBendsBack = (startCross * direction) < 0.0;
                boolean endBendsBack = (endCross * direction) < 0.0;
                boolean inflection = startBendsBack != endBendsBack;
                boolean checkCrossing = inflection;
                boolean crossing = !endBendsBack;
                int problems = inflection ? 0 : 1;
                if ((cosine + startDepth) < 1.0) {
                    problems++;
                    if (inflection) {
                        required |= BACKWARDS_AT_START | ((cosine < 0.0) ? CLIPPED_AT_START : 0);
                        expected |= (startReserve > turn) ? CLIPPED_AT_START : BACKWARDS_AT_START;
                    }
                } else {
                    checkCrossing = !checkCrossing;
                    crossing = !crossing;
                    if (!inflection) required |= BACKWARDS_AT_START | ((cosine > 0.0) ? CLIPPED_AT_START : 0);
                }
                if ((cosine + endDepth) < 1.0) {
                    problems++;
                    if (inflection) {
                        required |= BACKWARDS_AT_END | ((cosine < 0.0) ? CLIPPED_AT_END : 0);
                        expected |= (endReserve > turn) ? CLIPPED_AT_END : BACKWARDS_AT_END;
                    }
                } else {
                    checkCrossing = !checkCrossing;
                    if (!inflection) required |= BACKWARDS_AT_END | ((cosine > 0.0) ? CLIPPED_AT_END : 0);
                }
                if (checkCrossing) required |= CROSSING;
                if (crossing) expected |= CROSSING;
                if (problems > 2) fits = false;
            }
        }
        if (fits && this.fitCubic(cosine, sine, startDot, endDot, startCross, endCross, normals, required, expected)) {
            side.continueWith(Outline.CUBIC, work[points], work[points + 1]);
            side.setControl(work[points + 2], work[points + 3], this.offsetX1, this.offsetY1);
            side.setSecondControl(work[points + 4], work[points + 5], this.offsetX2, this.offsetY2);
            side.endSegment(work[end], work[end + 1]);
            return;
        }

        int next = level * LEVEL_SIZE;
        int nextDirections = next + DIRECTIONS;
        int nextNormals = next + NORMALS;
        this.splitPoints(points, next);
        this.half(directions, nextDirections);
        this.half(directions + 4, nextDirections + 8);
        // The center gets stored where the second half needs something else later
        this.half(middle, nextDirections + 4);
        this.average(nextDirections, nextDirections + 4, nextDirections + 2);
        this.average(nextDirections + 4, nextDirections + 8, nextDirections + 6);
        this.average(nextDirections + 2, nextDirections + 6, nextDirections + 4);
        this.copyNormal(normals, nextNormals, 0.5);
        if (!(this.normalize(nextDirections + 4, nextNormals + 3) >= this.minLength) || (level == MAX_LEVEL)) {
            this.splitAtCusp(side, next, normals, level, first);
            return;
        }
        this.copyNormal(end, nextNormals + 6, 0.5);
        this.splitCubic(side, next, nextDirections, nextNormals, level + 1, first);
        this.splitCubic(side, next + 6, nextDirections + 4, nextNormals + 3, level + 1, false);
    }

    /**
     * Checks that a curve doesn't come out of the circle around its two ends that the border would have.
     */
    private static boolean isInsideCircle(double chord, double startReserve, double endReserve, double startDepth, double endDepth, double startLength, double endLength) {
        double height = Math.sqrt(chord / (2.0 - chord));
        double limit = height * (4.0 / 3.0) * chord;
        return ((((startReserve * height) + startDepth) * endLength) > limit) && ((((endReserve * height) + endDepth) * startLength) > limit);
    }

    /**
     * Writes the 7 points of both halves of a cubic curve.
     */
    private void splitPoints(int points, int next) {
        this.copyPoint(points, next);
        this.average(points, points + 2, next + 2);
        this.average(points + 2, points + 4, next + 6);
        this.average(points + 4, points + 6, next + 10);
        this.average(next + 2, next + 6, next + 4);
        this.average(next + 6, next + 10, next + 8);
        this.average(next + 4, next + 8, next + 6);
        this.copyPoint(points + 6, next + 12);
    }

    /**
     * Continues with the halves of a curve that has nearly no speed in its center, so it can have any direction there. Each half gets the direction next to the center instead.
     */
    private void splitAtCusp(BorderSide side, int next, int normals, int level, boolean first) {
        double[] work = this.work;
        int directions = next + DIRECTIONS;
        int nextNormals = next + NORMALS;
        int center = directions + 4;
        for (int i = 0; i < 2; i++) {
            work[directions + 2 + i] += work[center + i];
            work[directions + 6 + i] += work[center + i];
            work[center + i] = 0.0;
        }
        boolean startUsable = (this.normalize(directions + 2, nextNormals + 3) >= this.minLength) && (level < MAX_LEVEL);
        boolean endUsable = (this.normalize(directions + 6, nextNormals + 6) >= this.minLength) && (level < MAX_LEVEL);
        if (!startUsable) this.copyNormal(normals, nextNormals + 3, 1.0);
        if (!endUsable) this.copyNormal(normals + 3, nextNormals + 6, 1.0);
        this.copyNormal(normals + 3, nextNormals + 9, 0.5);
        if (startUsable) {
            this.splitCubic(side, next, directions, nextNormals, level + 1, first);
        } else {
            side.continueWith(Outline.LINE, work[next], work[next + 1]);
        }
        side.startSegment(work[next + 4], work[next + 5], work[nextNormals + 6], work[nextNormals + 7]);
        if (endUsable) {
            this.splitCubic(side, next + 6, directions + 4, nextNormals + 6, level + 1, false);
        } else {
            side.continueWith(Outline.LINE, work[next + 6], work[next + 7]);
        }
    }

    /**
     * Finds the control points for a cubic curve beside a cubic curve. Both start and end with the same directions, so there is only one unknown number for each control point. They come from the best solution for the radial error.
     *
     * @param required Which of the flags, like {@link #BACKWARDS_AT_START}, have to be checked. They only matter at the inside of a bend.
     * @param expected Which of them have to be set. All others that get checked must not be.
     * @return False if the error is too large, or the border has another shape than expected. Then the curve has to be split.
     */
    private boolean fitCubic(double cosine, double sine, double startDot, double endDot, double startCross, double endCross, int normals, int required, int expected) {
        double tangent = (startCross + endCross) / (startDot + endDot);
        double c1 = 1.0 + cosine;
        double ss = sine * sine;
        double ts = tangent * sine;
        double tt = tangent * tangent;
        double ttc = tt * c1;
        double ttcc = ttc * c1;
        // The radial error is a polynomial, and these are its coefficients at three places of the curve. The first one has less weight.
        double weight = 0.4;
        double a0 = weight * ((10.0 * (cosine - 1.0)) + (9.0 * tt * cosine));
        double a1 = (2.0 * (cosine - 1.0)) + (3.0 * tt) + (2.0 * ts);
        double a2 = (2.0 * (cosine - 1.0)) + (3.0 * tt) - (2.0 * ts);
        double b0 = weight * 18.0 * (ss - (ttc * cosine));
        double b1 = (2.0 * ss) - (6.0 * ttc) - (2.0 * ts * (cosine + 4.0));
        double b2 = (2.0 * ss) - (6.0 * ttc) + (2.0 * ts * (cosine + 4.0));
        double c0 = weight * 9.0 * (ttcc - ss) * cosine;
        double c2 = (3.0 * ss) + (3.0 * ttcc) + (6.0 * ts * c1);
        double c3 = (3.0 * ss) + (3.0 * ttcc) - (6.0 * ts * c1);
        // One step of the method of least squares, starting with the solution for a circle
        double halfCosine = Math.sqrt(c1 / 2.0);
        double inverse = 1.5 * halfCosine * (halfCosine + 1.0);
        double u0 = (2.0 * c0) + (b0 * inverse);
        double u1 = (2.0 * c2) + (b1 * inverse);
        double u2 = (2.0 * c3) + (b2 * inverse);
        double v0 = c0 - (a0 * inverse * inverse);
        double v1 = c2 - (a1 * inverse * inverse);
        double v2 = c3 - (a2 * inverse * inverse);
        double solution = ((u0 * v0) + (u1 * v1) + (u2 * v2)) / ((((u0 * u0) + (u1 * u1) + (u2 * u2)) * inverse) + 1.0E-9);
        double error0 = a0 + (solution * (b0 + (solution * c0)));
        double error1 = a1 + (solution * (b1 + (solution * c2)));
        double error2 = a2 + (solution * (b2 + (solution * c3)));
        if (!(((error0 * error0) + (error1 * error1) + (error2 * error2)) < this.maxCubicError)) return false;

        double r = (solution * c1) - 1.0;
        double startShift = (tangent * r) - (solution * sine);
        double endShift = (tangent * r) + (solution * sine);
        double[] work = this.work;
        int end = normals + 3;
        double startLength = work[normals + 2];
        double endLength = work[end + 2];
        if (required != 0) {
            double direction = (sine < 0.0) ? 1.0 : -1.0;
            double turn = -Math.abs(sine);
            double start = startShift * direction;
            double stop = endShift * direction;
            int found = 0;
            if ((2.0 * turn * r) < (startDot + endDot)) found |= CROSSING;
            if ((startLength - start) < 0.0) found |= BACKWARDS_AT_START;
            if ((endLength + stop) < 0.0) found |= BACKWARDS_AT_END;
            if ((startLength + startDot + turn - (stop * cosine)) < 0.0) found |= CLIPPED_AT_START;
            if ((endLength + endDot + turn + (start * cosine)) < 0.0) found |= CLIPPED_AT_END;
            if (((found ^ expected) & required) != 0) return false;
        }
        if (!this.isAngleFine(cosine, sine, 2.0 * startDot, 2.0 * endDot, 2.0 * startCross, 2.0 * endCross, startShift, endShift, startLength, endLength)) return false;
        this.offsetX1 = work[normals] + (work[normals + 1] * startShift);
        this.offsetY1 = work[normals + 1] - (work[normals] * startShift);
        this.offsetX2 = work[end] + (work[end + 1] * endShift);
        this.offsetY2 = work[end + 1] - (work[end] * endShift);
        return true;
    }

    /**
     * Checks the angle between the offset and the direction of the source at the four inner control points of their product.
     */
    private boolean isAngleFine(double cosine, double sine, double startDot, double endDot, double startCross, double endCross, double startShift, double endShift, double startLength, double endLength) {
        double dot0 = startDot + (3.0 * startLength);
        double cross0 = startCross + (3.0 * startShift * startLength);
        double dot1 = endDot + (3.0 * endLength);
        double cross1 = endCross + (3.0 * endShift * endLength);
        if (!((Math.abs(cross0) < (this.maxAngle * dot0)) && (Math.abs(cross1) < (this.maxAngle * dot1)))) return false;
        double startCosine = cosine * startLength;
        double startSine = sine * startLength;
        double endCosine = cosine * endLength;
        double endSine = -sine * endLength;
        dot0 = startDot - (startShift * startCross) + startCosine + (endShift * startSine) + (endCosine / 3.0);
        dot1 = endDot - (endShift * endCross) + endCosine + (startShift * endSine) + (startCosine / 3.0);
        cross0 = startCross + (startShift * startDot) - startSine + (endShift * startCosine) - (endSine / 3.0);
        cross1 = endCross + (endShift * endDot) - endSine + (startShift * endCosine) - (startSine / 3.0);
        return (Math.abs(cross0) < (this.maxAngle * dot0)) && (Math.abs(cross1) < (this.maxAngle * dot1));
    }

}
