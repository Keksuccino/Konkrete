package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * The size of every sample: the Sample Size Box (stsz) or the Compact Sample Size Box (stz2, ISO/IEC 14496-12, section 8.7.3). If all samples have the same size, there is no list.
 */
final class SampleSizes {

    private final Table table;
    private final Header header;
    private final int count;

    SampleSizes(@NotNull BoxReader reader, @NotNull Header header) {
        this.header = header;
        // Two samples share a byte if the entries have 4 bits
        boolean halfBytes = header.entryBits == 4;
        this.table = switch (header.entryBits) {
            case 0 -> new Table(reader);
            case 4 -> new Table(reader, header.position, header.end, 1, (header.count + 1) / 2);
            default -> new Table(reader, header.position, header.end, header.entryBits / 8, header.count);
        };
        long maxCount = (header.entryBits == 0) ? Integer.MAX_VALUE : Math.min(Integer.MAX_VALUE, this.table.size() * (halfBytes ? 2L : 1L));
        this.count = (int) Math.min(header.count, maxCount);
    }

    /**
     * Number of samples in the track.
     */
    int getCount() {
        return this.count;
    }

    /**
     * Size of a sample in bytes.
     */
    long get(int sample) throws IOException {
        return switch (this.header.entryBits) {
            case 32 -> this.table.getInt(sample, 0) & 0xFFFFFFFFL;
            case 16 -> this.table.getShort(sample);
            case 8 -> this.table.getByte(sample);
            case 4 -> ((sample & 1) == 0) ? this.table.getByte(sample >> 1) >> 4 : this.table.getByte(sample >> 1) & 0x0F;
            default -> this.header.constantSize;
        };
    }

    /**
     * If all samples have the same size, so nobody has to add them up.
     */
    boolean isConstant() {
        return this.header.entryBits == 0;
    }

    /**
     * The start of the box.
     *
     * @param position Where the list starts.
     * @param end End of the box.
     * @param entryBits Bits per entry of the list: 4, 8, 16 or 32. 0 if there is no list.
     * @param constantSize Size of all samples if there is no list.
     * @param count How many samples the file claims to have.
     */
    record Header(long position, long end, int entryBits, long constantSize, long count) {

        /** For tracks without samples. */
        static final Header EMPTY = new Header(0, 0, 0, 0, 0);
        private static final int SIZE = 12;

        /**
         * Reads the start of the box that the reader is at.
         */
        @NotNull
        static Header read(@NotNull BoxReader reader) throws IOException {
            if (!reader.loadData(SIZE)) return EMPTY;
            boolean compact = reader.getType() == BoxTypes.STZ2;
            long constantSize = compact ? 0 : reader.getUnsignedInt(4);
            int entryBits = compact ? reader.getByte(7) : (constantSize > 0) ? 0 : 32;
            boolean valid = switch (entryBits) {
                case 4, 8, 16, 32 -> true;
                default -> constantSize > 0;
            };
            if (!valid) return EMPTY;
            long count = reader.getUnsignedInt(8);
            // Without a list, nothing else limits the number of samples
            if (entryBits == 0) count = Math.min(count, reader.getEnd() / constantSize);
            return new Header(reader.getDataPosition() + SIZE, reader.getDataEnd(), entryBits, constantSize, count);
        }

        /**
         * Old QuickTime files claim that every sample of PCM has a single byte. The real size only comes from the format then.
         *
         * @param frameSize The smallest size that a sample of the track can have.
         */
        @NotNull
        Header withMinSize(int frameSize) {
            return (this.entryBits != 0 || this.constantSize >= frameSize) ? this : new Header(this.position, this.end, 0, frameSize, this.count);
        }

    }

}
