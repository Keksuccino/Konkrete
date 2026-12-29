package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * The start of a Track Fragment Box (traf, ISO/IEC 14496-12, sections 8.8.6 to 8.8.12), everything in front of its runs of samples. Can get read again and again for different boxes.
 */
final class TrackFragmentHeader {

    static final long NO_TIME = -1;

    private static final int HAS_BASE = 0x000001;
    private static final int HAS_DESCRIPTION = 0x000002;
    private static final int HAS_DURATION = 0x000008;
    private static final int HAS_SIZE = 0x000010;
    private static final int HAS_FLAGS = 0x000020;
    private static final int BASE_IS_FRAGMENT = 0x020000;

    private final BoxReader reader;
    private final Movie movie;
    private long track;
    private int flags;
    private long base;
    private FragmentDefaults defaults = FragmentDefaults.NONE;
    private long time;
    private long runs;

    TrackFragmentHeader(@NotNull BoxReader reader, @NotNull Movie movie) {
        this.reader = reader;
        this.movie = movie;
    }

    /**
     * @param position Where the content of the box starts.
     * @param end End of the box.
     * @return FALSE if the box is broken.
     */
    boolean read(long position, long end) throws IOException {
        boolean found = false;
        this.time = NO_TIME;
        this.runs = end;
        long next;
        for (long child = position; this.reader.readChild(child, end); child = next) {
            next = this.reader.getDataEnd();
            switch (this.reader.getType()) {
                case BoxTypes.TFHD -> found = this.readHeader();
                case BoxTypes.TFDT -> this.readTime();
                case BoxTypes.TRUN -> {
                    this.runs = child;
                    return found;
                }
                default -> {
                }
            }
        }
        return found;
    }

    /**
     * Goes to the next track fragment of a track that has runs of samples.
     *
     * @param position Where a box inside of a movie fragment starts.
     * @param end End of the movie fragment.
     * @return FALSE if there is none.
     */
    boolean find(long position, long end, long track) throws IOException {
        long next;
        for (long child = position; this.reader.readChild(child, end); child = next) {
            next = this.reader.getDataEnd();
            if (this.reader.getType() == BoxTypes.TRAF && this.read(this.reader.getDataPosition(), next) && this.track == track && this.runs < next) return true;
        }
        return false;
    }

    private boolean readHeader() throws IOException {
        if (!this.reader.loadData(8)) return false;
        int flags = this.reader.getInt(0);
        long track = this.reader.getUnsignedInt(4);
        int size = 8 + (((flags & HAS_BASE) != 0) ? 8 : 0) + 4 * Integer.bitCount(flags & (HAS_DESCRIPTION | HAS_DURATION | HAS_SIZE | HAS_FLAGS));
        if (!this.reader.loadData(size)) return false;
        this.flags = flags;
        this.track = track;
        int offset = 8;
        if ((flags & HAS_BASE) != 0) {
            this.base = this.reader.getLong(offset);
            offset += 8;
        }
        FragmentDefaults defaults = this.movie.getFragmentDefaults(track);
        int description = defaults.description();
        long duration = defaults.duration();
        long sampleSize = defaults.size();
        int sampleFlags = defaults.flags();
        if ((flags & HAS_DESCRIPTION) != 0) {
            description = this.reader.getInt(offset);
            offset += 4;
        }
        if ((flags & HAS_DURATION) != 0) {
            duration = DecodingTimes.toDuration(this.reader.getInt(offset));
            offset += 4;
        }
        if ((flags & HAS_SIZE) != 0) {
            sampleSize = this.reader.getUnsignedInt(offset);
            offset += 4;
        }
        if ((flags & HAS_FLAGS) != 0) sampleFlags = this.reader.getInt(offset);
        this.defaults = new FragmentDefaults(description, duration, sampleSize, sampleFlags);
        return true;
    }

    private void readTime() throws IOException {
        if (!this.reader.loadData(8)) return;
        long time = this.reader.getUnsignedInt(4);
        if (this.reader.getByte(0) == 1) {
            if (!this.reader.loadData(12)) return;
            time = this.reader.getLong(4);
        }
        this.time = (time < 0) ? RunTable.MAX_SUM : Math.min(RunTable.MAX_SUM, time);
    }

    /**
     * Number of the track that the samples belong to.
     */
    long getTrack() {
        return this.track;
    }

    /**
     * When the first sample gets decoded, in ticks of the track, or {@link #NO_TIME} if it goes on where the fragment before ended.
     */
    long getTime() {
        return this.time;
    }

    @NotNull
    FragmentDefaults getDefaults() {
        return this.defaults;
    }

    /**
     * Where the first run of samples is, or the end of the box if there is none.
     */
    long getRuns() {
        return this.runs;
    }

    /**
     * If the positions of the samples depend on the data of the track fragment before this one. That's how files without any information about it work, and only the first track fragment of a movie
     * fragment is an exception.
     */
    boolean continuesData() {
        return (this.flags & (HAS_BASE | BASE_IS_FRAGMENT)) == 0;
    }

    /**
     * Position in the file that all positions of the samples are relative to. Only if {@link #continuesData()} is FALSE.
     *
     * @param fragment Position of the movie fragment.
     */
    long getBase(long fragment) {
        return ((this.flags & HAS_BASE) != 0) ? this.base : fragment;
    }

}
