package de.keksuccino.persephone.media.subtitle.vtt;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import de.keksuccino.persephone.media.subtitle.SubtitleRenderer;
import de.keksuccino.persephone.media.subtitle.font.SubtitleFonts;
import de.keksuccino.persephone.media.subtitle.glyph.GlyphMasks;
import de.keksuccino.persephone.media.subtitle.glyph.SegmentComposer;
import de.keksuccino.persephone.media.subtitle.glyph.ShapeCache;
import de.keksuccino.persephone.media.subtitle.raster.Canvas;
import de.keksuccino.persephone.media.subtitle.srt.SubtitleStyle;
import de.keksuccino.persephone.media.subtitle.vtt.css.NormalStyle;
import de.keksuccino.persephone.media.subtitle.vtt.css.StyleResolver;
import de.keksuccino.persephone.media.subtitle.vtt.css.StyleSheet;
import de.keksuccino.persephone.media.subtitle.vtt.css.Viewport;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttCue;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttFile;
import de.keksuccino.persephone.media.subtitle.vtt.layout.CueLayout;
import de.keksuccino.persephone.media.subtitle.vtt.paint.CuePainter;
import de.keksuccino.persephone.media.subtitle.vtt.paint.FrameBudget;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;

/**
 * Draws WebVTT subtitles like a web browser that follows the specification.<br><br>
 *
 * How a frame gets made: {@link VttFile} finds the visible cues, {@link CueStage} gives new ones a style, a layout and a place, and {@link CuePainter} turns each of them into a list of masks and rectangles for the {@link Canvas}. Nothing of that has
 * to happen again as long as the same cues are visible.
 */
public final class VttRenderer implements SubtitleRenderer {

    private static final long NANOS_PER_MILLI = 1_000_000L;
    /** Memory for the masks of single glyphs and of finished texts that get kept for later, in bytes. */
    private static final long GLYPH_MASK_MEMORY = 16L << 20;
    private static final long TEXT_MASK_MEMORY = 16L << 20;

    private final VttFile file;
    private final SubtitleFonts fonts;
    @Nullable
    private final SubtitleStyle style;
    private final ShapeCache shapes = new ShapeCache();
    private final GlyphMasks glyphMasks = new GlyphMasks(GLYPH_MASK_MEMORY);
    private final SegmentComposer composer = new SegmentComposer(TEXT_MASK_MEMORY);
    private final FrameBudget budget = new FrameBudget();
    private final Canvas canvas = new Canvas();
    private final CueLayout layout;
    private final CuePainter painter;
    /** NULL until the first cue needs it. */
    @Nullable
    private StyleSheet styleSheet;
    @Nullable
    private SubtitleCanvas screen;
    /** NULL until something is visible on the current {@link #screen}. */
    @Nullable
    private CueStage stage;

    private List<VttCue> cues = List.of();
    private List<SubtitleImage> images = List.of();
    /** The last frame looks the same from here until {@link #imagesEnd}, which isn't included. In milliseconds. */
    private long imagesStart = Long.MAX_VALUE;
    private long imagesEnd;

    /**
     * @param fonts Must already contain the fonts of the video.
     * @param style NULL for the look of web browsers.
     */
    public VttRenderer(@NotNull VttFile file, @NotNull SubtitleFonts fonts, @Nullable SubtitleStyle style) {
        this.file = file;
        this.fonts = fonts;
        this.style = style;
        this.layout = new CueLayout(fonts);
        this.painter = new CuePainter(this.shapes, this.glyphMasks, this.composer, this.budget);
    }

    @Override
    public void add(byte @NotNull [] data, int offset, int size, long time, long duration) {
        // Rounding both ends lets the parts of a cue still follow each other without a gap
        long start = toMillis(time);
        this.file.addPacket(data, offset, size, start, (duration > 0L) ? Math.max(1L, toMillis(time + duration) - start) : 0L);
    }

    @Override
    @NotNull
    public List<SubtitleImage> render(long time, @NotNull SubtitleCanvas canvas) {
        if (!canvas.equals(this.screen)) this.setScreen(canvas);
        long millis = toMillis(time);
        List<VttCue> cues = this.file.getActive(millis);
        if ((cues == this.cues) && (millis >= this.imagesStart) && (millis < this.imagesEnd)) return this.images;
        this.cues = cues;
        this.imagesStart = millis;
        this.imagesEnd = Long.MAX_VALUE;
        if ((this.stage == null) && !cues.isEmpty()) this.stage = this.createStage(canvas);

        this.shapes.nextFrame();
        this.glyphMasks.nextFrame();
        this.composer.nextFrame();
        this.budget.nextFrame();
        this.canvas.begin(canvas.width(), canvas.height());
        if (this.stage != null) {
            this.stage.update(cues, millis);
            this.stage.draw(this.canvas, millis);
            this.imagesEnd = Math.max(millis + 1L, this.stage.getUnchangedUntil(millis));
        }
        this.images = this.canvas.finish();
        return this.images;
    }

    private void setScreen(@NotNull SubtitleCanvas screen) {
        this.screen = screen;
        this.stage = null;
        this.glyphMasks.clear();
        this.composer.clear();
        this.imagesStart = Long.MAX_VALUE;
    }

    /**
     * @return NULL if there is nothing to draw on.
     */
    @Nullable
    private CueStage createStage(@NotNull SubtitleCanvas canvas) {
        if ((canvas.width() <= 0) || (canvas.height() <= 0) || (canvas.videoWidth() <= 0) || (canvas.videoHeight() <= 0)) return null;
        if (this.styleSheet == null) this.styleSheet = new StyleSheet(this.file.getStyleSheets());
        int margin = 0;
        Viewport viewport = new Viewport(canvas.width(), canvas.height());
        NormalStyle normal = NormalStyle.ofBrowser(viewport);
        if (this.style != null) {
            // The same size as for all other formats: the height of the video if it fits completely, without the bars around it
            double scale = Math.min(canvas.height(), ((double) canvas.width() * canvas.videoHeight()) / canvas.videoWidth()) / SubtitleStyle.HEIGHT;
            margin = (int) Math.round(Math.max(0, this.style.margin()) * scale);
            normal = NormalStyle.of(this.style, scale, this.fonts);
        }
        int width = canvas.width() - (2 * margin);
        int height = canvas.height() - (2 * margin);
        if ((width <= 0) || (height <= 0)) return null;
        this.painter.setCanvas(canvas.width(), canvas.height());
        return new CueStage(new StyleResolver(this.styleSheet, viewport, normal), this.styleSheet.usesTime(), this.layout, this.painter, new Viewport(width, height), margin, margin);
    }

    @Override
    public long getUnchangedUntil(long time) {
        long millis = toMillis(time);
        List<VttCue> cues = this.file.getActive(millis);
        long end = this.file.getNextChange(millis);
        if ((cues == this.cues) && (millis >= this.imagesStart) && (millis < this.imagesEnd)) {
            end = Math.min(end, this.imagesEnd);
        } else if (!cues.isEmpty()) {
            // Nobody knows yet if something of it is animated
            return time;
        }
        return (end == Long.MAX_VALUE) ? Long.MAX_VALUE : Math.max(time, (end * NANOS_PER_MILLI) - (NANOS_PER_MILLI / 2));
    }

    /**
     * Files have times in milliseconds, so the time of a frame gets rounded to the next one.
     */
    private static long toMillis(long nanos) {
        return Math.floorDiv(nanos + (NANOS_PER_MILLI / 2), NANOS_PER_MILLI);
    }

    @Override
    public void close() {
        this.shapes.clear();
        this.glyphMasks.clear();
        this.composer.clear();
        this.stage = null;
        this.screen = null;
        this.cues = List.of();
        this.images = List.of();
        this.imagesStart = Long.MAX_VALUE;
    }

}
