package de.keksuccino.persephone.media.subtitle.srt;

import org.jetbrains.annotations.NotNull;

/**
 * Reads the line with the times of a subtitle, like {@code 00:01:02,500 --> 00:01:04,000}. It accepts everything that people and programs write instead: points, missing zeros, missing hours, spaces, and short arrows.
 */
final class TimeLine {

    /** The size of a DVD video, which the coordinates behind the times are made for. */
    private static final int DVD_WIDTH = 720;
    private static final int DVD_HEIGHT = 480;
    private static final String[] COORDINATES = {"x1:", "x2:", "y1:", "y2:"};
    /** Larger numbers in times don't make sense. */
    private static final int MAX_NUMBER = 1_000_000;
    /** What isn't a time. */
    private static final long NONE = Long.MIN_VALUE;

    private final byte[] data;
    private int position;
    private int end;
    private long startTime;
    private long endTime;

    TimeLine(byte @NotNull [] data) {
        this.data = data;
    }

    /**
     * @return False if the line doesn't have times.
     */
    boolean read(int start, int end) {
        this.position = start;
        this.end = end;
        this.startTime = this.readTime();
        if (this.startTime == NONE) return false;
        this.skipSpaces();
        if (this.peek() != '-') return false;
        while ((this.peek() == '-') || (this.peek() == ' ')) this.position++;
        if (this.peek() != '>') return false;
        this.position++;
        long endTime = this.readTime();
        this.endTime = (endTime == NONE) ? this.startTime : endTime;
        return true;
    }

    /**
     * In milliseconds. Negative if somebody moved the subtitles too far to the front.
     */
    long getStartTime() {
        return this.startTime;
    }

    /**
     * In milliseconds. The same as the start if it's missing, and maybe less than that if it's wrong.
     */
    long getEndTime() {
        return this.endTime;
    }

    private int peek() {
        return (this.position < this.end) ? this.data[this.position] : 0;
    }

    private void skipSpaces() {
        while ((this.peek() == ' ') || (this.peek() == '\t')) this.position++;
    }

    /**
     * Reads the hours, minutes, seconds and milliseconds. Either the hours or the milliseconds can be missing. A comma or a point in front of the last number tells that it's the milliseconds. Negative times have a minus in front of
     * the first number, or in front of every one that isn't 0, depending on the program.
     *
     * @return In milliseconds, or {@link #NONE}.
     */
    private long readTime() {
        long time = 0L;
        boolean milliseconds = false;
        boolean negative = false;
        for (int count = 0; count < 4; count++) {
            this.skipSpaces();
            if (count > 0) {
                int separator = this.peek();
                milliseconds = (separator == ',') || (separator == '.') || ((separator == ':') && (count == 3));
                if (!milliseconds && (separator != ':')) {
                    if (count < 3) return NONE;
                    time *= 1000L;
                    break;
                }
                this.position++;
                this.skipSpaces();
            }
            if (this.peek() == '-') {
                negative = true;
                this.position++;
            }
            int first = this.position;
            int number = 0;
            for (; (this.peek() >= '0') && (this.peek() <= '9'); this.position++) {
                // More than three digits are fractions of milliseconds
                if (!milliseconds || (this.position < (first + 3))) number = Math.min((number * 10) + (this.peek() - '0'), MAX_NUMBER);
            }
            if (this.position == first) return NONE;
            // A number with a point has no minutes, so it's something else
            if (milliseconds && (count == 1)) return NONE;
            time = (time * (milliseconds ? 1000L : 60L)) + number;
            if (milliseconds) break;
        }
        return negative ? -time : time;
    }

    /**
     * Reads the coordinates behind the times, like {@code X1:100 X2:200 Y1:50 Y2:80}, which only a few files have. The text is in the center of this rectangle.
     *
     * @param width Width of the script that the text gets added to.
     * @return The script tags for the position. Empty if there are no coordinates.
     */
    @NotNull
    String readPosition(int width, int height) {
        int[] values = new int[COORDINATES.length];
        for (int i = 0; i < COORDINATES.length; i++) {
            this.skipSpaces();
            for (int j = 0; j < COORDINATES[i].length(); j++, this.position++) {
                if (Character.toLowerCase(this.peek()) != COORDINATES[i].charAt(j)) return "";
            }
            int first = this.position;
            for (; (this.peek() >= '0') && (this.peek() <= '9'); this.position++) values[i] = Math.min((values[i] * 10) + (this.peek() - '0'), MAX_NUMBER);
            if (this.position == first) return "";
        }
        return "{\\an5}{\\pos(" + (((values[0] + values[1]) / 2) * width / DVD_WIDTH) + "," + (((values[2] + values[3]) / 2) * height / DVD_HEIGHT) + ")}";
    }

}
