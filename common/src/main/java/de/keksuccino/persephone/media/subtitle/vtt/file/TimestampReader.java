package de.keksuccino.persephone.media.subtitle.vtt.file;

import org.jetbrains.annotations.NotNull;

/**
 * Reads the line with the times of a cue, like {@code 01:02.500 --> 01:04.000 align:start}, and single timestamps (section 6.3 of the specification). The hours can be missing, everything else has to have exactly the right number
 * of digits.
 */
final class TimestampReader {

    /** What isn't a timestamp. */
    static final long NONE = -1L;

    /** Enough for every time that a video can have, and small enough for calculating with it. */
    private static final long MAX_HOURS = 1_000_000_000L;

    private final String text;
    private int position;
    private long startTime;
    private long endTime;

    TimestampReader(@NotNull String text) {
        this.text = text;
    }

    /**
     * Reads the start, the arrow and the end. The settings of the cue are in {@link #getRemainder()} then.
     *
     * @return False if something of it is wrong. The cue doesn't exist then.
     */
    boolean readTimings() {
        this.skipSpaces();
        this.startTime = this.readTimestamp();
        if (this.startTime == NONE) return false;
        this.skipSpaces();
        if (!this.text.startsWith("-->", this.position)) return false;
        this.position += 3;
        this.skipSpaces();
        this.endTime = this.readTimestamp();
        return this.endTime != NONE;
    }

    /**
     * In milliseconds, only after {@link #readTimings()} was true.
     */
    long getStartTime() {
        return this.startTime;
    }

    long getEndTime() {
        return this.endTime;
    }

    /**
     * Everything that didn't get read so far.
     */
    @NotNull
    String getRemainder() {
        return this.text.substring(this.position);
    }

    /**
     * Behind everything that got read so far.
     */
    int getPosition() {
        return this.position;
    }

    private void skipSpaces() {
        while ((this.position < this.text.length()) && isSpace(this.text.charAt(this.position))) this.position++;
    }

    /**
     * The characters that count as whitespace everywhere in a file. Others, like the ones for East Asian texts, are part of the text.
     */
    static boolean isSpace(char character) {
        return (character == ' ') || (character == '\t') || (character == '\n') || (character == '\f') || (character == '\r');
    }

    /**
     * Reads one timestamp.
     *
     * @return In milliseconds, or {@link #NONE}.
     */
    long readTimestamp() {
        int start = this.position;
        long first = this.readNumber();
        int digits = this.position - start;
        if (digits == 0) return NONE;
        // Two digits are normally the minutes, but only if the number can be one
        boolean hasHours = (digits != 2) || (first > 59L);
        long second = this.readTwoDigits();
        if (second < 0L) return NONE;
        hasHours |= this.peek() == ':';
        long hours = 0L;
        long minutes = first;
        long seconds = second;
        if (hasHours) {
            hours = first;
            minutes = second;
            seconds = this.readTwoDigits();
            if (seconds < 0L) return NONE;
        }
        if (this.peek() != '.') return NONE;
        this.position++;
        start = this.position;
        long millis = this.readNumber();
        if (((this.position - start) != 3) || (minutes > 59L) || (seconds > 59L)) return NONE;
        return (((((hours * 60L) + minutes) * 60L) + seconds) * 1000L) + millis;
    }

    private int peek() {
        return (this.position < this.text.length()) ? this.text.charAt(this.position) : 0;
    }

    /**
     * Reads a colon and exactly two digits.
     */
    private long readTwoDigits() {
        if (this.peek() != ':') return NONE;
        this.position++;
        int start = this.position;
        long number = this.readNumber();
        return ((this.position - start) == 2) ? number : NONE;
    }

    private long readNumber() {
        long number = 0L;
        for (; (this.peek() >= '0') && (this.peek() <= '9'); this.position++) number = Math.min((number * 10L) + (this.peek() - '0'), MAX_HOURS);
        return number;
    }

}
