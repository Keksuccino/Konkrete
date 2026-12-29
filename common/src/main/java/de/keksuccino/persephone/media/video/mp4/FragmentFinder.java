package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * Finds movie fragments (moof). Normally that means to go from box to box, but behind broken data and for jumping into the middle of a file, their type gets searched in the raw bytes.
 */
final class FragmentFinder {

    static final int NOT_FOUND = -1;

    private static final int MAX_SCAN_SIZE = 64 * 1024;
    /** Every scan starts with this size and gets faster from there. In broken files, the next fragment can be very close again and again. */
    private static final int MIN_SCAN_SIZE = 1024;
    /** Where the last byte of the type is in a box. */
    private static final int TYPE_END = 7;
    private static final int MAX_UNKNOWN_BOXES = 4;
    /** Every track can have fragments of its own, so the next one of a track doesn't have to be the very next one. */
    private static final int MAX_OTHER_FRAGMENTS = 4;

    private final BoxReader reader;
    private final Movie movie;
    private final TrackFragmentHeader header;
    private byte[] buffer;

    FragmentFinder(@NotNull BoxReader reader, @NotNull Movie movie) {
        this.reader = reader;
        this.movie = movie;
        this.header = new TrackFragmentHeader(reader, movie);
    }

    /**
     * Returns the first movie fragment at the position or behind it, or {@link #NOT_FOUND}.
     *
     * @param position Where a box starts.
     */
    long findNext(long position) throws IOException {
        return this.findNext(position, Long.MAX_VALUE);
    }

    /**
     * Like {@link #findNext(long)}, but nothing behind the limit gets read, so the movie fragment has to be completely in front of it.
     */
    long findNext(long position, long limit) throws IOException {
        while (true) {
            long end = this.reader.getEnd();
            if (position >= Math.min(end, limit)) return NOT_FOUND;
            boolean valid = this.reader.readBox(position, end) && this.reader.getDataEnd() <= end;
            int type = this.reader.getType();
            long next = this.reader.getDataEnd();
            if (valid && type == BoxTypes.MOOF && this.isFragment(position, limit)) return position;
            // Broken data often looks like an unknown box. Skipping it like one could skip a large part of the video.
            if (valid && type != BoxTypes.MOOF && (BoxTypes.isTopLevel(type) || this.leadsToKnownBox(next, end))) {
                position = next;
            } else {
                return this.scan(position + 1, limit);
            }
        }
    }

    private boolean leadsToKnownBox(long position, long end) throws IOException {
        for (int i = 0; i < MAX_UNKNOWN_BOXES; i++) {
            if (position == end) return true;
            if (!this.reader.readChild(position, end)) return false;
            if (BoxTypes.isTopLevel(this.reader.getType())) return true;
            position = this.reader.getDataEnd();
        }
        return false;
    }

    /**
     * If there is an intact movie fragment at the position. That also sorts out bytes that only look like one by chance.
     */
    private boolean isFragment(long position, long limit) throws IOException {
        long end = Math.min(limit, this.reader.getEnd());
        if (!this.reader.readChild(position, end) || this.reader.getType() != BoxTypes.MOOF) return false;
        long fragmentEnd = this.reader.getDataEnd();
        // Without a known size of the file, only the last byte tells if the fragment is really there
        if (end == Long.MAX_VALUE && this.reader.read(fragmentEnd - 1, new byte[1], 0, 1) < 1) return false;
        long child = this.reader.getDataPosition();
        for (int i = 0; i <= MAX_UNKNOWN_BOXES && this.reader.readChild(child, fragmentEnd); i++) {
            if (this.reader.getType() == BoxTypes.MFHD || this.reader.getType() == BoxTypes.TRAF) return true;
            child = this.reader.getDataEnd();
        }
        return false;
    }

    /**
     * Returns the first intact movie fragment that is completely in the given range, or {@link #NOT_FOUND}. The start of the range can be anywhere.
     */
    long scan(long from, long to) throws IOException {
        if (this.buffer == null) this.buffer = new byte[MAX_SCAN_SIZE];
        byte[] buffer = this.buffer;
        // File position of the start of the buffer, and how many bytes there are left over from the part before
        long position = from;
        int length = 0;
        int scanSize = MIN_SCAN_SIZE;
        while (true) {
            long left = Math.min(to, this.reader.getEnd()) - position;
            if (left <= 0) return NOT_FOUND;
            int count = this.reader.readSome(position + length, buffer, length, (int) Math.min(scanSize, left) - length);
            if (count <= 0) return NOT_FOUND;
            scanSize = Math.min(buffer.length, scanSize * 2);
            length += count;
            int i = 0;
            while (i < length - TYPE_END) {
                // The byte where the last one of the type would be tells how far away the next possible position is
                switch (buffer[i + TYPE_END]) {
                    case 'f' -> {
                        if (BoxReader.getInt(buffer, i + 4) == BoxTypes.MOOF && this.isFragment(position + i, to)) return position + i;
                        i += 4;
                    }
                    case 'o' -> i++;
                    case 'm' -> i += 3;
                    default -> i += 4;
                }
            }
            length -= i;
            System.arraycopy(buffer, i, buffer, 0, length);
            position += i;
        }
    }

    /**
     * Returns the first movie fragment that tells its time. Some files only have the time in every few fragments.
     *
     * @param fragment Where to start, can be {@link #NOT_FOUND}.
     * @param limit See {@link #findNext(long, long)}.
     * @return {@link #NOT_FOUND} if the next fragments don't tell it either.
     */
    long findTimed(long fragment, long limit) throws IOException {
        long next = fragment;
        for (int i = 0; i < MAX_OTHER_FRAGMENTS && next != NOT_FOUND; i++) {
            if (this.readTime(next) != NOT_FOUND) return next;
            next = this.reader.readBox(next, this.reader.getEnd()) ? this.findNext(this.reader.getDataEnd(), limit) : NOT_FOUND;
        }
        return NOT_FOUND;
    }

    /**
     * If one of the next movie fragments has samples of the track.
     *
     * @param position Where a box starts.
     */
    boolean hasTrack(long position, long track) throws IOException {
        long next = position;
        for (int i = 0; i < MAX_OTHER_FRAGMENTS; i++) {
            long fragment = this.findNext(next);
            if (fragment == NOT_FOUND || !this.reader.readBox(fragment, this.reader.getEnd())) return false;
            next = this.reader.getDataEnd();
            if (this.header.find(this.reader.getDataPosition(), next, track)) return true;
        }
        return false;
    }

    /**
     * Returns when a movie fragment starts, in nanoseconds of the media, or {@link #NOT_FOUND} if it doesn't tell it. The time belongs to any of its tracks, so it's only good for finding the right part
     * of the file.
     */
    long readTime(long fragment) throws IOException {
        if (!this.reader.readChild(fragment, this.reader.getEnd()) || this.reader.getType() != BoxTypes.MOOF) return NOT_FOUND;
        long end = this.reader.getDataEnd();
        long next;
        for (long child = this.reader.getDataPosition(); this.reader.readChild(child, end); child = next) {
            next = this.reader.getDataEnd();
            if (this.reader.getType() != BoxTypes.TRAF || !this.header.read(this.reader.getDataPosition(), next) || this.header.getTime() == TrackFragmentHeader.NO_TIME) continue;
            TrackBox track = this.movie.findTrack(this.header.getTrack());
            if (track != null && track.getTimeScale() > 0) return MediaTime.toNanos(this.header.getTime(), track.getTimeScale());
        }
        return NOT_FOUND;
    }

}
