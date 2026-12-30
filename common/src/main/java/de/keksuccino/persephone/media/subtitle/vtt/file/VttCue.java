package de.keksuccino.persephone.media.subtitle.vtt.file;

import org.jetbrains.annotations.NotNull;

/**
 * A subtitle of a WebVTT file. {@link VttFile} only makes the object while the cue is visible.
 */
public final class VttCue {

    /** Containers with other units of time than milliseconds round the times of their packets. */
    private static final long MAX_CLOCK_DIFFERENCE = 2L;

    private final int number;
    private final long startTime;
    private final long endTime;
    private final String id;
    private final CueSettings settings;
    private final String text;
    private final String language;
    /** What has to get added to the timestamps in the text to get the time of the video. */
    private final long clockOffset;
    private final boolean packet;
    private CueNode root;

    VttCue(int number, long startTime, long endTime, @NotNull String id, @NotNull CueSettings settings, @NotNull String text, @NotNull String language, long clockOffset, boolean packet) {
        this.number = number;
        this.startTime = startTime;
        this.endTime = endTime;
        this.id = id;
        this.settings = settings;
        this.text = text;
        this.language = language;
        this.clockOffset = clockOffset;
        this.packet = packet;
    }

    /**
     * Position in the file, or the order in which the packets came.
     */
    int getNumber() {
        return this.number;
    }

    /**
     * When it appears, in milliseconds.
     */
    public long getStartTime() {
        return this.startTime;
    }

    /**
     * When it disappears, in milliseconds. It isn't visible anymore at this time.
     */
    public long getEndTime() {
        return this.endTime;
    }

    /**
     * Empty if it doesn't have one. Style sheets can use it.
     */
    @NotNull
    public String getId() {
        return this.id;
    }

    @NotNull
    public CueSettings getSettings() {
        return this.settings;
    }

    /**
     * The text as a tree.
     */
    @NotNull
    public CueNode getRoot() {
        if (this.root == null) this.root = CueTextParser.parse(this.text, this.language);
        return this.root;
    }

    /**
     * Turns a time of the video into the one that the timestamps in the text count with, both in milliseconds.
     */
    public long toTextTime(long time) {
        return time - this.clockOffset;
    }

    /**
     * When a style can change that depends on the timestamps in the text, after a time. Both in milliseconds of the video.
     *
     * @return {@link Long#MAX_VALUE} if that never happens.
     */
    public long getNextStyleChange(long time) {
        long next = this.getRoot().getNextChange(this.toTextTime(time));
        return (next == Long.MAX_VALUE) ? Long.MAX_VALUE : (next + this.clockOffset);
    }

    /**
     * How many characters the text with all of its tags has.
     */
    public int getTextLength() {
        return this.text.length();
    }

    /**
     * MP4 files cut a cue into several packets if another one starts or ends in the middle of it. This tells if a cue is the next part of this one, so it's still the same subtitle for the viewer. Cues of a file are always
     * complete.
     */
    public boolean isContinuedBy(@NotNull VttCue next) {
        return this.packet && next.packet && (this.endTime == next.startTime) && (Math.abs(this.clockOffset - next.clockOffset) <= MAX_CLOCK_DIFFERENCE) && this.id.equals(next.id) && this.settings.equals(next.settings) && this.text.equals(next.text);
    }

}
