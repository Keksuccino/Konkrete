package de.keksuccino.persephone.media.subtitle.tx3g;

import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;

/**
 * Goes through the boxes behind the fields of a sample entry or behind the text of a sample. Every box has a size of 4 bytes, which includes these and the type, then a type of 4 characters, and then
 * its content.
 */
final class BoxCursor {

    private static final int HEADER_SIZE = 8;

    private final ByteBuffer data;
    private int next;
    private int type;
    private ByteBuffer content;

    /**
     * @param data Starts with the first box and ends with the last one.
     */
    BoxCursor(@NotNull ByteBuffer data) {
        this.data = data;
        this.next = data.position();
    }

    /**
     * Goes to the next box.
     *
     * @return False if there is none, or if it's broken. What comes after a broken one can't be found.
     */
    boolean next() {
        if ((this.data.limit() - this.next) < HEADER_SIZE) return false;
        int size = this.data.getInt(this.next);
        if ((size < HEADER_SIZE) || (size > (this.data.limit() - this.next))) return false;
        this.type = this.data.getInt(this.next + Integer.BYTES);
        this.content = this.data.slice(this.next + HEADER_SIZE, size - HEADER_SIZE);
        this.next += size;
        return true;
    }

    /**
     * The four characters of the type as a number, the first one in the highest byte.
     */
    int getType() {
        return this.type;
    }

    /**
     * Has its position at the start of the content and its limit at the end.
     */
    @NotNull
    ByteBuffer getContent() {
        return this.content;
    }

}
