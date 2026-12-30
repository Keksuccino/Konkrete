package de.keksuccino.persephone.media.subtitle.vtt.file;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.StandardCharsets;

/**
 * Splits a file into its blocks: the header, regions, style sheets, comments and cues (section 6.1 of the specification). Empty lines are between them, but a line with an arrow also starts a cue without one. Blocks that make no
 * sense get skipped.
 */
final class VttParser {

    private static final byte[] SIGNATURE = {'W', 'E', 'B', 'V', 'T', 'T'};

    private final VttFile file;
    private final byte[] data;
    private final int end;
    private int position;
    private boolean cueSeen;
    /** The current line, without its line feed. */
    private int lineStart;
    private int lineEnd;

    /**
     * @param data UTF-8, with line feeds as line breaks.
     */
    VttParser(@NotNull VttFile file, byte @NotNull [] data, int start, int end) {
        this.file = file;
        this.data = data;
        this.position = start;
        this.end = end;
    }

    /**
     * If a text starts like every WebVTT file has to: with the word WEBVTT and something behind it that doesn't belong to the same word.
     *
     * @param position Behind the byte order mark.
     */
    static boolean hasSignature(byte @NotNull [] text, int position) {
        if ((text.length - position) < SIGNATURE.length) return false;
        for (int i = 0; i < SIGNATURE.length; i++) {
            if (text[position + i] != SIGNATURE[i]) return false;
        }
        int next = position + SIGNATURE.length;
        return (next == text.length) || isSpace(text[next]);
    }

    private static boolean isSpace(byte character) {
        return TimestampReader.isSpace((char) character);
    }

    /**
     * Reads everything and gives it to the file.
     */
    void parse() {
        if (hasSignature(this.data, this.position)) this.skipHeader();
        this.skipEmptyLines();
        while (this.position < this.end) {
            this.readBlock();
            this.skipEmptyLines();
        }
    }

    /**
     * The first line and all lines directly behind it, which can have anything in them. A cue starts there if one of them has an arrow.
     */
    private void skipHeader() {
        this.readLine();
        while (this.position < this.end) {
            int start = this.position;
            this.readLine();
            if (this.isLineEmpty()) return;
            if (!this.hasArrow()) continue;
            this.position = start;
            return;
        }
    }

    private void skipEmptyLines() {
        while ((this.position < this.end) && (this.data[this.position] == '\n')) this.position++;
    }

    private void readLine() {
        this.lineStart = this.position;
        while ((this.position < this.end) && (this.data[this.position] != '\n')) this.position++;
        this.lineEnd = this.position;
        this.position = Math.min(this.position + 1, this.end);
    }

    private boolean isLineEmpty() {
        return this.lineStart == this.lineEnd;
    }

    private boolean hasArrow() {
        for (int i = this.lineStart; i < (this.lineEnd - 2); i++) {
            if ((this.data[i] == '-') && (this.data[i + 1] == '-') && (this.data[i + 2] == '>')) return true;
        }
        return false;
    }

    /**
     * Reads one block that isn't the header.
     */
    private void readBlock() {
        int firstStart = this.position;
        this.readLine();
        int firstEnd = this.lineEnd;
        if (this.hasArrow()) {
            this.readCue(firstStart, firstStart);
            return;
        }
        int bodyStart = this.position;
        if (this.position == this.end) return;
        this.readLine();
        if (this.isLineEmpty()) return;
        if (this.hasArrow()) {
            this.readCue(firstStart, firstEnd);
            return;
        }
        // Behind the first cue, they are nothing special anymore
        boolean style = !this.cueSeen && this.isKeyword(firstStart, firstEnd, "STYLE");
        boolean region = !this.cueSeen && this.isKeyword(firstStart, firstEnd, "REGION");
        int bodyEnd = this.readBody(this.lineEnd);
        if (style) this.file.addStyleSheet(this.toString(bodyStart, bodyEnd));
        if (region) this.file.addRegion(VttRegion.parse(this.toString(bodyStart, bodyEnd)));
    }

    /**
     * Goes on to the end of the block, which is an empty line or one with an arrow.
     *
     * @param end End of the last line that got read already.
     * @return End of the last line that belongs to it.
     */
    private int readBody(int end) {
        while (this.position < this.end) {
            int start = this.position;
            this.readLine();
            if (this.isLineEmpty()) return end;
            if (this.hasArrow()) {
                this.position = start;
                return end;
            }
            end = this.lineEnd;
        }
        return end;
    }

    private boolean isKeyword(int start, int end, String keyword) {
        if ((end - start) < keyword.length()) return false;
        for (int i = start; i < end; i++) {
            if ((i < (start + keyword.length())) ? (this.data[i] != keyword.charAt(i - start)) : !isSpace(this.data[i])) return false;
        }
        return true;
    }

    private String toString(int start, int end) {
        return VttFile.decode(this.data, start, end);
    }

    /**
     * Reads a cue. The current line is the one with its times.
     *
     * @param idEnd The same as the start if there is no ID.
     */
    private void readCue(int idStart, int idEnd) {
        int timingStart = this.lineStart;
        TimestampReader times = this.readTimings();
        int textStart = this.position;
        int textEnd = this.readBody(textStart);
        if (times == null) return;
        this.cueSeen = true;
        this.file.addCue(times.getStartTime(), times.getEndTime(), idStart, idEnd, timingStart, textStart, Math.max(textStart, textEnd));
    }

    /**
     * @return NULL if the line isn't valid. Then the whole block gets ignored.
     */
    @Nullable
    private TimestampReader readTimings() {
        // The times are always ASCII, so this is right for them in any case
        TimestampReader reader = new TimestampReader(new String(this.data, this.lineStart, this.lineEnd - this.lineStart, StandardCharsets.ISO_8859_1));
        return reader.readTimings() ? reader : null;
    }

}
