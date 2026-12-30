package de.keksuccino.persephone.media.subtitle.ass;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import de.keksuccino.persephone.media.subtitle.SubtitleRenderer;
import de.keksuccino.persephone.media.subtitle.ass.script.AssEvent;
import de.keksuccino.persephone.media.subtitle.ass.script.AssScript;
import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import de.keksuccino.persephone.media.subtitle.glyph.GlyphMasks;
import de.keksuccino.persephone.media.subtitle.glyph.MaskBudget;
import de.keksuccino.persephone.media.subtitle.glyph.SegmentComposer;
import de.keksuccino.persephone.media.subtitle.glyph.ShapeCache;
import de.keksuccino.persephone.media.subtitle.glyph.ShapePainter;
import de.keksuccino.persephone.media.subtitle.raster.Canvas;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

/**
 * Draws the subtitles of a script in the format Advanced SubStation Alpha (ASS), and everything else that got turned into such a script.<br><br>
 *
 * How a frame gets made: {@link de.keksuccino.persephone.media.subtitle.ass.script.AssEvents} finds the visible events, {@link EventRenderer} brings each of them to its state at that time, {@link CollisionResolver} moves dialogue
 * that covers other dialogue, and {@link EventDrawer} draws all of them on a {@link Canvas}, which turns them into images. There is no specification of the format that is exact enough. What counts for all details is how scripts look
 * in common players.
 */
public final class AssRenderer implements SubtitleRenderer {

    private static final long NANOS_PER_MILLI = 1_000_000L;
    /** Memory for the masks of single glyphs and of finished segments that get kept for later, in bytes. */
    private static final long GLYPH_MASK_MEMORY = 32L << 20;
    private static final long SEGMENT_MASK_MEMORY = 32L << 20;
    /** Memory for the masks of everything that's visible at the same time. */
    private static final long VISIBLE_MASK_MEMORY = 256L << 20;

    private final AssScript script;
    private final ShapeCache shapes = new ShapeCache();
    private final GlyphMasks glyphMasks = new GlyphMasks(GLYPH_MASK_MEMORY);
    private final SegmentComposer composer = new SegmentComposer(SEGMENT_MASK_MEMORY);
    private final MaskBudget budget = new MaskBudget(VISIBLE_MASK_MEMORY);
    private final EventRenderer eventRenderer;
    private final CollisionResolver collisions = new CollisionResolver();
    private final Canvas canvas = new Canvas();
    private final EventDrawer drawer;
    private boolean usesBars = true;
    /** Null before the first frame, and when everything has to be calculated again. */
    @Nullable
    private SubtitleCanvas screen;
    private ScreenGeometry geometry;

    /** The visible events of the last frame, in the order they get drawn. */
    private List<AssEvent> events = List.of();
    private final List<VisibleEvent> visible = new ArrayList<>();
    private final HashMap<AssEvent, VisibleEvent> visibleByEvent = new HashMap<>();
    /** Objects of events that are over. */
    private final ArrayList<VisibleEvent> unused = new ArrayList<>();
    private List<SubtitleImage> images = List.of();
    /** The last frame looks the same from here until {@link #imagesEnd}, which isn't included. In milliseconds. */
    private long imagesStart;
    private long imagesEnd;

    /**
     * @param fonts Must already contain the fonts of the video. The ones of the script get added here.
     */
    public AssRenderer(@NotNull AssScript script, @NotNull SubtitleFonts fonts) {
        this.script = script;
        script.getFonts().forEach(fonts::add);
        this.eventRenderer = new EventRenderer(script, fonts, new SegmentPainter(new ShapePainter(this.shapes, this.glyphMasks, this.composer)), this.budget);
        this.drawer = new EventDrawer(this.eventRenderer, this.shapes, this.glyphMasks, this.canvas);
    }

    /**
     * @param usesBars If dialogue can use the bars next to the video, and stays completely visible when parts of the video are cut off. Signs always stay at their place in the video. True by default.
     */
    public void setUsesBars(boolean usesBars) {
        if (this.usesBars != usesBars) this.screen = null;
        this.usesBars = usesBars;
    }

    @Override
    public void add(byte @NotNull [] data, int offset, int size, long time, long duration) {
        this.script.addPacket(data, offset, size, toMillis(time), Math.max(0L, toMillis(duration)));
    }

    @Override
    @NotNull
    public List<SubtitleImage> render(long time, @NotNull SubtitleCanvas canvas) {
        if (!canvas.equals(this.screen)) this.setScreen(canvas);
        long millis = toMillis(time);
        List<AssEvent> events = this.script.getEvents().getVisible(millis);
        if ((events == this.events) && (millis >= this.imagesStart) && (millis < this.imagesEnd)) return this.images;
        if (events != this.events) this.setEvents(events);

        this.shapes.nextFrame();
        this.glyphMasks.nextFrame();
        this.composer.nextFrame();
        this.budget.nextFrame();
        this.imagesStart = Long.MIN_VALUE;
        this.imagesEnd = Long.MAX_VALUE;
        if (this.geometry != null) {
            for (VisibleEvent event : this.visible) {
                this.eventRenderer.update(event, millis);
                this.imagesStart = Math.max(this.imagesStart, event.state.validFrom);
                this.imagesEnd = Math.min(this.imagesEnd, event.state.validUntil);
            }
            this.collisions.resolve(this.visible);
        }
        this.canvas.begin(canvas.width(), canvas.height());
        if (this.geometry != null) {
            for (VisibleEvent event : this.visible) {
                if (!event.isEmpty()) this.drawer.draw(event, this.geometry);
            }
        }
        this.images = this.canvas.finish();
        return this.images;
    }

    /**
     * Everything depends on the size of the screen, so all events have to start from the beginning.
     */
    private void setScreen(@NotNull SubtitleCanvas screen) {
        this.screen = screen;
        this.geometry = ScreenGeometry.isUsable(screen) ? new ScreenGeometry(screen, this.script, this.usesBars) : null;
        if (this.geometry != null) this.eventRenderer.setScreen(this.geometry, screen.bt709());
        this.glyphMasks.clear();
        this.composer.clear();
        for (VisibleEvent event : this.visible) event.reset(event.event);
        this.imagesStart = Long.MAX_VALUE;
    }

    /**
     * Keeps what is there for events that still are visible.
     */
    private void setEvents(@NotNull List<AssEvent> events) {
        this.events = events;
        this.visible.clear();
        for (AssEvent event : events) {
            VisibleEvent visible = this.visibleByEvent.remove(event);
            if (visible == null) {
                visible = this.unused.isEmpty() ? new VisibleEvent(this.shapes) : this.unused.remove(this.unused.size() - 1);
                visible.reset(event);
            }
            this.visible.add(visible);
        }
        // Only the ones that are over are left
        for (VisibleEvent visible : this.visibleByEvent.values()) {
            visible.release();
            this.unused.add(visible);
        }
        this.visibleByEvent.clear();
        for (VisibleEvent visible : this.visible) this.visibleByEvent.put(visible.event, visible);
    }

    @Override
    public long getUnchangedUntil(long time) {
        long millis = toMillis(time);
        long end = this.script.getEvents().getNextChange(millis);
        List<AssEvent> events = this.script.getEvents().getVisible(millis);
        if ((events == this.events) && (millis >= this.imagesStart) && (millis < this.imagesEnd)) {
            end = Math.min(end, this.imagesEnd);
        } else {
            for (AssEvent event : events) {
                if ((event.getEffect() != null) || event.getLine().isAnimated()) return time;
            }
        }
        return (end == Long.MAX_VALUE) ? Long.MAX_VALUE : Math.max(time, (end * NANOS_PER_MILLI) - (NANOS_PER_MILLI / 2));
    }

    /**
     * Scripts have times in milliseconds, so the time of a frame gets rounded to the next one.
     */
    private static long toMillis(long nanos) {
        return Math.floorDiv(nanos + (NANOS_PER_MILLI / 2), NANOS_PER_MILLI);
    }

    @Override
    public void close() {
        this.shapes.clear();
        this.glyphMasks.clear();
        this.composer.clear();
        this.events = List.of();
        this.visible.clear();
        this.visibleByEvent.clear();
        this.unused.clear();
        this.images = List.of();
        this.screen = null;
    }

}
