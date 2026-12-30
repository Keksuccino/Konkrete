package de.keksuccino.persephone.media.video.player.loop;

import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.grain.FilmGrainParams;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * All pictures of a loop, in the memory. {@link LoopRecorder} fills it, and {@link LoopReplay} makes the pictures out of it again. Every picture consists of the differences to the one before it, except for the first
 * one, which has everything. So reading always starts at the first picture and goes on from there. {@link BlockRows} has the format of the pixels.<br><br>
 *
 * The data is in chunks that get allocated one by one, because nobody knows how much memory a video needs, and garbage collectors have trouble with huge arrays. A row of blocks never gets split between two chunks. If
 * a chunk doesn't have enough space left for the largest possible row, the row starts in the next one, see {@link Cursor#prepare}.<br><br>
 *
 * <b>It has to get freed</b> with {@link #free()} when nobody needs it anymore. Otherwise, the other videos can never use its part of the {@link LoopMemory} again.
 */
public final class LoopRecording {

    /**
     * A bit less than 256 KB, together with the header of the array. Garbage collectors treat larger objects in a special way that's expensive: ZGC starts with that right above 256 KB, and G1 at half of a region, which
     * has at least 1 MB.
     */
    private static final int CHUNK_BYTES = (256 * 1024) - 64;

    private final LoopMemory memory;
    private final List<byte[]> chunks = new ArrayList<>();
    private final List<Picture> pictures = new ArrayList<>();
    final int width;
    final int height;
    @NotNull
    final PixelFormat format;

    /**
     * @param picture The first picture. All others need the same size and format.
     */
    LoopRecording(@NotNull LoopMemory memory, @NotNull DecodedPicture picture) {
        this.memory = memory;
        this.width = picture.width;
        this.height = picture.height;
        this.format = picture.frame.format;
    }

    /**
     * If a row of blocks fits into a chunk. That's not the case for extremely wide videos.
     *
     * @param maxBytes See {@link BlockRows#getMaxBytes}.
     */
    static boolean canStore(int maxBytes) {
        return maxBytes <= CHUNK_BYTES;
    }

    boolean fits(@NotNull DecodedPicture picture) {
        return (picture.width == this.width) && (picture.height == this.height) && picture.frame.format.equals(this.format);
    }

    void addPicture(long time, @NotNull DecodedPicture picture, @NotNull Cursor cursor) {
        this.pictures.add(new Picture(time, picture.colors, picture.grain, cursor.chunk, cursor.position));
    }

    /**
     * @return False if there is no memory left.
     */
    private boolean addChunk() {
        if (!this.memory.reserve(CHUNK_BYTES)) return false;
        try {
            this.chunks.add(new byte[CHUNK_BYTES]);
            return true;
        } catch (OutOfMemoryError ex) {
            // The video goes on without a recording
            this.memory.free(CHUNK_BYTES);
            return false;
        }
    }

    /**
     * Gives the memory back. Nothing may use the recording anymore afterwards. Freeing it again does nothing.
     */
    public void free() {
        this.memory.free(this.getBytes());
        this.chunks.clear();
        this.pictures.clear();
    }

    long getBytes() {
        return (long) this.chunks.size() * CHUNK_BYTES;
    }

    public int getPictureCount() {
        return this.pictures.size();
    }

    /**
     * When a picture appears, in the time of the file. Every picture has a later time than the one before.
     */
    public long getTime(int picture) {
        return this.pictures.get(picture).time;
    }

    /**
     * Returns the last picture that appears at the time or before it, or the first one if there is none.
     */
    public int findPicture(long time) {
        int low = 0;
        int high = this.pictures.size() - 1;
        while (low < high) {
            int middle = (low + high + 1) >>> 1;
            if (this.pictures.get(middle).time <= time) low = middle;
            else high = middle - 1;
        }
        return low;
    }

    @NotNull
    VideoColors getColors(int picture) {
        return this.pictures.get(picture).colors;
    }

    /**
     * The pixels don't have the film grain, because noise would make the recording many times larger. It gets added when somebody sees the picture, like for the pictures of a decoder.
     */
    @Nullable
    FilmGrainParams getGrain(int picture) {
        return this.pictures.get(picture).grain;
    }

    /**
     * @param chunk Index of the chunk with the start of the picture.
     * @param position Where it starts in there.
     */
    private record Picture(long time, @NotNull VideoColors colors, @Nullable FilmGrainParams grain, int chunk, int position) {
    }

    /**
     * A position in the data. Writing and reading move it in the same way, so they always agree about where a row of blocks starts.
     */
    final class Cursor {

        private int chunk;
        /** Index in the chunk, set it to the end of a row of blocks after writing or reading it. */
        int position;

        /** How many bytes there are in front of the position, with the unused ones at the end of every chunk. */
        long getOffset() {
            return ((long) this.chunk * CHUNK_BYTES) + this.position;
        }

        void moveTo(int picture) {
            this.chunk = LoopRecording.this.pictures.get(picture).chunk;
            this.position = LoopRecording.this.pictures.get(picture).position;
        }

        /**
         * Has to get called before every row of blocks. Goes on with the next chunk if necessary.
         *
         * @param maxBytes See {@link BlockRows#getMaxBytes}.
         * @return The chunk with the row, which starts at {@link #position}.
         */
        byte @NotNull [] prepare(int maxBytes) {
            if ((this.position + maxBytes) > CHUNK_BYTES) {
                this.chunk++;
                this.position = 0;
            }
            return LoopRecording.this.chunks.get(this.chunk);
        }

        /**
         * Like {@link #prepare}, but allocates the next chunk if it doesn't exist yet.
         *
         * @return False if there is no memory left. The recording can't go on then.
         */
        boolean allocate(int maxBytes) {
            int needed = this.chunk + (((this.position + maxBytes) > CHUNK_BYTES) ? 2 : 1);
            return (LoopRecording.this.chunks.size() >= needed) || LoopRecording.this.addChunk();
        }

    }

}
