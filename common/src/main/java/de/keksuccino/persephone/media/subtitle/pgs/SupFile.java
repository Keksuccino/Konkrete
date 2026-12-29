package de.keksuccino.persephone.media.subtitle.pgs;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.ByteSource;
import de.keksuccino.persephone.media.video.container.SourceReader;
import org.jetbrains.annotations.NotNull;
import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A ".sup" file: a PGS track without a video. Its content never gets loaded completely, only one display set at a time.
 */
final class SupFile implements Closeable {

    private static final long TICKS_PER_SECOND = 90_000L;
    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    /** Real display sets are much smaller. What comes after it gets ignored, so damaged files don't need more memory. */
    private static final int MAX_SET_SIZE = 32 * 1024 * 1024;

    private final ByteSource source;
    private final SourceReader reader;

    SupFile(@NotNull ByteSource source) {
        this.source = source;
        this.reader = new SourceReader(source);
    }

    /**
     * Finds all display sets.
     *
     * @throws VideoFormatException If there are none.
     */
    @NotNull
    Timeline readTimeline() throws IOException {
        List<DisplaySet> sets = new ArrayList<>();
        SupReader segments = new SupReader(this.reader, 0, this.reader.getEnd());
        long start = -1;
        long end = 0;
        long time = 0;
        int state = 0;
        int number = 0;
        while (segments.next()) {
            if (segments.getType() == SegmentReader.COMPOSITION) {
                // The segment for the end can be missing
                if (start >= 0) sets.add(DisplaySet.ofFile(this, time, state, number, start, (int) (end - start)));
                SegmentReader segment = segments.getSegment();
                start = segments.getPosition();
                time = segments.getTime() * NANOS_PER_SECOND / TICKS_PER_SECOND;
                state = Composition.readState(segment);
                number = Composition.readNumber(segment);
            }
            if (start < 0) continue;
            if (segments.getEndPosition() - start <= MAX_SET_SIZE) end = segments.getEndPosition();
            if (segments.getType() == SegmentReader.END) {
                sets.add(DisplaySet.ofFile(this, time, state, number, start, (int) (end - start)));
                start = -1;
            }
        }
        if (start >= 0) sets.add(DisplaySet.ofFile(this, time, state, number, start, (int) (end - start)));
        if (sets.isEmpty()) throw new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "no display sets");
        return new Timeline(sets);
    }

    /**
     * Reads the segments in a part of the file and gives them the format of the packets in video files.
     */
    byte @NotNull [] read(long position, int size) throws IOException {
        SupReader segments = new SupReader(this.reader, position, position + size);
        byte[] data = new byte[size];
        int length = 0;
        while (segments.next()) length += segments.copy(data, length);
        return Arrays.copyOf(data, length);
    }

    /**
     * An error while closing doesn't matter, nothing gets written.
     */
    @Override
    public void close() {
        try {
            this.source.close();
        } catch (IOException ignored) {
        }
    }

}
