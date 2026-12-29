package de.keksuccino.persephone.media.subtitle.pgs;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.Arrays;

/**
 * One update of the screen, which is what a packet of a video file contains: a composition with the colors and images that are new in it. Nothing gets decoded before it's needed.
 */
final class DisplaySet {

    /** When it gets shown, in nanoseconds. */
    final long time;
    /** How long it's visible in nanoseconds, or 0 if it stays until the next one. */
    final long duration;
    /** One of the states in {@link Composition}. */
    final int state;
    /** The number of its composition, or -1 if it has none. */
    final int number;
    /** The segments of a packet, or null if they are in a {@link #file}. */
    private final byte @Nullable [] data;
    @Nullable
    private final SupFile file;
    /** Where the segments are in the file. */
    private final long position;
    private final int size;

    private DisplaySet(long time, long duration, int state, int number, byte @Nullable [] data, @Nullable SupFile file, long position, int size) {
        this.time = time;
        this.duration = duration;
        this.state = state;
        this.number = number;
        this.data = data;
        this.file = file;
        this.position = position;
        this.size = size;
    }

    /**
     * For a packet of a video file.
     *
     * @param data Belongs to the display set from now on.
     */
    @NotNull
    static DisplaySet ofPacket(byte @NotNull [] data, long time, long duration) {
        SegmentReader segment = new SegmentReader(data, 0, data.length);
        boolean complete = segment.next() && segment.type == SegmentReader.COMPOSITION;
        return new DisplaySet(time, duration, complete ? Composition.readState(segment) : Composition.NORMAL, complete ? Composition.readNumber(segment) : -1, data, null, 0, data.length);
    }

    /**
     * For a part of a file. It gets read again every time the data is needed.
     */
    @NotNull
    static DisplaySet ofFile(@NotNull SupFile file, long time, int state, int number, long position, int size) {
        return new DisplaySet(time, 0, state, number, null, file, position, size);
    }

    /**
     * Returns the segments without anything between them. The array must not get changed.
     */
    byte @NotNull [] getData() throws IOException {
        return (this.file != null) ? this.file.read(this.position, this.size) : this.data;
    }

    /**
     * If both are the same packet of a video file.
     */
    boolean isSame(@NotNull DisplaySet other) {
        return this.time == other.time && Arrays.equals(this.data, other.data);
    }

}
