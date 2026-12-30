package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.util.ByteAccess;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.SourceReader;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * Reads boxes (ISO/IEC 14496-12, section 4.2) at any position of a {@link ByteSource}. {@link #readBox(long, long)} reads the type and the size of a box. {@link #load(long, int)} reads the start of its
 * content, and the other methods then get the single fields out of it.<br>
 * <b>It only knows the last box and the last loaded fields.</b> Every new call replaces them, and all classes of the package share one reader. So save {@link #getDataEnd()} before reading the boxes
 * inside of a box, and get all needed fields before anything else gets loaded.
 */
final class BoxReader extends SourceReader {

    static final int HEADER_SIZE = 8;
    /** The size field has this value if the real size follows with 64 bits. */
    private static final int LARGE_SIZE = 1;
    /** The size field has this value if the box goes on up to the end of the file. */
    private static final int OPEN_SIZE = 0;
    private static final int MAX_FIELDS_SIZE = 128;
    private static final byte[] NO_CONTENT = new byte[0];

    private final byte[] header = new byte[2 * HEADER_SIZE];
    private final byte[] fields = new byte[MAX_FIELDS_SIZE];
    private int type;
    private long dataPosition;
    private long dataEnd;

    BoxReader(@NotNull ByteSource source) {
        super(source);
    }

    /**
     * Reads the type and the size of the box at the position. The box itself can be larger than the space up to the end.
     *
     * @return FALSE if there is no valid box header.
     */
    boolean readBox(long position, long end) throws IOException {
        if (position > end - HEADER_SIZE || this.read(position, this.header, 0, HEADER_SIZE) < HEADER_SIZE) return false;
        int headerSize = HEADER_SIZE;
        long size = getUnsignedInt(this.header, 0);
        if (size == LARGE_SIZE) {
            if (position > end - 2 * HEADER_SIZE || this.read(position + HEADER_SIZE, this.header, HEADER_SIZE, HEADER_SIZE) < HEADER_SIZE) return false;
            headerSize = 2 * HEADER_SIZE;
            size = getLong(this.header, HEADER_SIZE);
        } else if (size == OPEN_SIZE) {
            size = end - position;
        }
        if (size < headerSize || size > Long.MAX_VALUE - position) return false;
        this.type = getInt(this.header, 4);
        this.dataPosition = position + headerSize;
        this.dataEnd = position + size;
        return true;
    }

    /**
     * Like {@link #readBox(long, long)}, but the box also has to fit completely in front of the end.
     */
    boolean readChild(long position, long end) throws IOException {
        return this.readBox(position, end) && this.dataEnd <= end;
    }

    /**
     * Type of the box, see {@link BoxTypes}.
     */
    int getType() {
        return this.type;
    }

    long getDataPosition() {
        return this.dataPosition;
    }

    long getDataSize() {
        return this.dataEnd - this.dataPosition;
    }

    /**
     * End of the box, which is also where the next one starts.
     */
    long getDataEnd() {
        return this.dataEnd;
    }

    /**
     * Reads the fields at the position, up to 128 bytes. All offsets of the other methods are relative to it.
     *
     * @return FALSE if the video ends before.
     */
    boolean load(long position, int size) throws IOException {
        return this.read(position, this.fields, 0, size) == size;
    }

    /**
     * Like {@link #load(long, int)} for the start of the content of the current box. Also returns FALSE if the box is smaller.
     */
    boolean loadData(int size) throws IOException {
        return this.getDataSize() >= size && this.load(this.dataPosition, size);
    }

    /**
     * Reads the whole content of the current box into a new array. The fields stay the same.
     *
     * @return Empty if the box is larger than the limit or if the video ends before.
     */
    byte @NotNull [] readContent(int maxSize) throws IOException {
        byte[] content = (this.getDataSize() <= maxSize) ? this.readBytes(this.dataPosition, (int) this.getDataSize()) : null;
        return (content == null) ? NO_CONTENT : content;
    }

    int getByte(int offset) {
        return this.fields[offset] & 0xFF;
    }

    /**
     * Unsigned, so 0 to 65535.
     */
    int getShort(int offset) {
        return getShort(this.fields, offset);
    }

    int getInt(int offset) {
        return getInt(this.fields, offset);
    }

    long getUnsignedInt(int offset) {
        return getUnsignedInt(this.fields, offset);
    }

    long getLong(int offset) {
        return getLong(this.fields, offset);
    }

    /**
     * Unsigned, so 0 to 65535.
     */
    static int getShort(byte @NotNull [] data, int offset) {
        return (short) ByteAccess.BIG_ENDIAN_SHORTS.get(data, offset) & 0xFFFF;
    }

    static int getInt(byte @NotNull [] data, int offset) {
        return (int) ByteAccess.BIG_ENDIAN_INTS.get(data, offset);
    }

    static long getUnsignedInt(byte @NotNull [] data, int offset) {
        return (int) ByteAccess.BIG_ENDIAN_INTS.get(data, offset) & 0xFFFFFFFFL;
    }

    static long getLong(byte @NotNull [] data, int offset) {
        return (long) ByteAccess.BIG_ENDIAN_LONGS.get(data, offset);
    }

}
