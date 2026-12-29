package de.keksuccino.persephone.media.subtitle.font;

import de.keksuccino.persephone.media.subtitle.font.hinting.GlyphFitter;
import de.keksuccino.persephone.media.subtitle.raster.Outline;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * Glyphs in the TrueType format. The table <code>glyf</code> has their data one after another, and <code>loca</code> tells where each of them starts.<br><br>
 *
 * A simple glyph has contours with points, see {@link GlyphPoints}. A composite glyph is made of other glyphs that get moved and scaled, its components. Most accented letters are like that.
 */
final class TrueTypeGlyphs implements GlyphShapes {

    private static final int HEADER_SIZE = 10;
    /** Flags of points. */
    private static final int ON_CURVE = 0x01;
    private static final int X_SHORT = 0x02;
    private static final int Y_SHORT = 0x04;
    private static final int REPEAT = 0x08;
    /** The sign of a short distance, or that the coordinate is the same as the one before. */
    private static final int X_SAME = 0x10;
    private static final int Y_SAME = 0x20;
    /** Flags of the components of a composite glyph. */
    private static final int ARGUMENTS_ARE_WORDS = 0x0001;
    private static final int ARGUMENTS_ARE_OFFSETS = 0x0002;
    private static final int ROUND_OFFSET = 0x0004;
    private static final int HAS_SCALE = 0x0008;
    private static final int MORE_COMPONENTS = 0x0020;
    private static final int HAS_X_AND_Y_SCALE = 0x0040;
    private static final int HAS_MATRIX = 0x0080;
    private static final int HAS_INSTRUCTIONS = 0x0100;
    private static final int USE_MY_METRICS = 0x0200;
    private static final int SCALED_OFFSET = 0x0800;
    /** Limits against broken fonts whose glyphs contain themselves, or each other many times. Real ones have a depth of 1 or 2. */
    private static final int MAX_DEPTH = 16;
    private static final int MAX_COMPONENTS = 1024;
    private static final int MAX_POINTS = 1 << 18;
    /** More than a glyph with the largest possible numbers of points and instructions needs. */
    private static final int MAX_GLYPH_SIZE = 512 * 1024;

    private final LazyTable glyf;
    private final FontTable loca;
    private final boolean longOffsets;
    private final AdvanceTable advances;
    private final int glyphCount;
    private final GlyphPoints points = new GlyphPoints();
    private int componentCount;
    /** Only for the few fonts that need their instructions, see {@link StrokeFonts}. */
    @Nullable
    private GlyphFitter fitter;
    /** Units of the font per 1/64 pixels of the fitter. */
    private double fitterUnits;
    /** Where glyphs start and end in vertical text, in units of the font. Some instructions use that. */
    private int top;
    private int bottom;
    /** If the glyph that gets loaded runs its instructions. Then all points are in 1/64 pixels. */
    private boolean fitting;
    /** Where the glyph starts and ends, in the same units as the points. */
    private double startX;
    private double endX;

    /**
     * @param glyphCount According to the font. 0 if it doesn't tell it.
     */
    TrueTypeGlyphs(@NotNull LazyTable glyf, @NotNull FontTable loca, boolean longOffsets, @NotNull AdvanceTable advances, int glyphCount) {
        this.glyf = glyf;
        this.loca = loca;
        this.longOffsets = longOffsets;
        this.advances = advances;
        // The last offset is only the end of the last glyph
        int available = Math.max(0, loca.length() / (longOffsets ? 4 : 2) - 1);
        this.glyphCount = (glyphCount == 0) ? available : Math.min(glyphCount, available);
    }

    @Override
    public int getGlyphCount() {
        return this.glyphCount;
    }

    private int getOffset(int glyph) {
        return this.longOffsets ? this.loca.i32(glyph * 4) : this.loca.u16(glyph * 2) * 2;
    }

    /**
     * @return Empty for glyphs without a shape, and for missing ones.
     */
    @NotNull
    private FontTable readGlyph(int glyph) throws IOException {
        if (glyph < 0 || glyph >= this.glyphCount) return FontTable.EMPTY;
        int start = this.getOffset(glyph);
        int end = this.getOffset(glyph + 1);
        if (start < 0 || start >= this.glyf.length()) return FontTable.EMPTY;
        // With offsets that go backwards, nobody knows where the glyph ends. Its data tells it
        if (end < start || end > this.glyf.length()) end = this.glyf.length();
        return this.glyf.read(start, Math.min(end - start, MAX_GLYPH_SIZE));
    }

    @Override
    public boolean getOutline(int glyph, @NotNull Outline target) throws IOException {
        if (!(this.fitter != null && this.loadGlyph(glyph, true)) && !this.loadGlyph(glyph, false)) return false;
        return this.points.addTo(target);
    }

    /**
     * From here on, all glyphs run their instructions. The ones with broken instructions keep their normal shape. If one of them runs too long, the font loses its instructions, so it can't slow down everything.
     *
     * @param units How many units of the font a length of 1/64 pixels has.
     * @param top Upper edge of the glyphs for vertical text, in units of the font.
     * @param bottom Their lower edge.
     */
    void setFitter(@NotNull GlyphFitter fitter, double units, int top, int bottom) {
        this.fitter = fitter;
        this.fitterUnits = units;
        this.top = top;
        this.bottom = bottom;
    }

    void removeFitter() {
        this.fitter = null;
    }

    /**
     * Loads the points of a glyph into {@link #getPoints()}, in units of the font and at their final positions. They replace the ones of the glyph before.
     *
     * @param fitted If the instructions get used. Without {@link #setFitter}, this doesn't matter.
     * @return False if there is nothing to draw, or if the glyph is broken. The points aren't usable then. If the instructions got used, they can be the reason, so it can still work without them.
     */
    boolean loadGlyph(int glyph, boolean fitted) throws IOException {
        this.points.clear();
        this.componentCount = 0;
        this.fitting = fitted && this.fitter != null;
        if (this.fitting) this.fitter.startGlyph();
        if (!this.load(glyph, 0) || this.points.count == 0) return false;
        if (this.fitting) this.points.transform(0, this.fitterUnits, 0.0D, 0.0D, this.fitterUnits);
        this.points.move(0, this.fitting ? -this.startX * this.fitterUnits : this.getShift(glyph), 0.0D);
        return true;
    }

    /**
     * The points of the last glyph from {@link #loadGlyph(int, boolean)}. This is always the same object, and the next glyph overwrites it. {@link #getOutline(int, Outline)} does that too.
     */
    @NotNull
    GlyphPoints getPoints() {
        return this.points;
    }

    /**
     * The left edge of a glyph has to be where its bearing says. In most fonts, that's the case without moving it.
     */
    private int getShift(int glyph) throws IOException {
        int advanceGlyph = this.getAdvanceGlyph(glyph);
        return this.advances.getBearing(advanceGlyph) - this.readGlyph(advanceGlyph).s16(2);
    }

    @Override
    public boolean getBounds(int glyph, int @NotNull [] target) throws IOException {
        FontTable data = this.readGlyph(glyph);
        if (data.length() < HEADER_SIZE || data.s16(0) == 0) return false;
        for (int i = 0; i < 4; i++) target[i] = data.s16(2 + i * 2);
        int shift = this.getShift(glyph);
        target[0] += shift;
        target[2] += shift;
        return true;
    }

    /**
     * Composite glyphs can take the advance of one of their parts.
     */
    @Override
    public int getAdvanceGlyph(int glyph) throws IOException {
        for (int depth = 0; depth < MAX_DEPTH; depth++) {
            int next = -1;
            FontTable data = this.readGlyph(glyph);
            if (data.s16(0) >= 0) return glyph;
            int position = HEADER_SIZE;
            int flags = MORE_COMPONENTS;
            while ((flags & MORE_COMPONENTS) != 0 && position < data.length()) {
                flags = data.u16(position);
                if ((flags & USE_MY_METRICS) != 0) next = data.u16(position + 2);
                position += getComponentSize(flags);
            }
            if (next < 0 || next >= this.glyphCount) return glyph;
            glyph = next;
        }
        return glyph;
    }

    /**
     * Adds the points of a glyph behind the existing ones.
     *
     * @return False if the data is broken. Then the complete glyph isn't usable, also if it's only one of its parts.
     */
    private boolean load(int glyph, int depth) throws IOException {
        if (glyph >= this.glyphCount) return false;
        FontTable data = this.readGlyph(glyph);
        if (data.length() == 0) return true;
        if (data.length() < HEADER_SIZE) return false;
        int contours = data.s16(0);
        this.startX = data.s16(2) - this.advances.getBearing(glyph);
        this.endX = this.startX + this.advances.getAdvance(glyph);
        return (contours >= 0) ? this.loadSimple(data, contours) : this.loadComposite(data, depth);
    }

    private boolean loadSimple(@NotNull FontTable data, int contours) {
        int position = HEADER_SIZE + contours * 2;
        if (contours == 0) return true;
        if (position + 2 > data.length()) return false;
        int count = data.u16(position - 2) + 1;
        if (this.points.count + count > MAX_POINTS) return false;
        this.points.reserve(count, contours);
        int base = this.points.count;
        int last = -1;
        for (int i = 0; i < contours; i++) {
            int end = data.u16(HEADER_SIZE + i * 2);
            if (end <= last && i > 0 || end >= count) return false;
            this.points.contourEnds[this.points.contourCount + i] = base + end + 1;
            last = end;
        }
        // The instructions follow, with their length
        int instructionSize = data.u16(position);
        position += 2;
        if (!this.loadPoints(data, position + instructionSize, contours, count)) return false;
        return !this.fitting || this.fit(base, this.points.contourCount - contours, data.slice(position, instructionSize), false);
    }

    /**
     * Runs the instructions for all points and contours from the given ones on.
     */
    private boolean fit(int start, int firstContour, @NotNull FontTable instructions, boolean composite) {
        this.points.reserve(GlyphFitter.PHANTOM_POINTS, 0);
        int phantom = this.points.count;
        int end = phantom + GlyphFitter.PHANTOM_POINTS;
        for (int i = phantom; i < end; i++) {
            this.points.x[i] = 0.0D;
            this.points.y[i] = 0.0D;
        }
        this.points.x[phantom] = this.startX;
        this.points.x[phantom + 1] = this.endX;
        this.points.y[phantom + 2] = composite ? this.fitter.scale(this.top) : this.top;
        this.points.y[phantom + 3] = composite ? this.fitter.scale(this.bottom) : this.bottom;
        if (!this.fitter.fit(this.points.x, this.points.y, this.points.onCurve, start, end, this.points.contourEnds, firstContour, this.points.contourCount - firstContour, instructions, composite)) {
            if (this.fitter.isExhausted()) this.removeFitter();
            return false;
        }
        this.startX = this.points.x[phantom];
        this.endX = this.points.x[phantom + 1];
        return true;
    }

    private boolean loadPoints(@NotNull FontTable data, int flagPosition, int contours, int count) {
        // The flags have to be read twice, because the sizes of the coordinates depend on them
        int xPosition = flagPosition;
        int xSize = 0;
        for (int i = 0; i < count; i++) {
            if (xPosition >= data.length()) return false;
            int flags = data.u8(xPosition++);
            int repeats = 1;
            if ((flags & REPEAT) != 0) repeats += data.u8(xPosition++);
            xSize += repeats * (((flags & X_SHORT) != 0) ? 1 : ((flags & X_SAME) != 0) ? 0 : 2);
            i += repeats - 1;
            // More flags than points
            if (i >= count) return false;
        }
        int yPosition = xPosition + xSize;
        int target = this.points.count;
        int end = target + count;
        int x = 0;
        int y = 0;
        while (target < end) {
            int flags = data.u8(flagPosition++);
            int repeats = 1;
            if ((flags & REPEAT) != 0) repeats += data.u8(flagPosition++);
            for (; repeats > 0; repeats--) {
                if ((flags & X_SHORT) != 0) {
                    int distance = data.u8(xPosition++);
                    x += ((flags & X_SAME) != 0) ? distance : -distance;
                } else if ((flags & X_SAME) == 0) {
                    x += data.s16(xPosition);
                    xPosition += 2;
                }
                if ((flags & Y_SHORT) != 0) {
                    int distance = data.u8(yPosition++);
                    y += ((flags & Y_SAME) != 0) ? distance : -distance;
                } else if ((flags & Y_SAME) == 0) {
                    y += data.s16(yPosition);
                    yPosition += 2;
                }
                this.points.x[target] = x;
                this.points.y[target] = y;
                this.points.onCurve[target++] = (flags & ON_CURVE) != 0;
            }
        }
        if (yPosition > data.length()) return false;
        this.points.count = end;
        this.points.contourCount += contours;
        return true;
    }

    private static int getComponentSize(int flags) {
        int size = ((flags & ARGUMENTS_ARE_WORDS) != 0) ? 8 : 6;
        if ((flags & HAS_SCALE) != 0) return size + 2;
        if ((flags & HAS_X_AND_Y_SCALE) != 0) return size + 4;
        return ((flags & HAS_MATRIX) != 0) ? size + 8 : size;
    }

    private boolean loadComposite(@NotNull FontTable data, int depth) throws IOException {
        if (depth >= MAX_DEPTH) return false;
        int base = this.points.count;
        int firstContour = this.points.contourCount;
        int position = HEADER_SIZE;
        double startX = this.fitting ? this.fitter.scale((int) this.startX) : this.startX;
        double endX = this.fitting ? this.fitter.scale((int) this.endX) : this.endX;
        int flags;
        do {
            flags = data.u16(position);
            int size = getComponentSize(flags);
            if (position + size > data.length() || ++this.componentCount > MAX_COMPONENTS) return false;
            int start = this.points.count;
            if (!this.load(data.u16(position + 2), depth + 1)) return false;
            if (!this.placeComponent(data, position + 4, flags, base, start)) return false;
            if ((flags & USE_MY_METRICS) != 0) {
                startX = this.startX;
                endX = this.endX;
            }
            position += size;
        } while ((flags & MORE_COMPONENTS) != 0);
        this.startX = startX;
        this.endX = endX;
        if (!this.fitting || (flags & HAS_INSTRUCTIONS) == 0 || this.points.count == base) return true;
        return this.fit(base, firstContour, data.slice(position + 2, data.u16(position)), true);
    }

    /**
     * Applies the matrix and the offset of a component to its points.
     *
     * @param base Index of the first point of the composite glyph.
     * @param start Index of the first point of the component.
     */
    private boolean placeComponent(@NotNull FontTable data, int position, int flags, int base, int start) {
        boolean words = (flags & ARGUMENTS_ARE_WORDS) != 0;
        boolean offsets = (flags & ARGUMENTS_ARE_OFFSETS) != 0;
        int first = words ? (offsets ? data.s16(position) : data.u16(position)) : (offsets ? data.s8(position) : data.u8(position));
        int second = words ? (offsets ? data.s16(position + 2) : data.u16(position + 2)) : (offsets ? data.s8(position + 1) : data.u8(position + 1));
        position += words ? 4 : 2;
        double xx = 1.0D;
        double xy = 0.0D;
        double yx = 0.0D;
        double yy = 1.0D;
        if ((flags & HAS_SCALE) != 0) {
            xx = yy = readScale(data, position);
        } else if ((flags & HAS_X_AND_Y_SCALE) != 0) {
            xx = readScale(data, position);
            yy = readScale(data, position + 2);
        } else if ((flags & HAS_MATRIX) != 0) {
            xx = readScale(data, position);
            yx = readScale(data, position + 2);
            xy = readScale(data, position + 4);
            yy = readScale(data, position + 6);
        }
        boolean scaled = (flags & (HAS_SCALE | HAS_X_AND_Y_SCALE | HAS_MATRIX)) != 0;
        if (scaled) this.points.transform(start, xx, xy, yx, yy);
        double dx = first;
        double dy = second;
        if (offsets) {
            if (scaled && (flags & SCALED_OFFSET) != 0) {
                dx *= Math.hypot(xx, xy);
                dy *= Math.hypot(yy, yx);
            }
            if (this.fitting) {
                dx = this.fitter.scale((int) Math.round(dx));
                dy = this.fitter.scale((int) Math.round(dy));
                if ((flags & ROUND_OFFSET) != 0) {
                    dx = Math.floor(dx / 64.0D + 0.5D) * 64.0D;
                    dy = Math.floor(dy / 64.0D + 0.5D) * 64.0D;
                }
            }
        } else {
            // The numbers of two points that have to be at the same place: one of the parts before, and one of this part
            int anchor = base + first;
            int point = start + second;
            if (anchor >= start || point >= this.points.count) return false;
            dx = this.points.x[anchor] - this.points.x[point];
            dy = this.points.y[anchor] - this.points.y[point];
        }
        this.points.move(start, dx, dy);
        return true;
    }

    /**
     * A number with 2 bits before and 14 bits behind the point.
     */
    private static double readScale(@NotNull FontTable data, int position) {
        return data.s16(position) / 16384.0D;
    }

}
