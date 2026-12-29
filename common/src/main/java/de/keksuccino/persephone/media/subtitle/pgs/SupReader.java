package de.keksuccino.persephone.media.subtitle.pgs;

import de.keksuccino.persephone.media.video.container.SourceReader;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * Goes through the segments in a part of a ".sup" file. Every segment has a head there: "PG", the time when it gets shown, the time when it gets decoded (4 bytes each, 90 kHz), its type and its size.<br><br>
 *
 * Files can be damaged, so there can be other data between the segments, and sizes can be wrong. A segment is only certain if another one or the end follows directly behind it.
 */
final class SupReader {

    private static final int HEAD_SIZE = 13;
    private static final int TIME_OFFSET = 2;
    private static final int TYPE_OFFSET = 10;
    private static final int SIZE_OFFSET = 11;
    /** How much has to be in the buffer to check a segment: the largest possible one, and the start of the next one. */
    private static final int LOOKAHEAD = HEAD_SIZE + 0xFFFF + HEAD_SIZE;
    private static final int BUFFER_SIZE = 256 * 1024;
    /** If this much comes in a row without a single segment, it's no ".sup" file, or not anymore. */
    private static final int MAX_GAP = 16 * 1024 * 1024;

    private final SourceReader reader;
    private final byte[] buffer;
    /** Position of the buffer in the file. */
    private long bufferPosition;
    private int bufferedBytes;
    private long remainingBytes;
    /** Where the next segment gets searched in the buffer. */
    private int next;
    /** Start of the current segment in the buffer. */
    private int head;
    /** Size of its content, as far as it exists. */
    private int size;

    SupReader(@NotNull SourceReader reader, long position, long end) {
        this.reader = reader;
        this.bufferPosition = position;
        this.remainingBytes = end - position;
        this.buffer = new byte[(int) Math.min(BUFFER_SIZE, this.remainingBytes)];
    }

    /**
     * Goes to the next segment.
     *
     * @return FALSE if there is none.
     */
    boolean next() throws IOException {
        long lastEnd = this.getEndPosition();
        while (this.getEndPosition() - lastEnd < MAX_GAP) {
            if (this.bufferedBytes - this.next < LOOKAHEAD) this.fillBuffer();
            if (this.bufferedBytes - this.next < HEAD_SIZE) return false;
            if (this.isHead(this.next)) {
                this.head = this.findUsable(this.next);
                this.next = Math.min(this.getEnd(this.head), this.bufferedBytes);
                this.size = this.next - this.head - HEAD_SIZE;
                return true;
            }
            this.next = this.findMagic(this.next + 1);
        }
        return false;
    }

    /**
     * Moves what is left to the start of the buffer and fills the rest. At the end of the file, less is left than wanted.
     */
    private void fillBuffer() throws IOException {
        if (this.remainingBytes <= 0) return;
        System.arraycopy(this.buffer, this.next, this.buffer, 0, this.bufferedBytes - this.next);
        this.bufferPosition += this.next;
        this.bufferedBytes -= this.next;
        this.next = 0;
        int wanted = (int) Math.min(this.buffer.length - this.bufferedBytes, this.remainingBytes);
        int count = this.reader.read(this.bufferPosition + this.bufferedBytes, this.buffer, this.bufferedBytes, wanted);
        this.bufferedBytes += count;
        this.remainingBytes = (count < wanted) ? 0 : this.remainingBytes - count;
    }

    private boolean isHead(int position) {
        if (position + HEAD_SIZE > this.bufferedBytes || !this.isMagic(position)) return false;
        int type = this.buffer[position + TYPE_OFFSET] & 0xFF;
        return type == SegmentReader.END || (type >= SegmentReader.PALETTE && type <= SegmentReader.WINDOWS);
    }

    private boolean isMagic(int position) {
        return this.buffer[position] == 'P' && this.buffer[position + 1] == 'G';
    }

    /**
     * If the size of a segment is wrong, it can contain other segments. Then the first certain one of them gets used instead.
     */
    private int findUsable(int head) {
        if (this.isCertain(head)) return head;
        int end = Math.min(this.getEnd(head), this.bufferedBytes);
        for (int i = this.findMagic(head + 1); i < end; i = this.findMagic(i + 1)) {
            if (this.isHead(i) && this.isCertain(i)) return i;
        }
        return head;
    }

    private boolean isCertain(int head) {
        int end = this.getEnd(head);
        return end == this.bufferedBytes || (end + 1 < this.bufferedBytes && this.isMagic(end));
    }

    /**
     * Where the content of a segment should end.
     */
    private int getEnd(int head) {
        return head + HEAD_SIZE + SegmentReader.readShort(this.buffer, head + SIZE_OFFSET);
    }

    /**
     * Returns the next position at which a segment could start. If there is none, it's one that has to be checked again with more data.
     */
    private int findMagic(int position) {
        while (position + 1 < this.bufferedBytes && !this.isMagic(position)) position++;
        return position;
    }

    int getType() {
        return this.buffer[this.head + TYPE_OFFSET] & 0xFF;
    }

    /**
     * When the segment gets shown, in ticks of 90 kHz.
     */
    long getTime() {
        return ((long) SegmentReader.readShort(this.buffer, this.head + TIME_OFFSET) << 16) | SegmentReader.readShort(this.buffer, this.head + TIME_OFFSET + 2);
    }

    /**
     * Position of the current segment in the file.
     */
    long getPosition() {
        return this.bufferPosition + this.head;
    }

    /**
     * Position behind the current segment, where the next one gets searched.
     */
    long getEndPosition() {
        return this.bufferPosition + this.next;
    }

    /**
     * Copies the current segment in the format of {@link SegmentReader}.
     *
     * @return How many bytes it has.
     */
    int copy(byte @NotNull [] target, int offset) {
        target[offset] = this.buffer[this.head + TYPE_OFFSET];
        target[offset + 1] = (byte) (this.size >> 8);
        target[offset + 2] = (byte) this.size;
        System.arraycopy(this.buffer, this.head + HEAD_SIZE, target, offset + SegmentReader.HEAD_SIZE, this.size);
        return SegmentReader.HEAD_SIZE + this.size;
    }

    /**
     * The current segment without a copy. Only valid until the next one.
     */
    @NotNull
    SegmentReader getSegment() {
        SegmentReader segment = new SegmentReader(this.buffer, this.head + TYPE_OFFSET, SegmentReader.HEAD_SIZE + this.size);
        segment.next();
        return segment;
    }

}
