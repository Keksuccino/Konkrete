package de.keksuccino.persephone.media.subtitle.pgs;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import de.keksuccino.persephone.media.subtitle.SubtitleRenderer;
import de.keksuccino.persephone.media.subtitle.raster.PixelPool;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.util.CloseableUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Draws PGS subtitles (Presentation Graphic Stream), the images of Blu-ray discs.<br><br>
 *
 * A track consists of display sets. Each one describes the complete screen from its time on, but it can use images and colors of the ones before it, back to the start of its epoch. So for every time, the renderer goes through all
 * display sets from there on, which only means to remember where their images are. What is visible gets decoded and scaled once, and stays the same object until something changes.<br><br>
 *
 * Tracks of video files stay in memory with their compressed images. A ".sup" file only gets read where it's needed.
 */
public final class PgsRenderer implements SubtitleRenderer {

    /** If the end of a display set is this close to the next one, there is no pause between them. The times of video files aren't exact enough to tell. */
    private static final long MIN_PAUSE_NANOS = 100_000_000L;

    /** NULL if the display sets come from a video file. */
    @Nullable
    private final SupFile file;
    private final Timeline timeline;
    private boolean onlyForced;

    private final Epoch epoch = new Epoch();
    /** The last display set that is part of the {@link #epoch}, or -1. */
    private int epochIndex = -1;

    private final ImageCache imageCache = new ImageCache();
    private final PixelPool pool = new PixelPool();
    private final LayerDrawer drawer = new LayerDrawer();
    /** Counts up whenever something changes on the canvas, for the {@link #pool}. */
    private long drawCount;

    /** What the last call of {@link #render} returned, and what it was for. */
    private List<SubtitleImage> images = List.of();
    private List<LayerGroup> groups = List.of();
    @Nullable
    private DisplaySet shownSet;
    @Nullable
    private SubtitleCanvas shownCanvas;
    /** If the same display set can look different than in the last call. */
    private boolean changed;

    /**
     * For a track of a video file, which gives its packets to {@link #add}.
     */
    public PgsRenderer() {
        this.file = null;
        this.timeline = new Timeline();
    }

    private PgsRenderer(SupFile file, Timeline timeline) {
        this.file = file;
        this.timeline = timeline;
    }

    /**
     * Opens a complete ".sup" file. Goes through all of it once to find the display sets, and reads their images later when they are needed.
     *
     * @param source Belongs to the renderer from now on, also if this fails.
     * @throws de.keksuccino.persephone.media.video.VideoFormatException If there is nothing usable in the file.
     */
    @NotNull
    public static PgsRenderer open(@NotNull ByteSource source) throws IOException {
        SupFile file = new SupFile(source);
        try {
            return new PgsRenderer(file, file.readTimeline());
        } catch (IOException | RuntimeException ex) {
            CloseableUtils.closeAfterProblem(file, ex);
            throw ex;
        }
    }

    /**
     * If only the images get shown that are marked as forced. These are the ones that people need who understand the language of the video, for example the translations of signs. Many tracks have both kinds.
     */
    public void setOnlyForced(boolean onlyForced) {
        if (onlyForced != this.onlyForced) this.changed = true;
        this.onlyForced = onlyForced;
    }

    /**
     * {@inheritDoc}
     *
     * @param data One display set: its segments without the "PG" heads of ".sup" files. The data gets copied.
     */
    @Override
    public void add(byte @NotNull [] data, int offset, int size, long time, long duration) {
        if (size <= 0) return;
        int index = this.timeline.add(DisplaySet.ofPacket(Arrays.copyOfRange(data, offset, offset + size), time, duration));
        if (index < 0 || index > this.epochIndex) return;
        // What came after it can depend on it
        this.epochIndex = -1;
        this.changed = true;
    }

    @Override
    @NotNull
    public List<SubtitleImage> render(long time, @NotNull SubtitleCanvas canvas) {
        int index = this.timeline.find(time);
        if (index >= 0 && time >= this.getEnd(index)) index = -1;
        DisplaySet set = (index >= 0) ? this.timeline.get(index) : null;
        if (!this.changed && set == this.shownSet && canvas.equals(this.shownCanvas)) return this.images;
        this.drawCount++;
        this.groups = (index >= 0) ? this.createGroups(index, canvas) : List.of();
        SubtitleImage[] images = new SubtitleImage[this.groups.size()];
        for (int i = 0; i < images.length; i++) images[i] = this.groups.get(i).image;
        List<SubtitleImage> list = List.of(images);
        if (!list.equals(this.images)) this.images = list;
        this.imageCache.endFrame();
        this.pool.releaseUnused(this.drawCount);
        this.shownSet = set;
        this.shownCanvas = canvas;
        this.changed = false;
        return this.images;
    }

    @Override
    public long getUnchangedUntil(long time) {
        int index = this.timeline.find(time);
        long next = (index + 1 < this.timeline.size()) ? this.timeline.get(index + 1).time : Long.MAX_VALUE;
        long end = (index >= 0) ? this.getEnd(index) : Long.MAX_VALUE;
        return (time < end) ? Math.min(end, next) : next;
    }

    /**
     * Returns when a display set disappears, even if there is no other one that replaces it. That's {@link Long#MAX_VALUE} for nearly all of them, because the track normally has empty ones for that.
     */
    private long getEnd(int index) {
        DisplaySet set = this.timeline.get(index);
        if (set.duration <= 0 || set.duration > Long.MAX_VALUE - set.time) return Long.MAX_VALUE;
        long end = set.time + set.duration;
        return (index + 1 < this.timeline.size() && this.timeline.get(index + 1).time - end < MIN_PAUSE_NANOS) ? Long.MAX_VALUE : end;
    }

    /**
     * Brings the epoch to a display set.
     */
    private void moveTo(int index) {
        int epochStart = this.timeline.findState(index, Composition.EPOCH_START);
        if (this.epochIndex >= epochStart && this.epochIndex <= index) {
            this.apply(this.epochIndex + 1, index);
            return;
        }
        // Epochs can be long, so it's faster to start at the last point where everything gets repeated. In broken tracks, something can be missing there.
        int start = this.timeline.findState(index, Composition.ACQUISITION_POINT);
        this.epoch.clear();
        this.apply(start, index);
        if (start > epochStart && !this.epoch.isComplete()) {
            this.epoch.clear();
            this.apply(epochStart, index);
        }
    }

    private void apply(int start, int end) {
        for (int i = start; i <= end; i++) {
            try {
                this.epoch.apply(this.timeline.get(i).getData());
            } catch (IOException ignored) {
                // Subtitles that can't get read are missing, like broken ones
            }
        }
        this.epochIndex = end;
    }

    /**
     * Draws everything that is visible in a display set. Takes the images of the last call where nothing changed.
     */
    private List<LayerGroup> createGroups(int index, SubtitleCanvas canvas) {
        this.moveTo(index);
        Composition composition = this.epoch.getComposition();
        int[] palette = this.epoch.getPalette();
        if (composition == null || palette == null || composition.elements().isEmpty()) return List.of();
        if (canvas.width() <= 0 || canvas.height() <= 0 || canvas.videoWidth() <= 0 || canvas.videoHeight() <= 0) return List.of();
        FrameGeometry geometry = FrameGeometry.of(composition, canvas);
        int[] colors = new int[256];
        PaletteColors.convert(palette, geometry.frameHeight(), colors);
        List<Layer> layers = this.createLayers(composition, colors, geometry);
        // Can also move the layers
        geometry = LayerFitter.fit(layers, geometry, canvas);
        List<LayerGroup> groups = LayerGroup.create(layers, colors, geometry, canvas);
        for (LayerGroup group : groups) this.updateImage(group);
        return groups;
    }

    private List<Layer> createLayers(Composition composition, int[] colors, FrameGeometry geometry) {
        List<Layer> layers = new ArrayList<>();
        for (Composition.Element element : composition.elements()) {
            GraphicsObject object = this.epoch.getObject(element.object());
            if (object == null || (this.onlyForced && !element.forced())) continue;
            IndexedImage image = this.imageCache.get(object);
            Composition.Crop crop = element.crop();
            int sourceX = (crop != null) ? crop.x() : 0;
            int sourceY = (crop != null) ? crop.y() : 0;
            // Also cuts off what is outside of the frame
            int width = Math.min(image.width - sourceX, geometry.frameWidth() - element.x());
            int height = Math.min(image.height - sourceY, geometry.frameHeight() - element.y());
            if (crop != null) {
                width = Math.min(width, crop.width());
                height = Math.min(height, crop.height());
            }
            if (width > 0 && height > 0) image.addLayers(layers, sourceX, sourceY, element.x(), element.y(), width, height, colors);
        }
        return layers;
    }

    private void updateImage(LayerGroup group) {
        for (LayerGroup last : this.groups) {
            if (!group.isSame(last)) continue;
            group.image = last.image;
            group.buffer = last.buffer;
            group.buffer.lastFrame = this.drawCount;
            return;
        }
        int width = group.getTargetWidth();
        int height = group.getTargetHeight();
        group.buffer = this.pool.acquire(width * height, this.drawCount);
        this.drawer.draw(group, group.buffer.pixels);
        group.image = new SubtitleImage(group.targetLeft, group.targetTop, width, height, group.buffer.pixels);
    }

    @Override
    public boolean discardBefore(long time) {
        // Of files, only the positions of the display sets are in memory
        if (this.file != null) return false;
        // What is visible at the time can be much older, so everything from the last independent display set on has to stay
        int start = this.timeline.findState(this.timeline.find(time), Composition.ACQUISITION_POINT);
        if (start <= 0) return false;
        this.timeline.removeBefore(start);
        this.epochIndex = Math.max(-1, this.epochIndex - start);
        return true;
    }

    @Override
    public void close() {
        this.timeline.clear();
        this.epoch.clear();
        this.epochIndex = -1;
        this.changed = true;
        if (this.file != null) this.file.close();
    }

}
