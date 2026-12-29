package de.keksuccino.persephone.media.subtitle.ass.script;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.StandardCharsets;

/**
 * The arguments of the tag that gets compiled right now. They can be in parentheses, or directly behind the name of the tag, and all tags accept both. The ones in parentheses come first. Empty arguments don't count.
 */
final class TagArguments {

    /** No tag has more than 7, so with one more it's possible to see that there are too many. */
    private static final int MAX_COUNT = 8;
    /** Larger numbers make no sense, and calculating with them could make them infinite. */
    private static final double MAX_VALUE = 1.0e9;

    private final byte[] data;
    private final int dataEnd;
    private final int[] starts = new int[MAX_COUNT];
    private final int[] ends = new int[MAX_COUNT];
    private int count;
    private boolean tags;
    /** The first closing parenthesis at {@link #searchedFrom} or after it. */
    private int nextParenthesis = -1;
    private int searchedFrom;

    TagArguments(byte @NotNull [] data, int dataEnd) {
        this.data = data;
        this.dataEnd = dataEnd;
    }

    /**
     * Removes the arguments of the last tag, and reads the ones in parentheses, if there are any. Commas separate them, but as soon as there is a backslash, the rest up to the first closing parenthesis is a single one.
     *
     * @param position Where the opening parenthesis could be.
     * @param end Where the block of tags ends. A missing closing parenthesis is no problem.
     * @return Position after the parentheses.
     */
    int readParentheses(int position, int end) {
        this.count = 0;
        this.tags = false;
        if ((position == end) || (this.data[position] != '(')) return position;
        position++;
        while (true) {
            position = FieldReader.skipSpaces(this.data, position, end);
            int argumentEnd = position;
            while ((argumentEnd < end) && (this.data[argumentEnd] != ',') && (this.data[argumentEnd] != '\\') && (this.data[argumentEnd] != ')')) argumentEnd++;
            if ((argumentEnd < end) && (this.data[argumentEnd] == ',')) {
                this.add(position, argumentEnd);
                position = argumentEnd + 1;
                continue;
            }
            if ((argumentEnd < end) && (this.data[argumentEnd] == '\\')) {
                this.tags = true;
                argumentEnd = Math.min(this.findParenthesis(argumentEnd), end);
            }
            this.add(position, argumentEnd);
            return Math.min(argumentEnd + 1, end);
        }
    }

    /**
     * Remembers the result, because animations inside of each other could search the same text again and again.
     */
    private int findParenthesis(int position) {
        if ((position < this.searchedFrom) || (position > this.nextParenthesis)) {
            int parenthesis = position;
            while ((parenthesis < this.dataEnd) && (this.data[parenthesis] != ')')) parenthesis++;
            this.searchedFrom = position;
            this.nextParenthesis = parenthesis;
        }
        return this.nextParenthesis;
    }

    /**
     * Adds an argument, if it has more than spaces.
     */
    void add(int start, int end) {
        end = FieldReader.trimEnd(this.data, start, end);
        if ((this.count == MAX_COUNT) || (end <= start)) return;
        this.starts[this.count] = start;
        this.ends[this.count] = end;
        this.count++;
    }

    int getCount() {
        return this.count;
    }

    /**
     * If there is a backslash in the parentheses. The last argument has tags then.
     */
    boolean hasTags() {
        return this.tags;
    }

    int getStart(int index) {
        return this.starts[index];
    }

    int getEnd(int index) {
        return this.ends[index];
    }

    /**
     * @return 0 if the argument is missing or no number.
     */
    double getDouble(int index) {
        if (index >= this.count) return 0.0;
        NumberReader reader = new NumberReader(this.data, this.starts[index], this.ends[index]);
        reader.readDouble();
        return Math.max(-MAX_VALUE, Math.min(MAX_VALUE, reader.getValue()));
    }

    /**
     * @return 0 if the argument is missing or no number.
     */
    int getInt(int index) {
        return (index < this.count) ? NumberReader.parseInt(this.data, this.starts[index], this.ends[index], 10) : 0;
    }

    /**
     * Reads a color or an alpha like {@code &HFF}. There can be any number of these characters in front of it, also none. <b>Check {@link #getCount()} before.</b> For a missing argument, this doesn't
     * return 0 like the other methods, but reads one of an earlier tag.
     */
    int getHexadecimal(int index) {
        int start = this.starts[index];
        while ((start < this.ends[index]) && ((this.data[start] == '&') || (this.data[start] == 'H'))) start++;
        return NumberReader.parseInt(this.data, start, this.ends[index], 16);
    }

    /**
     * @return NULL if there is no name, or if it's 0. Both mean the font of the style.
     */
    @Nullable
    String getFontName() {
        if (this.count == 0) return null;
        int start = this.starts[0];
        int end = this.ends[0];
        if (((end - start) == 1) && (this.data[start] == '0')) return null;
        start = FieldReader.skipSpaces(this.data, start, end);
        return new String(this.data, start, end - start, StandardCharsets.UTF_8);
    }

}
