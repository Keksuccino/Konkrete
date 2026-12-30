package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.SourceReader;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Reads EBML elements (RFC 8794) at any position of a {@link ByteSource}. {@link #readElement(long, long)} reads the ID and the size of an element, the other methods
 * then read its value.<br>
 * <b>There is always only one current element.</b> Every {@link #readElement(long, long)} and {@link #readChild(long, long)} replaces it, and all classes of the package share one reader. So save
 * {@link #getDataEnd()} before reading the elements inside of an element, or before calling another class that uses the reader. Otherwise, nobody knows anymore where to go on.
 */
final class EbmlReader extends SourceReader {

    static final long UNKNOWN_SIZE = -1;

    /** 4 bytes for the ID and 8 bytes for the size. */
    static final int MAX_HEADER_SIZE = 12;
    private static final int MAX_STRING_SIZE = 128;
    private static final int MAX_TEXT_SIZE = 1024;

    private final byte[] scratch = new byte[MAX_HEADER_SIZE];
    private int id;
    private long dataPosition;
    private long dataSize;

    EbmlReader(@NotNull ByteSource source) {
        super(source);
    }

    /**
     * Reads the ID and the size of the element at the position. The element itself can be larger than the space up to the end.
     *
     * @return FALSE if there is no valid element header, or if the position isn't in front of the end.
     */
    boolean readElement(long position, long end) throws IOException {
        // Files that are cut off have positions that are far behind their end
        if (position >= end) return false;
        int length = this.read(position, this.scratch, 0, (int) Math.min(MAX_HEADER_SIZE, end - position));
        if (length < 2) return false;
        int idLength = vintLength(this.scratch[0]);
        if (idLength > 4 || idLength >= length) return false;
        int sizeLength = vintLength(this.scratch[idLength]);
        if (sizeLength > 8 || idLength + sizeLength > length) return false;
        int id = 0;
        for (int i = 0; i < idLength; i++) {
            id = (id << 8) | (this.scratch[i] & 0xFF);
        }
        long size = readVint(this.scratch, idLength, sizeLength);
        this.id = id;
        this.dataPosition = position + idLength + sizeLength;
        this.dataSize = (size == (1L << (7 * sizeLength)) - 1) ? UNKNOWN_SIZE : size;
        return true;
    }

    /**
     * Like {@link #readElement(long, long)}, but the element also has to have a known size and to fit completely in front of the end.
     */
    boolean readChild(long position, long end) throws IOException {
        return this.readElement(position, end) && this.dataSize != UNKNOWN_SIZE && this.dataSize <= end - this.dataPosition;
    }

    int getId() {
        return this.id;
    }

    long getDataPosition() {
        return this.dataPosition;
    }

    /**
     * Size of the value of the element, or {@link #UNKNOWN_SIZE}.
     */
    long getDataSize() {
        return this.dataSize;
    }

    /**
     * End of the element. Only for elements with a known size.
     */
    long getDataEnd() {
        return this.dataPosition + this.dataSize;
    }

    /**
     * If the element at the position can get read completely without waiting for a download. Also true if there is no intact element, as soon as the rest of the file is there. Replaces the current
     * element.
     */
    boolean isElementAvailable(long position) throws IOException {
        long end = this.getEnd();
        long availableEnd = this.getAvailableEnd(position);
        if (availableEnd >= end) return true;
        if (availableEnd - position < MAX_HEADER_SIZE || !this.readElement(position, end)) return false;
        return this.dataSize == UNKNOWN_SIZE || this.getDataEnd() <= availableEnd;
    }

    /**
     * Reads the value of the element as unsigned integer. Empty and broken values result in the default value. Values above 63 bits get negative.
     */
    long readUnsigned(long defaultValue) throws IOException {
        if (this.dataSize < 1 || this.dataSize > 8) return defaultValue;
        int length = (int) this.dataSize;
        if (this.read(this.dataPosition, this.scratch, 0, length) < length) return defaultValue;
        long value = 0;
        for (int i = 0; i < length; i++) {
            value = (value << 8) | (this.scratch[i] & 0xFF);
        }
        return value;
    }

    /**
     * Like {@link #readUnsigned(long)}, but values outside of the range also result in the default value.
     */
    long readUnsigned(long defaultValue, long min, long max) throws IOException {
        long value = this.readUnsigned(defaultValue);
        return (value < min || value > max) ? defaultValue : value;
    }

    long readSigned() throws IOException {
        long value = this.readUnsigned(0);
        int unusedBits = 64 - 8 * (int) Math.max(1, Math.min(8, this.dataSize));
        return (value << unusedBits) >> unusedBits;
    }

    double readFloat(double defaultValue) throws IOException {
        if (this.dataSize == 4) return Float.intBitsToFloat((int) this.readUnsigned(Float.floatToRawIntBits((float) defaultValue)));
        if (this.dataSize == 8) return Double.longBitsToDouble(this.readUnsigned(Double.doubleToRawLongBits(defaultValue)));
        return defaultValue;
    }

    /**
     * Reads the value of the element as technical text, without padding zeros and unprintable characters. Very long texts get cut off.
     */
    @NotNull
    String readString() throws IOException {
        byte[] data = this.readBytes(this.dataPosition, (int) Math.min(MAX_STRING_SIZE, this.dataSize));
        return (data == null) ? "" : new String(data, StandardCharsets.US_ASCII).replaceAll("[^ -~]", "").trim();
    }

    /**
     * Reads the value of the element as text for people, which can contain all characters except for control characters. Very long texts get cut off.
     */
    @NotNull
    String readText() throws IOException {
        byte[] data = this.readBytes(this.dataPosition, (int) Math.min(MAX_TEXT_SIZE, this.dataSize));
        return (data == null) ? "" : new String(data, StandardCharsets.UTF_8).replaceAll("\\p{Cntrl}", " ").trim();
    }

    /**
     * Length of the variable size integer that starts with this byte: 1 to 8, or 9 if it's invalid.
     */
    static int vintLength(byte firstByte) {
        return Integer.numberOfLeadingZeros(firstByte & 0xFF) - 23;
    }

    /**
     * Value of a variable size integer without its length marker.
     */
    static long readVint(byte[] data, int offset, int length) {
        long value = data[offset] & (0xFF >> length);
        for (int i = 1; i < length; i++) {
            value = (value << 8) | (data[offset + i] & 0xFF);
        }
        return value;
    }

}
