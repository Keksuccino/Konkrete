package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * A run of samples in a movie fragment whose data is stored in one piece (Track Run Box, trun, ISO/IEC 14496-12, section 8.8.8). Can get read again and again for different boxes.
 */
final class TrackRun {

    private static final int HAS_DATA_OFFSET = 0x000001;
    private static final int HAS_FIRST_FLAGS = 0x000004;
    private static final int HAS_DURATIONS = 0x000100;
    private static final int HAS_SIZES = 0x000200;
    private static final int HAS_FLAGS = 0x000400;
    private static final int HAS_TIME_OFFSETS = 0x000800;

    private final BoxReader reader;
    /** The values that are different for every sample. Empty if there are none. */
    private final Table samples;
    private FragmentDefaults defaults = FragmentDefaults.NONE;
    private int flags;
    private int size;
    private int dataOffset;
    private int firstFlags;
    // Where the values are inside of an entry. The duration always comes first.
    private int sizeOffset;
    private int flagsOffset;
    private int timeOffsetOffset;

    TrackRun(@NotNull BoxReader reader) {
        this.reader = reader;
        this.samples = new Table(reader);
    }

    /**
     * Reads the box that the reader is at.
     *
     * @param defaults For everything that the run doesn't tell.
     * @return FALSE if the box is broken.
     */
    boolean read(@NotNull FragmentDefaults defaults) throws IOException {
        if (!this.reader.loadData(8)) return false;
        int flags = this.reader.getInt(0);
        int headerSize = 8 + 4 * Integer.bitCount(flags & (HAS_DATA_OFFSET | HAS_FIRST_FLAGS));
        if (!this.reader.loadData(headerSize)) return false;
        long size = this.reader.getUnsignedInt(4);
        this.defaults = defaults;
        this.flags = flags;
        this.dataOffset = this.hasDataOffset() ? this.reader.getInt(8) : 0;
        this.firstFlags = ((flags & HAS_FIRST_FLAGS) != 0) ? this.reader.getInt(headerSize - 4) : 0;
        this.sizeOffset = ((flags & HAS_DURATIONS) != 0) ? 4 : 0;
        this.flagsOffset = this.sizeOffset + (((flags & HAS_SIZES) != 0) ? 4 : 0);
        this.timeOffsetOffset = this.flagsOffset + (((flags & HAS_FLAGS) != 0) ? 4 : 0);
        int entrySize = this.timeOffsetOffset + (((flags & HAS_TIME_OFFSETS) != 0) ? 4 : 0);
        if (entrySize == 0) {
            // The box doesn't limit the number of samples here, only the file does
            this.size = (int) Math.min(Math.min(Integer.MAX_VALUE, size), this.reader.getEnd() / Math.max(1, defaults.size()));
        } else {
            this.samples.set(this.reader.getDataPosition() + headerSize, this.reader.getDataEnd(), entrySize, size);
            this.size = this.samples.size();
        }
        return true;
    }

    /**
     * Number of samples.
     */
    int size() {
        return this.size;
    }

    /**
     * If the run tells where its data starts. Otherwise, it's right behind the data of the run before.
     */
    boolean hasDataOffset() {
        return (this.flags & HAS_DATA_OFFSET) != 0;
    }

    int getDataOffset() {
        return this.dataOffset;
    }

    /**
     * If all samples have the same size, so nobody has to add them up.
     */
    boolean isSizeConstant() {
        return (this.flags & HAS_SIZES) == 0;
    }

    boolean isDurationConstant() {
        return (this.flags & HAS_DURATIONS) == 0;
    }

    long getDuration(int sample) throws IOException {
        return this.isDurationConstant() ? this.defaults.duration() : DecodingTimes.toDuration(this.samples.getInt(sample, 0));
    }

    long getSize(int sample) throws IOException {
        return this.isSizeConstant() ? this.defaults.size() : this.samples.getInt(sample, this.sizeOffset) & 0xFFFFFFFFL;
    }

    int getFlags(int sample) throws IOException {
        if (sample == 0 && (this.flags & HAS_FIRST_FLAGS) != 0) return this.firstFlags;
        return ((this.flags & HAS_FLAGS) == 0) ? this.defaults.flags() : this.samples.getInt(sample, this.flagsOffset);
    }

    /**
     * By how much the sample gets shown later than it gets decoded. Like in {@link TimeOffsets}, both versions of the box can have negative values.
     */
    int getTimeOffset(int sample) throws IOException {
        return ((this.flags & HAS_TIME_OFFSETS) == 0) ? 0 : this.samples.getInt(sample, this.timeOffsetOffset);
    }

}
