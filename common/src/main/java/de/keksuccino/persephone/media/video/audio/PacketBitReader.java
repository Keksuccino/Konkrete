package de.keksuccino.persephone.media.video.audio;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the bits of audio packets, for all codecs that store the highest bit of every byte first (FLAC, MP3, AC-3 and E-AC-3). It's made for reading millions of small numbers. The same object can
 * read any number of packets, one after another. Not thread-safe.<br><br>
 *
 * The end of a packet never causes an exception. Reads over the end return zeros, and {@link #isExhausted()} is true from then on. So it's enough to check that once after reading a larger part, but
 * every loop whose length comes from the packet needs a limit.<br><br>
 *
 * The only state is a position in a copy of the packet. Every read loads the 8 bytes at the position and shifts them, which is faster than keeping bits in a buffer that has to be filled again and
 * again.
 * Code with an own fast loop can do the same with {@link #data}, and tells the reader with {@link #setPosition(int)} where it stopped.
 */
@ApiStatus.Internal
public final class PacketBitReader {

    /** Loads 8 bytes, so a load at the end of the packet stays inside of the array. */
    private static final int PADDING = 8;
    /** No real packet is that large. The number of bits has to fit into an int, with enough room for reads behind the end. */
    private static final int MAX_SIZE = 1 << 27;

    /** The packet, starting at index 0. There are at least 8 zero bytes behind it. The array can be another one after the next {@link #start(byte[], int, int)}. */
    public byte[] data = new byte[PADDING];
    /** Number of bytes of the packet. */
    public int size;
    /** Number of the next bit, counted from the start of the packet. It's behind the end of the packet as soon as something got read over the end. */
    private int position;

    /**
     * Goes to the start of a new packet. It gets copied, so the array can change afterwards.
     *
     * @param offset Index of the first byte of the packet.
     * @param size Number of bytes.
     */
    public void start(byte @NotNull [] data, int offset, int size) {
        int length = Math.min(size, MAX_SIZE);
        if (this.data.length < (length + PADDING)) this.data = new byte[length + (length >> 2) + PADDING];
        System.arraycopy(data, offset, this.data, 0, length);
        // The rest of an earlier packet can be there
        ByteAccess.LONGS.set(this.data, length, 0L);
        this.size = length;
        this.position = 0;
    }

    /**
     * Returns the next bits at the top of a long. At least 57 of them are correct, the ones below are zeros.
     */
    private long load() {
        return (long) ByteAccess.BIG_ENDIAN_LONGS.get(this.data, Math.min(this.position >>> 3, this.size)) << (this.position & 7);
    }

    /**
     * Reads an unsigned number with 0 to 32 bits. A number with 32 bits comes as the int with the same bits.
     */
    public int read(int bitCount) {
        // Two shifts, because a single one by 64 does nothing in Java
        int value = (int) ((this.load() >>> 1) >>> (63 - bitCount));
        this.position += bitCount;
        return value;
    }

    /**
     * Reads a signed number (two's complement) with 1 to 32 bits.
     */
    public int readSigned(int bitCount) {
        int value = (int) (this.load() >> (64 - bitCount));
        this.position += bitCount;
        return value;
    }

    public boolean readFlag() {
        return this.read(1) != 0;
    }

    /**
     * Counts the zeros before the next 1, and goes behind that 1. If there is no 1 left, the reader is exhausted afterwards, and the result has no meaning.
     */
    public int readUnary() {
        int start = this.position;
        int end = this.size * 8;
        while (this.position < end) {
            long bits = this.load();
            if (bits != 0L) {
                this.position += Long.numberOfLeadingZeros(bits) + 1;
                return (this.position - start) - 1;
            }
            this.position = (this.position & ~7) + 64;
        }
        this.position = end + 1;
        return 0;
    }

    /**
     * Leaves out some bits.
     *
     * @param bitCount 0 or more. It can be far more than what is left.
     */
    public void skip(int bitCount) {
        this.position = (int) Math.min((long) this.position + bitCount, (this.size * 8L) + 1L);
    }

    /**
     * Goes to the start of the next byte, if the position isn't at the start of a byte already.
     */
    public void alignToByte() {
        this.position = (this.position + 7) & ~7;
    }

    /**
     * Number of the next bit, counted from the start of the packet.
     */
    public int getPosition() {
        return this.position;
    }

    /**
     * Goes to any bit of the packet.
     *
     * @param position 0 or more, counted from the start of the packet. If it's behind the end, the reader is exhausted.
     */
    public void setPosition(int position) {
        this.position = position;
    }

    /**
     * If something got read over the end of the packet. It's still false when everything got read, but nothing more.
     */
    public boolean isExhausted() {
        return this.position > (this.size * 8);
    }

}
