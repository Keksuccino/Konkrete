package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import de.keksuccino.persephone.media.subtitle.SubtitleRenderer;
import de.keksuccino.persephone.media.video.container.Packet;
import de.keksuccino.persephone.media.video.container.TrackType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.IntBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;

/**
 * Subtitles that only exist as numbers, and the texture they go to. Every line is a rectangle whose pixels all have the number of the line, so tests can see which ones are visible. The renderer uses its memory again as soon as it's
 * allowed to, so reading old images too late gets noticed.
 */
final class SubtitleSimulation implements SubtitleSink {

    private static final int MIN_WIDTH = 40;
    /** For how many frames the GPU still reads the memory of an update. */
    private static final int GPU_FRAMES = 2;

    final List<Line> lines;
    final SubtitleWorker.Opener opener = this::open;
    /** What gets requested in the next frame. */
    SubtitleCanvas canvas = createCanvas(0);
    /** How much later the time of the lines is than the one of the video, in microseconds. */
    long offset;
    /** The packets up to this time are downloaded, in microseconds. Nothing can get opened before 0. */
    long downloaded = Long.MAX_VALUE;
    /** If a reader wanted something that isn't downloaded yet. */
    boolean waitingForDownload;
    /** Lets reading more packets fail. */
    @Nullable
    IOException readingProblem;
    @Nullable
    RuntimeException drawingProblem;
    /** Lines that are in the video, but only get known through packets. If it's false, the renderer knows all of them from the start. */
    boolean packets = true;
    int openReaders;
    int openings;
    int seeks;
    int reads;
    int discards;
    /** How many lines the renderer knew after the last time it discarded some. */
    int keptLines;
    int draws;
    int uploads;
    int uploadedPixels;
    /** How many updates can wait before there is no memory for more. */
    int memory = 8;
    /** How long the renderer needs for everything that isn't empty. */
    long drawingNanos = 2_000_000L;
    /** Lets this time pass. */
    Runnable drawingTime = () -> {};
    /** If every single frame has to be right. */
    boolean inTime = true;
    private final SubtitleQueue<int[]> queue = new SubtitleQueue<>();
    private int waiting;
    /** How many updates every one of the last frames had. */
    private final ArrayDeque<Integer> uploadsOfFrames = new ArrayDeque<>();
    private int[] texture = new int[0];
    @Nullable
    private SubtitleCanvas textureCanvas;

    SubtitleSimulation(@NotNull Line... lines) {
        this.lines = List.of(lines);
    }

    /**
     * @param size 0 is large enough for all lines.
     */
    @NotNull
    static SubtitleCanvas createCanvas(int size) {
        return new SubtitleCanvas(MIN_WIDTH + size, 20 + size, 40, 20);
    }

    /**
     * @param start In microseconds.
     * @param moving If the line moves one pixel to the right after every 40 milliseconds, up to the edge of the canvas.
     */
    record Line(int number, long start, long end, int x, int y, int width, int height, boolean moving) {

        private int getX(long time) {
            return this.moving ? (int) Math.min(this.x + ((time - this.start) / 40_000L), MIN_WIDTH - this.width) : this.x;
        }

    }

    @NotNull
    SubtitleReader open(@NotNull BooleanSupplier cancelled) throws IOException {
        this.checkDownload(0L);
        this.openReaders++;
        this.openings++;
        return new Reader();
    }

    /**
     * Real readers wait here until it's there or somebody cancels them. There is only one thread here, so they only get cancelled.
     */
    private void checkDownload(long time) throws IOException {
        if (this.downloaded >= time) return;
        this.waitingForDownload = true;
        throw new PacketReader.CancelledException("not loaded yet");
    }

    // -------- Texture --------

    @Override
    public boolean stage(@NotNull SubtitleMoment moment, @NotNull SubtitleUpdate update, @NotNull List<SubtitleImage> images) {
        int[] pixels = null;
        if (update.getSize() > 0) {
            if (this.waiting >= this.memory) return false;
            this.waiting++;
            pixels = new int[update.getSize()];
            // Old content of the memory must never get visible
            Arrays.fill(pixels, -1);
            update.write(images, IntBuffer.wrap(pixels));
        }
        this.queue.add(moment, update, pixels);
        return true;
    }

    /**
     * Shows what belongs to the moment.
     */
    void show(@NotNull SubtitleMoment moment) {
        if (this.uploadsOfFrames.size() >= GPU_FRAMES) this.waiting -= this.uploadsOfFrames.removeFirst();
        int memories = 0;
        for (SubtitleQueue.Entry<int[]> entry : this.queue.takeDue(moment, this.waiting >= this.memory, pixels -> this.waiting--)) {
            SubtitleUpdate update = entry.update();
            if (update.complete()) {
                this.textureCanvas = update.canvas();
                this.texture = new int[this.textureCanvas.width() * this.textureCanvas.height()];
            }
            int position = 0;
            for (SubtitleUpdate.Region region : update.regions()) {
                for (int y = 0; y < region.height(); y++) {
                    System.arraycopy(entry.memory(), position, this.texture, ((region.y() + y) * this.textureCanvas.width()) + region.x(), region.width());
                    position += region.width();
                }
            }
            if (entry.memory() != null) memories++;
            this.uploads++;
            this.uploadedPixels += position;
        }
        this.uploadsOfFrames.addLast(memories);
    }

    /**
     * Compares every pixel of the texture with what should be visible at the time.
     */
    void check(long time) {
        // After a change, the old size stays until the first subtitles in the new one are there
        SubtitleCanvas canvas = (this.textureCanvas != null) ? this.textureCanvas : this.canvas;
        int[] expected = new int[canvas.width() * canvas.height()];
        for (Line line : this.lines) {
            if ((time < line.start) || (time >= line.end)) continue;
            for (int y = line.y; y < (line.y + line.height); y++) {
                Arrays.fill(expected, (y * canvas.width()) + line.getX(time), (y * canvas.width()) + line.getX(time) + line.width, line.number);
            }
        }
        int[] visible = (this.texture.length == 0) ? new int[expected.length] : this.texture;
        if (!Arrays.equals(expected, visible)) throw new AssertionError("At " + time + " should be visible: " + describe(expected) + ", but it is: " + describe(visible));
    }

    @NotNull
    private static String describe(int[] pixels) {
        Map<Integer, Integer> counts = new TreeMap<>();
        for (int pixel : pixels) counts.merge(pixel, 1, Integer::sum);
        return counts.toString();
    }

    @Override
    public void clear() {
        this.queue.clear(pixels -> this.waiting--);
        this.texture = new int[0];
        this.textureCanvas = null;
    }

    // -------- Subtitles --------

    private final class Reader implements SubtitleReader {

        private final Renderer renderer = new Renderer();
        private int next = Integer.MAX_VALUE;

        @Override
        @NotNull
        public SubtitleRenderer getRenderer() {
            return this.renderer;
        }

        @Override
        @Nullable
        public Packet read() throws IOException {
            SubtitleSimulation.this.reads++;
            List<Line> lines = SubtitleSimulation.this.lines;
            if (!SubtitleSimulation.this.packets || (this.next >= lines.size())) return null;
            Line line = lines.get(this.next);
            if (SubtitleSimulation.this.readingProblem != null) throw SubtitleSimulation.this.readingProblem;
            SubtitleSimulation.this.checkDownload(line.start);
            byte[] data = {(byte) this.next++};
            return new Packet(TrackType.SUBTITLES, line.start * 1000L, (line.end - line.start) * 1000L, 0L, true, data, 0, 1);
        }

        @Override
        public void seek(long time) throws IOException {
            SubtitleSimulation.this.checkDownload(time / 1000L);
            SubtitleSimulation.this.seeks++;
            this.next = 0;
            while ((this.next < SubtitleSimulation.this.lines.size()) && ((SubtitleSimulation.this.lines.get(this.next).end * 1000L) <= time)) this.next++;
        }

        @Override
        public void close() {
            SubtitleSimulation.this.openReaders--;
        }

    }

    private final class Renderer implements SubtitleRenderer {

        private final boolean[] known = new boolean[SubtitleSimulation.this.lines.size()];
        private Map<Long, SubtitleImage> images = new HashMap<>();
        /** The images that only the call before the last one returned. */
        private final List<SubtitleImage> old = new ArrayList<>();

        private Renderer() {
            Arrays.fill(this.known, !SubtitleSimulation.this.packets);
        }

        @Override
        public void add(byte @NotNull [] data, int offset, int size, long time, long duration) {
            this.known[data[offset]] = true;
        }

        @Override
        @NotNull
        public List<SubtitleImage> render(long time, @NotNull SubtitleCanvas canvas) {
            SubtitleSimulation.this.draws++;
            if (SubtitleSimulation.this.drawingProblem != null) throw SubtitleSimulation.this.drawingProblem;
            for (SubtitleImage image : this.old) Arrays.fill(image.pixels(), -2);
            this.old.clear();
            Map<Long, SubtitleImage> newImages = new HashMap<>();
            List<SubtitleImage> result = new ArrayList<>();
            for (int i = 0; i < this.known.length; i++) {
                Line line = SubtitleSimulation.this.lines.get(i);
                if (!this.known[i] || ((time / 1000L) < line.start) || ((time / 1000L) >= line.end)) continue;
                int x = line.getX(time / 1000L);
                long key = (i * 1000L) + x;
                SubtitleImage image = this.images.get(key);
                if (image == null) {
                    int[] pixels = new int[(line.width * line.height) + 3];
                    Arrays.fill(pixels, line.number);
                    image = new SubtitleImage(x, line.y, line.width, line.height, pixels);
                }
                newImages.put(key, image);
                result.add(image);
            }
            for (Map.Entry<Long, SubtitleImage> entry : this.images.entrySet()) {
                if (!newImages.containsKey(entry.getKey())) this.old.add(entry.getValue());
            }
            this.images = newImages;
            if (!result.isEmpty()) SubtitleSimulation.this.drawingTime.run();
            return result;
        }

        @Override
        public long getUnchangedUntil(long time) {
            long result = Long.MAX_VALUE;
            for (int i = 0; i < this.known.length; i++) {
                Line line = SubtitleSimulation.this.lines.get(i);
                if (!this.known[i] || ((line.end * 1000L) <= time)) continue;
                if ((line.start * 1000L) > time) result = Math.min(result, line.start * 1000L);
                else result = Math.min(result, line.moving ? time : (line.end * 1000L));
            }
            return result;
        }

        @Override
        public boolean discardBefore(long time) {
            SubtitleSimulation.this.discards++;
            SubtitleSimulation.this.keptLines = 0;
            for (int i = 0; i < this.known.length; i++) {
                if ((SubtitleSimulation.this.lines.get(i).end * 1000L) <= time) this.known[i] = false;
                if (this.known[i]) SubtitleSimulation.this.keptLines++;
            }
            return true;
        }

        @Override
        public void close() {
        }

    }

}
