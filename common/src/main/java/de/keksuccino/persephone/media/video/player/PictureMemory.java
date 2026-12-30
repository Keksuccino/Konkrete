package de.keksuccino.persephone.media.video.player;

/**
 * Decides how many decoded pictures may wait to get shown. More of them hide more hard frames, but they are large: a picture in 4K with 10 bits needs 25 MB. So the number depends on the size of the frames, on the memory that the
 * game can use, and on the other videos that play at the same time.<br><br>
 *
 * The frames that the decoder needs for itself count too, because they stay the same no matter how many pictures wait. Whoever comes first gets the memory. A video that doesn't fit anymore still gets the smallest number of
 * pictures, because it couldn't play otherwise. While it plays, it {@linkplain #reserveMore asks for more}, so it gets the memory of the videos that end. Recorded loops have a budget of their own, see
 * {@link de.keksuccino.persephone.media.video.player.loop.LoopMemory}. All methods work on any thread.
 */
final class PictureMemory {

    /** 170 MB if the game can use 2 GB. That's enough for the longest queue in 1080p with 10 bits. In 4K, 8 bits get 5 pictures, and 10 bits only the smallest number. */
    private static final long HEAP_SHARE = 12L;
    /** With fewer pictures, the threads couldn't work on several frames at once anymore. */
    static final int MIN_PICTURES = 4;
    static final int MAX_PICTURES = 12;
    /** How many frames a decoder has in addition to the ones that wait: its reference frames, and the ones that aren't finished yet. */
    static final int DECODER_FRAMES = 8;

    /** The budget of all video players. */
    static final PictureMemory SHARED = new PictureMemory(Runtime.getRuntime().maxMemory() / HEAP_SHARE);

    private final long limit;
    private long used;

    /**
     * Creates a budget of its own, for tests. Everything else uses {@link #SHARED}.
     *
     * @param limit In bytes.
     */
    PictureMemory(long limit) {
        this.limit = limit;
    }

    /**
     * Reserves the memory for a decoder and its waiting pictures. {@link #free} has to follow when the decoder gets closed, or when its frames get another size.
     *
     * @param frameBytes How much memory a frame needs.
     * @return How many pictures may wait, from {@link #MIN_PICTURES} to {@link #MAX_PICTURES}.
     */
    synchronized int reserve(long frameBytes) {
        int pictures = this.findPictures(frameBytes);
        this.used += getBytes(frameBytes, pictures);
        return pictures;
    }

    /**
     * Has to get called now and then by a video that has memory already, because other videos can have ended since the last time.
     *
     * @param pictures How many pictures of the video may wait so far.
     * @return How many may wait from now on, never less than before. {@link #free} needs this number then.
     */
    synchronized int reserveMore(long frameBytes, int pictures) {
        this.free(frameBytes, pictures);
        int more = Math.max(pictures, this.findPictures(frameBytes));
        this.used += getBytes(frameBytes, more);
        return more;
    }

    /**
     * @param pictures How many pictures of the video may wait at the moment.
     */
    synchronized void free(long frameBytes, int pictures) {
        this.used -= getBytes(frameBytes, pictures);
    }

    private int findPictures(long frameBytes) {
        long frames = Math.max(0L, this.limit - this.used) / Math.max(1L, frameBytes);
        return (int) Math.max(MIN_PICTURES, Math.min(MAX_PICTURES, frames - DECODER_FRAMES));
    }

    private static long getBytes(long frameBytes, int pictures) {
        return frameBytes * (DECODER_FRAMES + pictures);
    }

}
