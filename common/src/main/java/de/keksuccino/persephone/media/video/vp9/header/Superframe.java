package de.keksuccino.persephone.media.video.vp9.header;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import org.jetbrains.annotations.NotNull;

/**
 * Splits a packet into frames (Annex B of the specification). A packet can have an index at its end with the sizes of up to 8 frames. Without one, the whole packet is a single frame.
 */
public final class Superframe {

    private static final int MAX_FRAMES = 8;

    private final int[] offsets = new int[MAX_FRAMES];
    private final int[] sizes = new int[MAX_FRAMES];
    private int frames;

    /**
     * Finds the frames of a packet. The other methods return their positions afterwards. Frames without any data get left out, so there can also be no frame at all.
     *
     * @throws VideoFormatException If the index is broken.
     */
    public void parse(byte @NotNull [] data, int offset, int size) throws VideoFormatException {
        this.frames = 0;
        if (size == 0) return;
        // superframe_header, which is at the start and at the end of the index
        int marker = data[offset + size - 1] & 0xFF;
        if ((marker & 0xE0) != 0xC0) {
            this.add(offset, size);
            return;
        }
        int count = (marker & 7) + 1;
        int bytesPerSize = ((marker >> 3) & 3) + 1;
        int indexSize = 2 + (bytesPerSize * count);
        if ((size < indexSize) || ((data[offset + size - indexSize] & 0xFF) != marker)) throw new VideoFormatException(Problem.BROKEN_DATA, "VP9 superframe has no valid index");
        int position = offset;
        int entry = offset + size - indexSize + 1;
        for (int i = 0; i < count; i++) {
            long frameSize = 0L;
            for (int j = 0; j < bytesPerSize; j++) {
                frameSize |= (data[entry++] & 0xFFL) << (j * 8);
            }
            if (frameSize > ((offset + size - indexSize) - position)) throw new VideoFormatException(Problem.BROKEN_DATA, "VP9 superframe has a frame that is too large");
            // Empty frames are allowed, they stand for frames that the encoder dropped
            if (frameSize > 0L) this.add(position, (int) frameSize);
            position += (int) frameSize;
        }
    }

    private void add(int offset, int size) {
        this.offsets[this.frames] = offset;
        this.sizes[this.frames++] = size;
    }

    public int getFrames() {
        return this.frames;
    }

    /**
     * Index of the first byte of a frame in the array that {@link #parse} got.
     */
    public int getOffset(int frame) {
        return this.offsets[frame];
    }

    public int getSize(int frame) {
        return this.sizes[frame];
    }

}
