package de.keksuccino.persephone.media.subtitle.font.hinting;

/**
 * The instructions that measure and move points, with their short names from the specification in brackets. The docs of the package explain the terms.<br><br>
 *
 * "Zone 0", "zone 1" and "zone 2" in these docs are the zones that the {@linkplain GraphicsState#zonePointer0 zone pointers} with these numbers select, so each of them can be the glyph or the
 * twilight zone. All positions and distances are measured along the projection vector, and points move along the freedom vector, if nothing else is written there. Points that don't exist don't get
 * moved, and measuring them gives 0.
 */
final class PointInstructions {

    /** A third. Below this, a movement along the freedom vector hardly changes the measured distance, so points would jump to anywhere. They stay where they are then. */
    private static final int MIN_FREEDOM = FixedMath.ONE_14 / 3;

    final GlyphZone twilight;
    final GlyphZone glyph = new GlyphZone(0);
    GraphicsState state = new GraphicsState();
    /** 1/64 pixels per unit in {@link GlyphZone#unscaledX}, with 16 bits behind the point. It's 1 for composite glyphs, whose parts got scaled before. */
    int scale;

    PointInstructions(int twilightPoints) {
        this.twilight = new GlyphZone(twilightPoints);
    }

    private GlyphZone zone(int pointer) {
        return (pointer == 0) ? this.twilight : this.glyph;
    }

    private GlyphZone zone0() {
        return this.zone(this.state.zonePointer0);
    }

    private GlyphZone zone1() {
        return this.zone(this.state.zonePointer1);
    }

    private GlyphZone zone2() {
        return this.zone(this.state.zonePointer2);
    }

    private int project(int x, int y) {
        return FixedMath.dot14(x, y, this.state.projectionX, this.state.projectionY);
    }

    private int projectOriginal(int x, int y) {
        return FixedMath.dot14(x, y, this.state.dualProjectionX, this.state.dualProjectionY);
    }

    /**
     * How far a point has to move in one direction, so that its distance along the projection vector changes by a certain amount.
     *
     * @param freedom The part of the freedom vector in this direction.
     */
    private int getMovement(int distance, int freedom) {
        int common = this.state.projectionX * this.state.freedomX + this.state.projectionY * this.state.freedomY >> 14;
        return (Math.abs(common) < MIN_FREEDOM) ? 0 : FixedMath.multiplyDivide(distance, freedom, common);
    }

    /**
     * Moves a point along the freedom vector until it's further away by a distance along the projection vector.
     */
    private void move(GlyphZone zone, int point, int distance) {
        this.shift(zone, point, this.getMovement(distance, this.state.freedomX), this.getMovement(distance, this.state.freedomY), true);
    }

    /**
     * Moves a point by a distance in X and Y. X or Y stays the same if the freedom vector doesn't go into this direction at all.
     *
     * @param touch If the point counts as touched after that.
     */
    private void shift(GlyphZone zone, int point, int dx, int dy, boolean touch) {
        if (this.state.freedomX != 0) {
            zone.x[point] += dx;
            if (touch) zone.touched[point] |= GlyphZone.TOUCHED_X;
        }
        if (this.state.freedomY != 0) {
            zone.y[point] += dy;
            if (touch) zone.touched[point] |= GlyphZone.TOUCHED_Y;
        }
    }

    /**
     * The distance from a point in zone 0 to another one in zone 1 before running any instructions. The unscaled positions are more exact, but only glyphs have them.
     */
    private int getOriginalDistance(int from, int to) {
        GlyphZone zone0 = this.zone0();
        GlyphZone zone1 = this.zone1();
        if (zone0 == this.twilight || zone1 == this.twilight) return this.projectOriginal(zone1.originalX[to] - zone0.originalX[from], zone1.originalY[to] - zone0.originalY[from]);
        return FixedMath.multiply16(this.projectOriginal(zone1.unscaledX[to] - zone0.unscaledX[from], zone1.unscaledY[to] - zone0.unscaledY[from]), this.scale);
    }

    private int getCurrentDistance(int from, int to) {
        GlyphZone zone0 = this.zone0();
        GlyphZone zone1 = this.zone1();
        return this.project(zone1.x[to] - zone0.x[from], zone1.y[to] - zone0.y[from]);
    }

    /**
     * The direction from a point in zone 2 to one in zone 1, for setting the vectors (SPVTL, SFVTL and SDPVTL). It's the X axis if one of the points doesn't exist, or if both are at the same place.
     *
     * @param perpendicular Turns the direction by 90 degrees counterclockwise.
     * @param original If the positions before running any instructions count.
     * @return A vector with a length of 1 and 14 bits behind the point, with X in the upper and Y in the lower half.
     */
    int getLine(int point2, int point1, boolean perpendicular, boolean original) {
        GlyphZone zone1 = this.zone1();
        GlyphZone zone2 = this.zone2();
        if (!zone2.contains(point2) || !zone1.contains(point1)) return pack(FixedMath.ONE_14, 0);
        long x = original ? (long) zone1.originalX[point1] - zone2.originalX[point2] : (long) zone1.x[point1] - zone2.x[point2];
        long y = original ? (long) zone1.originalY[point1] - zone2.originalY[point2] : (long) zone1.y[point1] - zone2.y[point2];
        // Two points at the same place have no direction. Then it's the X axis
        if (x == 0L && y == 0L) return pack(FixedMath.ONE_14, 0);
        double length = Math.sqrt((double) x * x + (double) y * y);
        int unitX = (int) (x / length * FixedMath.ONE_14);
        int unitY = (int) (y / length * FixedMath.ONE_14);
        return perpendicular ? pack(-unitY, unitX) : pack(unitX, unitY);
    }

    private static int pack(int x, int y) {
        return x << 16 | y & 0xFFFF;
    }

    /**
     * The position of a point in zone 2 (GC).
     *
     * @param original If it's the position before running any instructions.
     */
    int getCoordinate(int point, boolean original) {
        GlyphZone zone = this.zone2();
        if (!zone.contains(point)) return 0;
        return original ? this.projectOriginal(zone.originalX[point], zone.originalY[point]) : this.project(zone.x[point], zone.y[point]);
    }

    /**
     * Moves a point in zone 2 to a position (SCFS).
     */
    void setCoordinate(int point, int value) {
        GlyphZone zone = this.zone2();
        if (!zone.contains(point)) return;
        this.move(zone, point, value - this.project(zone.x[point], zone.y[point]));
        if (zone == this.twilight) this.keepAsOriginal(point);
    }

    private void keepAsOriginal(int point) {
        this.twilight.originalX[point] = this.twilight.x[point];
        this.twilight.originalY[point] = this.twilight.y[point];
    }

    /**
     * The distance from a point in zone 1 to a point in zone 0 (MD). It's positive if the one in zone 0 is farther along the projection vector.
     *
     * @param original If it's the distance before running any instructions.
     */
    int measureDistance(int point1, int point0, boolean original) {
        if (!this.zone1().contains(point1) || !this.zone0().contains(point0)) return 0;
        return -(original ? this.getOriginalDistance(point0, point1) : this.getCurrentDistance(point0, point1));
    }

    /**
     * Moves a point in zone 2 as far as a reference point got moved until now (SHP).
     *
     * @param first If it's reference point 1 in zone 0. Otherwise it's reference point 2 in zone 1.
     */
    void shiftPoint(int point, boolean first) {
        long distance = this.getReferenceShift(first);
        if (this.zone2().contains(point)) this.shift(this.zone2(), point, (int) (distance >> 32), (int) distance, true);
    }

    /**
     * How far a reference point got moved until now, as a movement along the freedom vector, with X in the upper and Y in the lower half.
     *
     * @param first If it's reference point 1 in zone 0. Otherwise it's reference point 2 in zone 1.
     */
    private long getReferenceShift(boolean first) {
        GlyphZone zone = first ? this.zone0() : this.zone1();
        int point = first ? this.state.referencePoint1 : this.state.referencePoint2;
        if (!zone.contains(point)) return 0L;
        int distance = this.project(zone.x[point] - zone.originalX[point], zone.y[point] - zone.originalY[point]);
        return (long) this.getMovement(distance, this.state.freedomX) << 32 | this.getMovement(distance, this.state.freedomY) & 0xFFFFFFFFL;
    }

    /**
     * Moves all points of a contour in zone 2 as far as a reference point got moved until now (SHC). The reference point itself doesn't move again.
     *
     * @param first If it's reference point 1 in zone 0. Otherwise it's reference point 2 in zone 1.
     */
    void shiftContour(int contour, boolean first) {
        GlyphZone zone = this.zone2();
        // The twilight zone counts as a single contour
        if (contour < 0 || contour >= ((zone == this.twilight) ? 1 : zone.contourCount)) return;
        int start = (contour == 0) ? 0 : zone.contourEnds[contour - 1] + 1;
        this.shiftRange(start, (zone == this.twilight) ? zone.pointCount : zone.contourEnds[contour] + 1, first, true);
    }

    /**
     * Moves all points in zone 2 as far as a reference point got moved until now (SHZ), but not the phantom points and the reference point itself. They don't count as touched after that.
     *
     * @param first If it's reference point 1 in zone 0. Otherwise it's reference point 2 in zone 1.
     */
    void shiftZone(boolean first) {
        GlyphZone zone = this.zone2();
        this.shiftRange(0, (zone == this.twilight) ? zone.pointCount : (zone.contourCount == 0) ? 0 : zone.contourEnds[zone.contourCount - 1] + 1, first, false);
    }

    private void shiftRange(int start, int end, boolean first, boolean touch) {
        GlyphZone zone = this.zone2();
        long distance = this.getReferenceShift(first);
        // The reference point itself is at its place already
        int reference = (zone != (first ? this.zone0() : this.zone1())) ? -1 : first ? this.state.referencePoint1 : this.state.referencePoint2;
        for (int i = start; i < end; i++) {
            if (i != reference) this.shift(zone, i, (int) (distance >> 32), (int) distance, touch);
        }
    }

    /**
     * Moves a point in zone 2 by exactly this distance along the freedom vector (SHPIX). The projection vector doesn't matter.
     */
    void shiftByPixels(int point, int distance) {
        if (this.zone2().contains(point)) this.shift(this.zone2(), point, FixedMath.multiply14(distance, this.state.freedomX), FixedMath.multiply14(distance, this.state.freedomY), true);
    }

    /**
     * Moves a point in zone 0, so that its position changes by this distance (DELTAP). Fonts use that for exceptions at single sizes.
     */
    void moveByAmount(int point, int distance) {
        if (this.zone0().contains(point)) this.move(this.zone0(), point, distance);
    }

    /**
     * Moves a point in zone 1 to a distance from reference point 0 (MSIRP). After that, the old reference point 0 is reference point 1, and the moved point is reference point 2.
     *
     * @param setReference If the moved point also becomes reference point 0.
     */
    void moveToDistance(int point, int distance, boolean setReference) {
        GlyphZone zone = this.zone1();
        int reference = this.state.referencePoint0;
        if (!zone.contains(point) || !this.zone0().contains(reference)) return;
        if (zone == this.twilight) this.placeInTwilight(point, this.zone0().originalX[reference] + FixedMath.multiply14(distance, this.state.freedomX), this.zone0().originalY[reference] + FixedMath.multiply14(distance, this.state.freedomY));
        this.move(zone, point, distance - this.getCurrentDistance(reference, point));
        this.updateReferences(point, setReference);
    }

    private void placeInTwilight(int point, int x, int y) {
        this.twilight.x[point] = x;
        this.twilight.y[point] = y;
        this.keepAsOriginal(point);
    }

    private void updateReferences(int point, boolean setReference) {
        this.state.referencePoint1 = this.state.referencePoint0;
        this.state.referencePoint2 = point;
        if (setReference) this.state.referencePoint0 = point;
    }

    /**
     * Rounds the position of a point in zone 0 (MDAP). The point becomes reference point 0 and 1.
     *
     * @param round False to leave the point where it is. It still counts as touched.
     */
    void moveToGrid(int point, boolean round) {
        GlyphZone zone = this.zone0();
        if (!zone.contains(point)) return;
        int position = this.project(zone.x[point], zone.y[point]);
        this.move(zone, point, round ? this.state.round(position) - position : 0);
        this.state.referencePoint0 = point;
        this.state.referencePoint1 = point;
    }

    /**
     * Moves a point in zone 0 to a position that comes from a control value (MIAP). The point becomes reference point 0 and 1.
     *
     * @param round If the position gets rounded. The point's own position gets used for that if the control value differs from it by more than {@link GraphicsState#controlValueCutIn}.
     */
    void moveToPosition(int point, int position, boolean round) {
        GlyphZone zone = this.zone0();
        if (!zone.contains(point)) return;
        if (zone == this.twilight) this.placeInTwilight(point, FixedMath.multiply14(position, this.state.freedomX), FixedMath.multiply14(position, this.state.freedomY));
        int current = this.project(zone.x[point], zone.y[point]);
        if (round) position = this.state.round((Math.abs(position - current) > this.state.controlValueCutIn) ? current : position);
        this.move(zone, point, position - current);
        this.state.referencePoint0 = point;
        this.state.referencePoint1 = point;
    }

    /**
     * Moves a point in zone 1, so it gets the distance from reference point 0 that it had before running any instructions (MDRP). After that, the old reference point 0 is reference point 1, and the
     * moved point is reference point 2.
     *
     * @param instruction Its bits are flags: 4 rounds the distance, 8 makes it at least as long as {@link GraphicsState#minimumDistance}, and 16 makes the moved point reference point 0.
     */
    void moveByOriginalDistance(int point, int instruction) {
        int reference = this.state.referencePoint0;
        if (!this.zone1().contains(point) || !this.zone0().contains(reference)) return;
        int original = this.replaceSingleWidth(this.getOriginalDistance(reference, point));
        int distance = ((instruction & 4) != 0) ? this.state.round(original) : original;
        this.moveRelative(reference, point, distance, original, instruction);
    }

    /**
     * Moves a point in zone 1 to a distance from reference point 0 that comes from a control value (MIRP). After that, the old reference point 0 is reference point 1, and the moved point is reference
     * point 2.
     *
     * @param distance The control value.
     * @param instruction Its bits are flags: 4 rounds the distance, 8 makes it at least as long as {@link GraphicsState#minimumDistance}, and 16 makes the moved point reference point 0. With 4, the
     * original distance replaces a control value that differs from it by more than {@link GraphicsState#controlValueCutIn}, if both points are in the same zone.
     */
    void moveByControlValue(int point, int distance, int instruction) {
        int reference = this.state.referencePoint0;
        GlyphZone zone0 = this.zone0();
        GlyphZone zone1 = this.zone1();
        if (!zone1.contains(point) || !zone0.contains(reference)) return;
        distance = this.replaceSingleWidth(distance);
        if (zone1 == this.twilight) this.placeInTwilight(point, zone0.originalX[reference] + FixedMath.multiply14(distance, this.state.freedomX), zone0.originalY[reference] + FixedMath.multiply14(distance, this.state.freedomY));
        int original = this.projectOriginal(zone1.originalX[point] - zone0.originalX[reference], zone1.originalY[point] - zone0.originalY[reference]);
        if (this.state.autoFlip && (original ^ distance) < 0) distance = -distance;
        if ((instruction & 4) != 0) {
            // The real distance is only better if both points can get compared
            if (zone0 == zone1 && Math.abs(distance - original) > this.state.controlValueCutIn) distance = original;
            distance = this.state.round(distance);
        }
        this.moveRelative(reference, point, distance, original, instruction);
    }

    /**
     * Replaces a distance by {@link GraphicsState#singleWidthValue} if both are nearly the same.
     */
    private int replaceSingleWidth(int distance) {
        int width = this.state.singleWidthValue;
        if (Math.abs(Math.abs(distance) - width) >= this.state.singleWidthCutIn) return distance;
        return (distance >= 0) ? width : -width;
    }

    /**
     * The end of {@link #moveByOriginalDistance} and {@link #moveByControlValue}: applies the flags 8 and 16, and moves the point.
     *
     * @param original The distance before running any instructions. Its sign decides about the direction of the minimum distance.
     */
    private void moveRelative(int reference, int point, int distance, int original, int instruction) {
        if ((instruction & 8) != 0) distance = (original >= 0) ? Math.max(distance, this.state.minimumDistance) : Math.min(distance, -this.state.minimumDistance);
        this.move(this.zone1(), point, distance - this.getCurrentDistance(reference, point));
        this.updateReferences(point, (instruction & 16) != 0);
    }

    /**
     * Moves a point in zone 1 to the position of reference point 0 (ALIGNRP).
     */
    void alignToReference(int point) {
        int reference = this.state.referencePoint0;
        if (this.zone1().contains(point) && this.zone0().contains(reference)) this.move(this.zone1(), point, -this.getCurrentDistance(reference, point));
    }

    /**
     * Moves a point in zone 1 and a point in zone 0 to the middle between them (ALIGNPTS).
     */
    void alignPoints(int point1, int point0) {
        if (!this.zone1().contains(point1) || !this.zone0().contains(point0)) return;
        int distance = -this.getCurrentDistance(point0, point1) / 2;
        this.move(this.zone1(), point1, distance);
        this.move(this.zone0(), point0, -distance);
    }

    /**
     * Moves a point in zone 2 to the place where two lines cross (ISECT), without looking at the vectors. Line A is in zone 1 and line B in zone 0.
     */
    void moveToIntersection(int point, int startA, int endA, int startB, int endB) {
        GlyphZone zone = this.zone2();
        GlyphZone a = this.zone1();
        GlyphZone b = this.zone0();
        if (!zone.contains(point) || !a.contains(startA) || !a.contains(endA) || !b.contains(startB) || !b.contains(endB)) return;
        double ax = (double) a.x[endA] - a.x[startA];
        double ay = (double) a.y[endA] - a.y[startA];
        double bx = (double) b.x[endB] - b.x[startB];
        double by = (double) b.y[endB] - b.y[startB];
        double cross = ax * by - ay * bx;
        // Nearly parallel lines meet far away. Below about 3 degrees, the middle of all points is better
        if (Math.abs(cross) * 19.0D > Math.abs(ax * bx + ay * by)) {
            double along = (((double) b.x[startB] - a.x[startA]) * by - ((double) b.y[startB] - a.y[startA]) * bx) / cross;
            zone.x[point] = a.x[startA] + (int) Math.round(along * ax);
            zone.y[point] = a.y[startA] + (int) Math.round(along * ay);
        } else {
            zone.x[point] = (a.x[startA] + a.x[endA] + b.x[startB] + b.x[endB]) / 4;
            zone.y[point] = (a.y[startA] + a.y[endA] + b.y[startB] + b.y[endB]) / 4;
        }
        zone.touched[point] |= GlyphZone.TOUCHED_X | GlyphZone.TOUCHED_Y;
    }

    /**
     * Moves a point in zone 2, so that it's between reference point 1 in zone 0 and reference point 2 in zone 1 like it was before running any instructions (IP).
     */
    void interpolate(int point) {
        int first = this.state.referencePoint1;
        int second = this.state.referencePoint2;
        GlyphZone zone0 = this.zone0();
        GlyphZone zone1 = this.zone1();
        GlyphZone zone2 = this.zone2();
        if (!zone2.contains(point) || !zone0.contains(first) || !zone1.contains(second)) return;
        boolean scaled = zone0 == this.twilight || zone1 == this.twilight || zone2 == this.twilight;
        int originalRange = scaled ? this.projectOriginal(zone1.originalX[second] - zone0.originalX[first], zone1.originalY[second] - zone0.originalY[first]) : this.projectOriginal(zone1.unscaledX[second] - zone0.unscaledX[first], zone1.unscaledY[second] - zone0.unscaledY[first]);
        int original = scaled ? this.projectOriginal(zone2.originalX[point] - zone0.originalX[first], zone2.originalY[point] - zone0.originalY[first]) : this.projectOriginal(zone2.unscaledX[point] - zone0.unscaledX[first], zone2.unscaledY[point] - zone0.unscaledY[first]);
        int range = this.getCurrentDistance(first, second);
        int current = this.project(zone2.x[point] - zone0.x[first], zone2.y[point] - zone0.y[first]);
        // Two reference points at the same position are a mistake of the font. Other players take the distance in units of the font then, so the same happens here
        int distance = (originalRange == 0) ? original : FixedMath.multiplyDivide(original, range, originalRange);
        this.move(zone2, point, distance - current);
    }

    /**
     * Makes a point in zone 0 count as untouched in the directions of the freedom vector (UTP), so {@link #interpolateUntouched} moves it again.
     */
    void untouch(int point) {
        GlyphZone zone = this.zone0();
        if (!zone.contains(point)) return;
        if (this.state.freedomX != 0) zone.touched[point] &= ~GlyphZone.TOUCHED_X;
        if (this.state.freedomY != 0) zone.touched[point] &= ~GlyphZone.TOUCHED_Y;
    }

    /**
     * Turns a point of the glyph into a control point if it's on the curve, and the other way around (FLIPPT).
     */
    void flip(int point) {
        if (this.glyph.contains(point)) this.glyph.onCurve[point] = !this.glyph.onCurve[point];
    }

    /**
     * Decides for a range of points of the glyph if they are on the curve or control points (FLIPRGON and FLIPRGOFF).
     *
     * @param last Belongs to the range.
     */
    void setOnCurve(int first, int last, boolean onCurve) {
        for (int i = Math.max(0, first); i <= last && i < this.glyph.pointCount; i++) this.glyph.onCurve[i] = onCurve;
    }

    /**
     * Moves all points of the glyph that weren't touched, so they fit to their neighbors that were (IUP).
     *
     * @param horizontal If it's for X, otherwise it's for Y.
     */
    void interpolateUntouched(boolean horizontal) {
        GlyphZone zone = this.glyph;
        int flag = horizontal ? GlyphZone.TOUCHED_X : GlyphZone.TOUCHED_Y;
        int start = 0;
        for (int contour = 0; contour < zone.contourCount; contour++) {
            int end = zone.contourEnds[contour];
            int first = start;
            while (first <= end && (zone.touched[first] & flag) == 0) first++;
            if (first <= end) this.interpolateContour(start, end, first, flag);
            start = end + 1;
        }
    }

    private void interpolateContour(int start, int end, int first, int flag) {
        int previous = first;
        for (int i = first + 1; i <= end; i++) {
            if ((this.glyph.touched[i] & flag) == 0) continue;
            this.interpolateBetween(previous + 1, i - 1, previous, i, flag);
            previous = i;
        }
        // The points around the start of the contour. With only one touched point, all of them just follow it
        this.interpolateBetween(previous + 1, end, previous, first, flag);
        this.interpolateBetween(start, first - 1, previous, first, flag);
    }

    private void interpolateBetween(int start, int end, int reference1, int reference2, int flag) {
        boolean horizontal = flag == GlyphZone.TOUCHED_X;
        int[] unscaled = horizontal ? this.glyph.unscaledX : this.glyph.unscaledY;
        int[] original = horizontal ? this.glyph.originalX : this.glyph.originalY;
        int[] current = horizontal ? this.glyph.x : this.glyph.y;
        int low = (unscaled[reference1] <= unscaled[reference2]) ? reference1 : reference2;
        int high = (low == reference1) ? reference2 : reference1;
        int lowShift = current[low] - original[low];
        int highShift = current[high] - original[high];
        int range = unscaled[high] - unscaled[low];
        for (int i = start; i <= end; i++) {
            if (original[i] <= original[low]) current[i] = original[i] + lowShift;
            else if (original[i] >= original[high]) current[i] = original[i] + highShift;
            else current[i] = current[low] + ((range == 0) ? 0 : FixedMath.multiplyDivide(unscaled[i] - unscaled[low], current[high] - current[low], range));
        }
    }

}
