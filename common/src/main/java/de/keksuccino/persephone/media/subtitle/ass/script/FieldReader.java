package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import java.nio.charset.StandardCharsets;

/**
 * Goes through the comma separated fields of a line. Spaces and tabs in front of a field don't belong to it, but the ones behind it do.
 */
final class FieldReader {

    final byte[] data;
    private final int end;
    private int position;
    /** Where the current field starts. */
    int fieldStart;
    /** The comma behind the current field, or the end of the line. */
    int fieldEnd;

    FieldReader(byte @NotNull [] data, int position, int end) {
        this.data = data;
        this.position = position;
        this.end = end;
    }

    /**
     * Goes to the next field.
     *
     * @return False if nothing is left. A line that ends with a comma has no empty field after it.
     */
    boolean next() {
        byte[] data = this.data;
        int end = this.end;
        int position = skipSpaces(data, this.position, end);
        if (position >= end) return false;
        this.fieldStart = position;
        while ((position < end) && (data[position] != ',')) position++;
        this.fieldEnd = position;
        this.position = position + 1;
        return true;
    }

    /**
     * Where the next field starts, with its spaces.
     */
    int getPosition() {
        return Math.min(this.position, this.end);
    }

    int readInt() {
        return NumberReader.parseField(this.data, this.fieldStart, this.fieldEnd);
    }

    double readDouble() {
        NumberReader reader = new NumberReader(this.data, this.fieldStart, this.fieldEnd);
        reader.readDouble();
        return reader.getValue();
    }

    @NotNull
    String readText() {
        return new String(this.data, this.fieldStart, this.fieldEnd - this.fieldStart, StandardCharsets.UTF_8);
    }

    static int skipSpaces(byte @NotNull [] data, int position, int end) {
        while ((position < end) && ((data[position] == ' ') || (data[position] == '\t'))) position++;
        return position;
    }

    /**
     * @return The new end of the text, without the spaces and tabs in front of it.
     */
    static int trimEnd(byte @NotNull [] data, int start, int end) {
        while ((end > start) && ((data[end - 1] == ' ') || (data[end - 1] == '\t'))) end--;
        return end;
    }

}
