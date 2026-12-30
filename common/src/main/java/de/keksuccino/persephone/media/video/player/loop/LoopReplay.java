package de.keksuccino.persephone.media.video.player.loop;

import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Makes the pictures of a {@link LoopRecording}, one after the other. They are ordinary pictures with their own memory, so everything that works with the ones of a decoder works with these too.<br><br>
 *
 * Every picture needs the one before it. {@link #goTo} moves by a single picture at most, so the caller can do something else in between when it needs one that's far away.
 */
public final class LoopReplay {

    /** Frames need space for whole blocks in all planes, and chroma planes can have half of the size. */
    private static final int FRAME_ALIGNMENT = 2 * BlockRows.BLOCK_SIZE;
    private static final int NONE = -1;

    private final LoopRecording recording;
    private final BlockRows blockRows;
    private final LoopRecording.Cursor cursor;
    private final FramePool<VideoFrame> pool = new FramePool<>(VideoFrame::new, FRAME_ALIGNMENT);
    /** The pixels of {@link #index}, NULL before the first picture. */
    @Nullable
    private VideoFrame current;
    private int index = NONE;
    /** If somebody else got the current frame, so its pixels must not change anymore. */
    private boolean shared;

    /**
     * @param recording Must not get freed before {@link #close()} got called.
     */
    public LoopReplay(@NotNull LoopRecording recording) {
        this.recording = recording;
        this.blockRows = BlockRows.create(recording.format);
        this.cursor = recording.new Cursor();
    }

    /**
     * Moves one step into the direction of a picture. It goes on with the next one, or starts again with the first one if the picture is before the current one.
     *
     * @return True if the picture is there, so {@link #createPicture} returns it.
     */
    public boolean goTo(int picture) {
        if (picture == this.index) return true;
        this.makePicture((picture > this.index) ? (this.index + 1) : 0);
        return picture == this.index;
    }

    private void makePicture(int picture) {
        PixelFormat format = this.recording.format;
        VideoFrame previous = this.current;
        // On the way to a picture that's far away, nobody sees the ones before it. They don't need their own memory, which saves copying all of their pixels
        VideoFrame frame = ((previous != null) && !this.shared) ? previous : this.pool.acquire(this.recording.width, this.recording.height, format);
        boolean copying = (picture > 0) && (frame != previous);
        this.cursor.moveTo(picture);
        for (int plane = 0; plane < format.numPlanes(); plane++) {
            int width = format.planeWidth(plane, this.recording.width);
            int height = format.planeHeight(plane, this.recording.height);
            int rowBytes = (BlockRows.countBlocks(width) * BlockRows.BLOCK_SIZE) << format.pixelShift();
            int maxBytes = this.blockRows.getMaxBytes(width);
            int stride = frame.strides[plane];
            byte[] pixels = frame.planes[plane];
            for (int y = 0; y < height; y += BlockRows.BLOCK_SIZE) {
                int rows = Math.min(BlockRows.BLOCK_SIZE, height - y);
                int start = VideoFrame.ORIGIN + (y * stride);
                if (copying) {
                    // Both frames come from the same pool, so they have the same strides
                    for (int row = start, end = start + (rows * stride); row < end; row += stride) {
                        System.arraycopy(previous.planes[plane], row, pixels, row, rowBytes);
                    }
                }
                byte[] chunk = this.cursor.prepare(maxBytes);
                this.cursor.position = this.blockRows.read(chunk, this.cursor.position, pixels, start, stride, width, rows, y == 0);
            }
        }
        frame.finishedRows = VideoFrame.ALL_ROWS;
        if ((previous != null) && (frame != previous)) previous.release();
        this.current = frame;
        this.shared = false;
        this.index = picture;
    }

    /**
     * Returns the current picture. The caller has to release it.
     *
     * @param timestamp Gets passed on to the picture.
     */
    @NotNull
    public DecodedPicture createPicture(long timestamp) {
        this.current.retain();
        this.shared = true;
        return new DecodedPicture(this.current, this.recording.width, this.recording.height, timestamp, this.recording.getColors(this.index), this.recording.getGrain(this.index));
    }

    /**
     * Frees the memory of the pictures. The ones that got returned already stay valid until they get released. The recording doesn't change.
     */
    public void close() {
        if (this.current != null) this.current.release();
        this.current = null;
        this.index = NONE;
        this.pool.close();
    }

}
