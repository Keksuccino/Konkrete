package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.ass.script.AssEffect;
import de.keksuccino.persephone.media.subtitle.ass.script.AssScript;
import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import de.keksuccino.persephone.media.subtitle.glyph.DrawArea;
import de.keksuccino.persephone.media.subtitle.glyph.MaskBudget;
import de.keksuccino.persephone.media.subtitle.glyph.SegmentFilter;
import de.keksuccino.persephone.media.subtitle.raster.Blur;
import org.jetbrains.annotations.NotNull;

/**
 * Brings events to the state they have at a certain time. Every step only happens again if something has changed that it depends on: finding the glyphs, giving them a size and a position, and drawing the masks. So something that
 * fades only gets new colors, and something that grows keeps its glyphs.
 */
final class EventRenderer {

    /** Border style with one box behind all lines together. It replaces the shadow. */
    static final int BOX_BEHIND_LINES = 4;

    private final AssScript script;
    private final TagInterpreter interpreter = new TagInterpreter();
    private final LineShaper shaper;
    private final SegmentPainter painter;
    private final MaskBudget budget;
    private final SegmentFilter filter = new SegmentFilter();
    private ScreenGeometry geometry;
    private boolean correctsColors;

    EventRenderer(@NotNull AssScript script, @NotNull SubtitleFonts fonts, @NotNull SegmentPainter painter, @NotNull MaskBudget budget) {
        this.script = script;
        this.shaper = new LineShaper(script, fonts);
        this.painter = painter;
        this.budget = budget;
    }

    /**
     * Changes the screen. All events have to be reset after that.
     *
     * @param bt709 If the video uses BT.709 with limited range.
     */
    void setScreen(@NotNull ScreenGeometry geometry, boolean bt709) {
        this.geometry = geometry;
        this.correctsColors = VideoColors.needsCorrection(this.script.getColorMatrix(), bt709);
    }

    /**
     * Brings an event to a time. Afterwards, everything in it is ready for the {@link EventDrawer}, except for {@link VisibleEvent#shift}, which comes from the {@link CollisionResolver}. Needs
     * {@link #setScreen(ScreenGeometry, boolean)} before.<br><br>
     *
     * <b>Has to be called for all visible events in every frame that gets drawn</b>, also if nothing has changed. The {@link MaskBudget} starts from 0 in every frame, so the memory of an event that
     * gets left out wouldn't count.
     *
     * @param time In milliseconds.
     */
    void update(@NotNull VisibleEvent visible, long time) {
        if (visible.isUpdated && visible.state.isValidAt(time)) {
            for (int i = 0; i < visible.layout.segmentCount; i++) this.countMasks(visible.painted[i]);
            return;
        }
        visible.swapStates();
        EventState state = visible.state;
        EventState previous = visible.previousState;
        this.interpreter.evaluate(visible.event, time, this.geometry, state);
        if (state.runCount > 0) {
            boolean sameGlyphs = visible.isUpdated && hasSameGlyphs(state, previous);
            if (!sameGlyphs) this.shaper.shape(visible.event.getLine().getCharacters(), state, visible.line);
            boolean sameLayout = sameGlyphs && hasSameSize(state, previous);
            if (!sameLayout) this.layout(visible);
            KaraokeTimer.apply(visible.layout, visible.line, state, visible.event.getStart(), time);
            visible.swapPlacements();
            visible.placement.place(visible.event, state, visible.layout, this.geometry);
            this.paint(visible, sameLayout && visible.placement.hasSamePlace(visible.previousPlacement));
        }
        visible.isUpdated = true;
    }

    /**
     * Both states belong to the same event, so they have the same runs.
     */
    private static boolean hasSameGlyphs(@NotNull EventState state, @NotNull EventState previous) {
        for (int i = 0; i < state.runCount; i++) {
            if ((state.runs[i].startsSegment != previous.runs[i].startsSegment) || !state.runs[i].style.hasSameGlyphs(previous.runs[i].style)) return false;
        }
        return true;
    }

    private static boolean hasSameSize(@NotNull EventState state, @NotNull EventState previous) {
        for (int i = 0; i < state.runCount; i++) {
            if (!state.runs[i].style.hasSameSize(previous.runs[i].style)) return false;
        }
        return true;
    }

    private void layout(@NotNull VisibleEvent visible) {
        EventScale scale = this.geometry.getScale(EventPlacement.isPlaced(visible.event));
        double maxWidth = EventPlacement.getMaxWidth(visible.event, visible.state, this.geometry);
        AssEffect effect = visible.event.getEffect();
        boolean scrolls = (effect != null) && effect.isBanner();
        visible.layout.layout(visible.line, visible.state, scale, this.geometry.aspect, maxWidth, visible.event.getLine().getWrapStyle(), this.script.isPlainText(), scrolls);
    }

    /**
     * @param samePlace If no glyph has moved or changed its size since the last update.
     */
    private void paint(@NotNull VisibleEvent visible, boolean samePlace) {
        EventScale scale = this.geometry.getScale(EventPlacement.isPlaced(visible.event));
        LineLayout layout = visible.layout;
        visible.preparePainted(layout.segmentCount);
        for (int i = 0; i < layout.segmentCount; i++) {
            Segment segment = layout.segments[i];
            PaintedSegment painted = visible.painted[i];
            if (segment.firstVisible < 0) {
                painted.hasMasks = false;
                painted.masks = null;
                continue;
            }
            int runIndex = visible.line.glyphs[segment.firstVisible].run;
            TextRun run = visible.state.runs[runIndex];
            this.setFilter(run, (segment.karaoke == KaraokeType.FILL) || (segment.karaoke == KaraokeType.BORDER), scale);
            if (!samePlace || !this.filter.isSame(painted.filter) || !run.style.hasSameShape(visible.previousState.runs[runIndex].style)) painted.hasMasks = false;
            painted.filter.copyFrom(this.filter);
            this.setColors(segment, run, visible.state.lastLook.borderStyle != BOX_BEHIND_LINES, painted);
            // Invisible things don't need masks, and most signs that fade in start invisible
            if (!painted.isVisible()) {
                painted.hasMasks = false;
                painted.masks = null;
                continue;
            }
            if (!painted.hasMasks) {
                // Collisions get resolved after this, and they can move something into the screen that was above or below it
                int reach = this.filter.getReach() + (visible.state.avoidsCollisions ? this.geometry.height : 0);
                this.painter.paint(segment, visible.line, run.style, visible.placement, this.geometry, scale, DrawArea.of(this.geometry.width, this.geometry.height, reach), painted);
            }
            this.countMasks(painted);
            if (painted.partlySung) painted.fillEdge = (int) Math.round((painted.leftEdge / 64.0) + ((segment.fillPosition / 64.0) * this.geometry.aspect));
        }
    }

    /**
     * Finds out what has to happen to the masks of a segment, and stores it in {@link #filter}.
     *
     * @param run The one of its first visible glyph.
     * @param karaokeHides If the kind of karaoke draws the text or the border partly or not at all.
     */
    private void setFilter(@NotNull TextRun run, boolean karaokeHides, @NotNull EventScale scale) {
        TextStyle style = run.style;
        SegmentFilter filter = this.filter;
        filter.box = style.borderStyle == 3;
        filter.hasBorder = (style.borderX != 0.0) || (style.borderY != 0.0);
        filter.hasShadow = (style.shadowX != 0.0) || (style.shadowY != 0.0);
        filter.fillsShadow = filter.hasShadow && (karaokeHides || ((style.primaryColor >>> 24) != 0xFF) || filter.box);
        // The shadow of invisible text without a border is invisible too
        if (!filter.hasBorder && !filter.fillsShadow) filter.hasShadow = false;
        boolean opaque = ((style.primaryColor >>> 24) == 0) && ((style.secondaryColor >>> 24) == 0) && (run.fade == 0);
        filter.fillsBorder = filter.box || (filter.hasBorder && opaque);
        filter.edgeBlur = style.edgeBlur;
        double deviationX = style.blur * scale.layoutX() * Blur.DEVIATION_PER_BLUR;
        double deviationY = style.blur * scale.layoutY() * Blur.DEVIATION_PER_BLUR;
        filter.setBlur(deviationX, deviationY);
        filter.setShadow(filter.hasShadow ? (style.shadowX * scale.borderX()) : 0.0, filter.hasShadow ? (style.shadowY * scale.borderY()) : 0.0, deviationX, deviationY);
    }

    /**
     * Has to happen for every visible segment in every frame. A segment that doesn't fit stays invisible until its look changes, because trying it again for every frame would take too long.
     */
    private void countMasks(@NotNull PaintedSegment painted) {
        if ((painted.masks != null) && !this.budget.accept(painted.masks)) painted.masks = null;
    }

    private void setColors(@NotNull Segment segment, @NotNull TextRun run, boolean drawsShadow, @NotNull PaintedSegment painted) {
        TextStyle style = run.style;
        int sung = this.getColor(segment.swapsColors ? style.secondaryColor : style.primaryColor, run.fade);
        int unsung = this.getColor(segment.swapsColors ? style.primaryColor : style.secondaryColor, run.fade);
        boolean sings = segment.karaoke != KaraokeType.NONE;
        painted.partlySung = sings && segment.partlySung;
        painted.textColor = (!sings || segment.sung || segment.partlySung) ? sung : unsung;
        painted.unsungColor = unsung;
        boolean hidesBorder = (segment.karaoke == KaraokeType.BORDER) && !segment.sung;
        painted.borderColor = hidesBorder ? 0 : this.getColor(style.borderColor, run.fade);
        painted.shadowColor = drawsShadow ? this.getColor(style.shadowColor, run.fade) : 0;
        // Without this, something with an invisible text and no border would count as visible
        if (!painted.filter.hasBorder && !painted.filter.box) painted.borderColor = 0;
        if (!painted.filter.hasShadow) painted.shadowColor = 0;
    }

    /**
     * Turns a color of a script into one for the canvas, and corrects it if the script and the video need that, see {@link VideoColors}.
     *
     * @param color 0xAABBGGRR, where an alpha of 0 is opaque and 255 is invisible.
     * @param fade Additional alpha, from 0 for no change to 255 for invisible. Only counts if it's positive.
     * @return 0xAABBGGRR, but the alpha is the other way around: 255 is opaque and 0 is invisible.
     */
    int getColor(int color, int fade) {
        int alpha = color >>> 24;
        if (fade > 0) alpha = (int) ((alpha - (((alpha * (long) fade) + 127) / 255)) + fade) & 0xFF;
        if (this.correctsColors) color = VideoColors.correct(color);
        return ((255 - alpha) << 24) | (color & 0xFFFFFF);
    }

}
