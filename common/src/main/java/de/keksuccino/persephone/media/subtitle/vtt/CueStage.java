package de.keksuccino.persephone.media.subtitle.vtt;

import de.keksuccino.persephone.media.subtitle.raster.Canvas;
import de.keksuccino.persephone.media.subtitle.vtt.css.CueStyle;
import de.keksuccino.persephone.media.subtitle.vtt.css.StyleResolver;
import de.keksuccino.persephone.media.subtitle.vtt.css.Viewport;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttCue;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttRegion;
import de.keksuccino.persephone.media.subtitle.vtt.layout.CueLayout;
import de.keksuccino.persephone.media.subtitle.vtt.layout.CuePlacer;
import de.keksuccino.persephone.media.subtitle.vtt.paint.CuePainter;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Everything that is on the screen (section 7.1 of the WebVTT specification): which cues there are, where they are, and how they look. Belongs to one size of the canvas.<br><br>
 *
 * A cue keeps its place until it disappears. New ones have to find a place around the ones that are there already. So the same time can look different, depending on what was visible before it.
 */
final class CueStage {

    /** How many cues can be visible at the same time, and how many characters they can have together. Nobody can read more than this, but broken files can have it, and finding a place for all of them would take too long. */
    private static final int MAX_CUES = 2000;
    private static final int MAX_CHARACTERS = 1 << 18;

    private final StyleResolver styles;
    private final boolean usesTime;
    private final CueLayout layout;
    private final CuePainter painter;
    private final CuePlacer placer = new CuePlacer();
    /** The area that cues get placed in, and its position on the canvas in pixels. */
    private final Viewport viewport;
    private final int x;
    private final int y;

    private List<VttCue> cues = List.of();
    /** The ones in {@link #cues} that have a place, in the same order. */
    private Map<VttCue, VisibleCue> visible = new IdentityHashMap<>();
    /** The same cues that aren't in a region, in the order in which they get drawn. */
    private final List<VisibleCue> free = new ArrayList<>();
    /** Only the ones that have a cue. */
    private final Map<VttRegion, VisibleRegion> regions = new LinkedHashMap<>();

    /**
     * @param viewport The area that all cues get placed in.
     * @param x The position of this area on the canvas in pixels.
     * @param usesTime If the styles depend on the time.
     */
    CueStage(@NotNull StyleResolver styles, boolean usesTime, @NotNull CueLayout layout, @NotNull CuePainter painter, @NotNull Viewport viewport, int x, int y) {
        this.styles = styles;
        this.usesTime = usesTime;
        this.layout = layout;
        this.painter = painter;
        this.viewport = viewport;
        this.x = x;
        this.y = y;
    }

    /**
     * Brings everything to a time.
     *
     * @param cues All cues that are visible at this time, in the order in which they look for their place. The same list as in the last call if nothing has changed.
     * @param time In milliseconds.
     */
    void update(@NotNull List<VttCue> cues, long time) {
        this.styles.nextFrame();
        if (cues != this.cues) this.setCues(cues, time);
        if (!this.usesTime) return;
        for (VisibleCue cue : this.visible.values()) {
            if (!cue.hasStylesAt(time)) this.setStyles(cue, this.styles.resolve(cue.getCue(), this.getRegionStyle(cue.getCue()), time), time);
        }
    }

    private void setCues(@NotNull List<VttCue> cues, long time) {
        this.cues = cues;
        Map<VttCue, VisibleCue> before = this.visible;
        this.visible = new IdentityHashMap<>();
        List<VttCue> added = new ArrayList<>();
        for (VttCue cue : cues) {
            VisibleCue visible = before.remove(cue);
            if (visible != null) {
                this.visible.put(cue, visible);
            } else {
                added.add(cue);
            }
        }
        if (!before.isEmpty()) added.removeIf(cue -> this.continueCue(cue, before));
        for (VisibleCue over : before.values()) this.remove(over);
        this.addCues(added, time);
    }

    /**
     * Looks if a new cue is the next part of one that just ended, and gives it the same place then.
     *
     * @param ended The ones that ended. The one that goes on gets removed.
     */
    private boolean continueCue(@NotNull VttCue cue, @NotNull Map<VttCue, VisibleCue> ended) {
        for (VisibleCue visible : ended.values()) {
            VttCue last = visible.getCue();
            if (!last.isContinuedBy(cue)) continue;
            ended.remove(last);
            visible.continueWith(cue);
            this.visible.put(cue, visible);
            return true;
        }
        return false;
    }

    private void remove(@NotNull VisibleCue cue) {
        this.free.remove(cue);
        VttRegion region = cue.getCue().getSettings().region();
        if (region == null) return;
        VisibleRegion visibleRegion = this.regions.get(region);
        visibleRegion.remove(cue);
        if (visibleRegion.isEmpty()) this.regions.remove(region);
    }

    private void addCues(@NotNull List<VttCue> cues, long time) {
        if (cues.isEmpty()) return;
        int characters = 0;
        for (VttCue cue : this.visible.keySet()) characters += cue.getTextLength();
        List<VttCue> accepted = new ArrayList<>(cues.size());
        for (VttCue cue : cues) {
            characters += cue.getTextLength();
            if ((characters > MAX_CHARACTERS) || ((this.visible.size() + accepted.size()) >= MAX_CUES)) break;
            accepted.add(cue);
        }
        // The regions come first, because all other cues have to stay outside of their boxes
        for (VttCue cue : accepted) {
            if (cue.getSettings().region() != null) this.addToRegion(cue, cue.getSettings().region(), time);
        }
        this.placer.begin((int) this.viewport.width(), (int) this.viewport.height());
        for (VisibleRegion region : this.regions.values()) region.reserve(this.placer, this.x, this.y);
        for (VisibleCue cue : this.free) this.placer.add(cue.getPlaced());
        for (VttCue cue : accepted) {
            if (cue.getSettings().region() != null) continue;
            VisibleCue visible = this.create(cue, null, this.viewport, time);
            this.placer.place(visible.getPlaced());
            this.free.add(visible);
        }
    }

    private void addToRegion(@NotNull VttCue cue, @NotNull VttRegion region, long time) {
        VisibleRegion visibleRegion = this.regions.get(region);
        if (visibleRegion == null) {
            visibleRegion = new VisibleRegion(region, this.styles.resolve(region), this.layout.getLineHeight(this.styles.getNormal()), this.viewport, this.x, this.y);
            this.regions.put(region, visibleRegion);
        }
        visibleRegion.add(this.create(cue, visibleRegion.getStyle(), visibleRegion.getViewport(), time));
    }

    @NotNull
    private VisibleCue create(@NotNull VttCue cue, @Nullable CueStyle region, @NotNull Viewport area, long time) {
        CueStyle[] styles = this.styles.resolve(cue, region, time);
        VisibleCue visible = new VisibleCue(this.layout.layout(cue, styles, area));
        this.setStyles(visible, styles, time);
        this.visible.put(cue, visible);
        return visible;
    }

    private void setStyles(@NotNull VisibleCue visible, @NotNull CueStyle @NotNull [] styles, long time) {
        visible.setStyles(styles, this.usesTime ? time : Long.MIN_VALUE, this.usesTime ? visible.getCue().getNextStyleChange(time) : Long.MAX_VALUE);
    }

    @Nullable
    private CueStyle getRegionStyle(@NotNull VttCue cue) {
        VttRegion region = cue.getSettings().region();
        return (region != null) ? this.regions.get(region).getStyle() : null;
    }

    /**
     * How long everything stays the same after the time of the last {@link #update} if no cue appears or disappears, in milliseconds. The given time itself if every frame is different.
     */
    long getUnchangedUntil(long time) {
        long end = Long.MAX_VALUE;
        for (VisibleRegion region : this.regions.values()) end = Math.min(end, region.getUnchangedUntil(time));
        if (this.usesTime) {
            for (VisibleCue cue : this.visible.values()) end = Math.min(end, cue.getStylesEnd());
        }
        return end;
    }

    /**
     * Draws everything at the time of the last {@link #update}.
     */
    void draw(@NotNull Canvas canvas, long time) {
        for (VisibleRegion region : this.regions.values()) region.prepare(this.painter, time);
        for (VisibleRegion region : this.regions.values()) region.draw(this.painter, canvas);
        for (VisibleCue cue : this.free) {
            if (!cue.getPlaced().isVisible()) continue;
            int x = this.x + cue.getPlaced().getX();
            int y = this.y + cue.getPlaced().getY();
            cue.prepare(this.painter, x, y, 0);
            cue.draw(canvas, x, y);
        }
    }

}
