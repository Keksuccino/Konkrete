package de.keksuccino.persephone.media.subtitle.pgs;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * An image like it's stored in the track: compressed, and with numbers of a palette as its pixels. Never changes.
 */
final class GraphicsObject {

    private static final int FIRST_FLAG = 0x80;
    private static final int FRAGMENT_HEAD_SIZE = 4;
    /** The head of the first fragment also has the length of the data and the size of the image. */
    private static final int FIRST_HEAD_SIZE = 11;

    final int width;
    final int height;
    /** Contains the compressed rows from the offset to the end. */
    final byte[] data;
    final int offset;
    final int end;
    /** If the array only belongs to this object and the ones that continue it, so there can be space for more behind the end. */
    private final boolean growing;

    private GraphicsObject(int width, int height, byte[] data, int offset, int end, boolean growing) {
        this.width = width;
        this.height = height;
        this.data = data;
        this.offset = offset;
        this.end = end;
        this.growing = growing;
    }

    /**
     * If the segment has a complete object or the first part of one. Segments can't be larger than 64 KB, so large images have several.
     */
    static boolean isStart(@NotNull SegmentReader segment) {
        return segment.size() >= FIRST_HEAD_SIZE && (segment.readByte(3) & FIRST_FLAG) != 0;
    }

    /**
     * Creates an image from its first segment, for which {@link #isStart} has to be true. If the image has more segments, {@link #append} adds them.<br>
     * The data doesn't get copied, so the array of the segment must not change anymore. The segment also tells how long the complete data is, but that isn't needed. The end of the rows shows it too,
     * also if a tool wrote a wrong length.
     */
    @NotNull
    static GraphicsObject start(@NotNull SegmentReader segment) {
        return new GraphicsObject(segment.readShort(7), segment.readShort(9), segment.data, segment.start + FIRST_HEAD_SIZE, segment.end, false);
    }

    /**
     * Returns the same image with the next part of its data.<br>
     * Only call this for the newest version of an image, and only once. The new one can use the same array as this one, with the new data behind the old. So a second call for the same object would
     * overwrite the data that the first one added.
     */
    @NotNull
    GraphicsObject append(@NotNull SegmentReader segment) {
        int start = segment.start + FRAGMENT_HEAD_SIZE;
        int count = segment.end - start;
        if (count <= 0) return this;
        int length = this.end - this.offset;
        byte[] target = this.data;
        if (!this.growing || length + count > target.length) {
            target = new byte[Math.max(length + count, length * 2)];
            System.arraycopy(this.data, this.offset, target, 0, length);
        }
        System.arraycopy(segment.data, start, target, length, count);
        return new GraphicsObject(this.width, this.height, target, 0, length + count, true);
    }

    /**
     * If both are the same image. Display sets for a new start in the middle of an epoch repeat images that are visible already.
     */
    boolean isSame(@NotNull GraphicsObject other) {
        if (this == other) return true;
        return this.width == other.width && this.height == other.height && Arrays.equals(this.data, this.offset, this.end, other.data, other.offset, other.end);
    }

}
