package de.keksuccino.persephone.media.subtitle.font.hinting;

import de.keksuccino.persephone.media.subtitle.font.FontTable;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Runs the instructions of a font for one size, so its glyphs get the shape that these instructions give them. {@link #create} makes an object for a font and a size. After that, every glyph needs
 * these steps:
 * <ol>
 *     <li>{@link #startGlyph()}, once per glyph.</li>
 *     <li>{@link #fit} for a simple glyph. For a composite glyph, which is made of others, it's needed for each of its parts, and then once more for all of them together if the composite glyph has
 *     own instructions.</li>
 *     <li>If {@link #fit} returned false, draw the glyph without instructions. If {@link #isExhausted()} is true then, don't use this object anymore.</li>
 * </ol>
 *
 * Every glyph starts with the same state, so the result never depends on the glyphs before it. The object contains the points of the current glyph, so only one thread at a time can use it.
 */
public final class GlyphFitter {

    /** How many phantom points follow behind the points of a glyph: its start and end, for horizontal and vertical text. Instructions can use and move them. */
    public static final int PHANTOM_POINTS = 4;
    /** For the programs of the font, and for each glyph with all of its parts. That's 10 times as much as the largest program needed in about 750 real fonts. */
    private static final int MAX_INSTRUCTIONS = 300_000;
    /** Some fonts have more functions than they say. */
    private static final int MIN_FUNCTIONS = 64;
    private static final int MAX_CONTROL_VALUES = 1 << 16;

    private final Interpreter interpreter;
    private final PointInstructions points;
    /** The state after the programs of the font. */
    private final GraphicsState fontState;
    private final GlyphZone fontTwilight;
    private final int[] fontStorage;
    private final int[] fontControlValues;
    private final int scale;

    private GlyphFitter(@NotNull Interpreter interpreter, int scale) {
        this.interpreter = interpreter;
        this.points = interpreter.points;
        this.scale = scale;
        this.fontState = this.points.state;
        this.fontTwilight = new GlyphZone(this.points.twilight.pointCount);
        this.fontTwilight.copyFrom(this.points.twilight);
        this.fontStorage = interpreter.getStorage().clone();
        this.fontControlValues = interpreter.getControlValues().clone();
    }

    /**
     * Prepares a font by running its own programs.
     *
     * @param maxp Has the limits for the memory.
     * @param cvt The control values.
     * @param fpgm Defines functions.
     * @param prep Prepares everything for a size.
     * @param scale 1/64 pixels per unit of the font, with 16 bits behind the point.
     * @param pixelsPerEm Size of the em square in pixels. Programs can ask for it, and have exceptions for some sizes.
     * @return NULL if the programs are broken, or if the font doesn't want instructions for this size.
     */
    @Nullable
    public static GlyphFitter create(@NotNull FontTable maxp, @NotNull FontTable cvt, @NotNull FontTable fpgm, @NotNull FontTable prep, int scale, int pixelsPerEm) {
        PointInstructions points = new PointInstructions(maxp.u16(16) + PHANTOM_POINTS);
        int[] controlValues = new int[Math.min(cvt.length() / 2, MAX_CONTROL_VALUES)];
        for (int i = 0; i < controlValues.length; i++) controlValues[i] = FixedMath.multiply16(cvt.s16(i * 2), scale);
        Interpreter interpreter = new Interpreter(points, pixelsPerEm, scale, maxp.u16(24), maxp.u16(18), Math.max(MIN_FUNCTIONS, maxp.u16(20)), controlValues);
        try {
            interpreter.setBudget(MAX_INSTRUCTIONS);
            interpreter.run(fpgm);
            points.state = new GraphicsState();
            interpreter.run(prep);
        } catch (InvalidProgramException ex) {
            return null;
        }
        interpreter.lockFunctions();
        return ((points.state.instructionControl & 1) != 0) ? null : new GlyphFitter(interpreter, scale);
    }

    /**
     * Resets what the last glyph left behind, and the limit for how long the programs of a glyph can run. Has to be called once per glyph, before its first part. Otherwise, the limit counts for all
     * glyphs together, and {@link #isExhausted()} becomes true for a font that works.
     */
    public void startGlyph() {
        this.interpreter.setBudget(MAX_INSTRUCTIONS);
        this.points.twilight.copyFrom(this.fontTwilight);
    }

    /**
     * If the last glyph ran too long. Real fonts never do that, so it's better to stop using the instructions of such a font.
     */
    public boolean isExhausted() {
        return this.interpreter.isExhausted();
    }

    /**
     * Converts a length from units of the font to 1/64 pixels.
     */
    public int scale(int units) {
        return FixedMath.multiply16(units, this.scale);
    }

    /**
     * Runs the instructions of a glyph and replaces its points with the result.
     *
     * @param x Positions of the points, with the {@link #PHANTOM_POINTS phantom points} at the end. They are units of the font for a simple glyph, and 1/64 pixels for a composite one, because its
     * parts got their positions already. The result always is in 1/64 pixels.
     * @param y Like X, with Y going up.
     * @param onCurve If the points are on the curve, and not control points. Instructions can change that too.
     * @param start Index of the first point.
     * @param end Index behind the last phantom point.
     * @param contourEnds Index of the point behind the last one for every contour, counted from the start of the array and not from the first point. The phantom points don't belong to a contour.
     * @param firstContour Where the contours of these points start in the array before.
     * @param code Empty if the glyph has no instructions. Then it only gets scaled.
     * @param composite If the points come from other glyphs that got fitted already.
     * @return False if the program is broken or runs too long. The arrays are unchanged then.
     */
    public boolean fit(double @NotNull [] x, double @NotNull [] y, boolean @NotNull [] onCurve, int start, int end, int @NotNull [] contourEnds, int firstContour, int contourCount, @NotNull FontTable code, boolean composite) {
        GlyphZone zone = this.points.glyph;
        int count = end - start;
        zone.resize(count, contourCount);
        int scale = composite ? 1 << 16 : this.scale;
        for (int i = 0; i < count; i++) {
            zone.unscaledX[i] = (int) Math.round(x[start + i]);
            zone.unscaledY[i] = (int) Math.round(y[start + i]);
            zone.originalX[i] = FixedMath.multiply16(zone.unscaledX[i], scale);
            zone.originalY[i] = FixedMath.multiply16(zone.unscaledY[i], scale);
            zone.x[i] = zone.originalX[i];
            zone.y[i] = zone.originalY[i];
            zone.onCurve[i] = onCurve[start + i];
        }
        for (int i = 0; i < contourCount; i++) zone.contourEnds[i] = contourEnds[firstContour + i] - 1 - start;
        // Glyphs start and end at whole pixels
        for (int i = count - PHANTOM_POINTS; i < count; i++) {
            zone.x[i] = zone.x[i] + 32 & -64;
            zone.y[i] = zone.y[i] + 32 & -64;
        }
        if (code.length() > 0 && !this.run(code, scale)) return false;
        for (int i = 0; i < count; i++) {
            x[start + i] = zone.x[i];
            y[start + i] = zone.y[i];
            onCurve[start + i] = zone.onCurve[i];
        }
        return true;
    }

    private boolean run(@NotNull FontTable code, int scale) {
        this.points.state = new GraphicsState();
        // The font can ask for the default settings
        if ((this.fontState.instructionControl & 2) == 0) this.points.state.copyLastingSettings(this.fontState);
        System.arraycopy(this.fontStorage, 0, this.interpreter.getStorage(), 0, this.fontStorage.length);
        System.arraycopy(this.fontControlValues, 0, this.interpreter.getControlValues(), 0, this.fontControlValues.length);
        this.points.scale = scale;
        try {
            this.interpreter.run(code);
            return true;
        } catch (InvalidProgramException ex) {
            return false;
        }
    }

}
