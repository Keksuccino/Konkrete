package de.keksuccino.persephone.file.brotli;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.NotNull;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;

/**
 * Reads the bits of a compressed stream, the lowest one of every byte first. Only keeps a small part of the stream in memory.<br><br>
 *
 * <b>Speed:</b> the fields are open, because {@link BrotliDecoder} keeps copies of them in local variables while it decodes. It has to write them back before it calls something else that reads bits. {@link #bits} can contain more
 * bits than {@link #count} says. They are the right ones, and loading them again doesn't change them, so nothing has to clear them.
 */
final class BitInput {

    private static final int CHUNK_SIZE = 64 * 1024;
    /** So many bytes can always get read between two checks of {@link #limit}. Has to be larger than everything that the decoder reads in between. */
    private static final int RESERVE = 128;

    final byte[] data = new byte[CHUNK_SIZE + (RESERVE * 2)];
    /** The next bits of the stream. */
    long bits;
    /** How many of the bits are valid, up to 63. */
    int count;
    /** The next byte that isn't in {@link #bits} yet. */
    int position;
    /** If the position is behind this one, {@link #fill()} is necessary before the next bits get loaded. */
    int limit;
    private final InputStream in;
    /** The end of the bytes from the stream. Everything behind it is 0. */
    private int end;
    private boolean finished;

    BitInput(@NotNull InputStream in) {
        this.in = in;
        this.limit = -1;
    }

    /**
     * Gets the next bytes of the stream.
     *
     * @throws EOFException if everything already got read, so the stream is cut off
     */
    void fill() throws IOException {
        if (this.finished) throw createEndException();
        // The last bytes can be loaded, but not used yet. They have to stay, because unloadBytes() goes back to them.
        int kept = Math.min(this.position, Long.BYTES);
        int left = kept + this.end - this.position;
        System.arraycopy(this.data, this.position - kept, this.data, 0, left);
        this.position = kept;
        this.end = left + this.in.readNBytes(this.data, left, CHUNK_SIZE - left);
        this.finished = this.end < CHUNK_SIZE;
        if (this.finished) Arrays.fill(this.data, this.end, this.data.length, (byte) 0);
        // Up to 7 bytes are only loaded, but not used yet, so the last bytes can still be in use when the position is behind the end
        this.limit = this.finished ? (this.end + 8) : (this.end - RESERVE);
    }

    @NotNull
    static EOFException createEndException() {
        return new EOFException("The Brotli stream is cut off");
    }

    /**
     * Makes at least 56 bits available.
     */
    void load() throws IOException {
        if (this.position > this.limit) this.fill();
        this.bits |= (long) ByteAccess.LONGS.get(this.data, this.position) << this.count;
        this.position += (63 - this.count) >> 3;
        this.count |= 56;
    }

    /**
     * Reads a number.
     *
     * @param length The number of bits, up to 24.
     */
    int read(int length) throws IOException {
        if (this.count < length) this.load();
        int value = (int) this.bits & ((1 << length) - 1);
        this.skip(length);
        return value;
    }

    boolean readFlag() throws IOException {
        return this.read(1) != 0;
    }

    /**
     * Removes the next bits. Never loads new ones, so the caller has to make sure that at least this many are in {@link #count}, with {@link #load()} if necessary. Otherwise, everything after that is
     * wrong.
     */
    void skip(int length) {
        this.bits >>>= length;
        this.count -= length;
    }

    /**
     * Goes to the start of the next byte. The bits before it have to be 0.
     */
    void alignToByte() throws IOException {
        if (this.read(this.count & 7) != 0) throw new IOException("The Brotli stream has data where only zeros are allowed");
    }

    /**
     * Copies whole bytes of the stream. Only works at the start of a byte.
     */
    void readBytes(byte @NotNull [] target, int offset, int length) throws IOException {
        this.unloadBytes();
        int available = Math.min(length, this.end - this.position);
        System.arraycopy(this.data, this.position, target, offset, available);
        this.position += available;
        if (this.in.readNBytes(target, offset + available, length - available) < (length - available)) throw createEndException();
    }

    /**
     * Leaves out whole bytes of the stream. Only works at the start of a byte.
     */
    void skipBytes(int length) throws IOException {
        this.unloadBytes();
        int available = Math.min(length, this.end - this.position);
        this.position += available;
        try {
            this.in.skipNBytes(length - available);
        } catch (EOFException ex) {
            throw createEndException();
        }
    }

    /**
     * Goes back to the first byte of which nothing got used yet, and empties {@link #bits}. Needed before whole bytes get copied directly from {@link #data}.
     *
     * @throws EOFException if more bits got used than the stream has
     */
    private void unloadBytes() throws IOException {
        this.position -= this.count >> 3;
        this.bits = 0L;
        this.count = 0;
        if (this.position > this.end) throw createEndException();
    }

    /**
     * Has to be called after the last bits.
     *
     * @throws EOFException if the last bits weren't in the stream anymore
     */
    void finish() throws IOException {
        this.alignToByte();
        this.unloadBytes();
    }

}
