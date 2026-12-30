package de.keksuccino.persephone.media.video.mp3;

import de.keksuccino.persephone.media.util.ByteAccess;
import org.jetbrains.annotations.NotNull;

/**
 * Finds the frames in a packet. Normally a packet is exactly one frame, but some files have several of them in one packet, or other data around them.<br><br>
 *
 * The array can have less bytes than the packet, for callers that only want to know the length of a packet and didn't load all of it. Only the headers have to be there then.
 */
final class FrameFinder {

    /** How far a search goes. No frame is that long, and it keeps the time for broken packets short. */
    private static final int MAX_DISTANCE = 65536;

    private FrameFinder() {
    }

    /**
     * Finds the next complete frame.
     *
     * @param from Array index where to start: the start of the packet, or the end of the frame before.
     * @param end Array index of the end of the packet. It can be larger than the array.
     * @return Array index of the header, or -1 if there is no more frame.
     */
    static int find(byte @NotNull [] data, int from, int end) {
        // A frame normally starts right here. Everything else could also be some other data that only looks like a header, so there it needs a second sign
        if (isHeader(data, from, end) && ((from + getLength(data, from, end)) <= end)) return from;
        int last = (int) Math.min((long) from + MAX_DISTANCE, Math.min(end, data.length) - (long) FrameHeader.SIZE);
        for (int position = from + 1; position <= last; position++) {
            if ((data[position] != -1) || !isHeader(data, position, end) || FrameHeader.isFreeFormat(getHeader(data, position))) continue;
            int next = position + getLength(data, position, end);
            if ((next == end) || (isHeader(data, next, end) && FrameHeader.isSameTrack(getHeader(data, position), getHeader(data, next)))) return position;
        }
        return -1;
    }

    /**
     * Returns the 4 bytes at this position as one number, see {@link FrameHeader}.
     */
    static int getHeader(byte @NotNull [] data, int position) {
        return (int) ByteAccess.BIG_ENDIAN_INTS.get(data, position);
    }

    /**
     * If there is a valid header at this position. Behind the last complete frame of a packet, that means that the next one is cut.
     */
    static boolean isHeader(byte @NotNull [] data, int position, int end) {
        return (position <= (Math.min(end, data.length) - FrameHeader.SIZE)) && FrameHeader.isValid(getHeader(data, position));
    }

    /**
     * Number of bytes of the frame at this position. It can be more than what is left in the packet if the frame is cut.
     *
     * @param position Array index of a valid header.
     */
    static int getLength(byte @NotNull [] data, int position, int end) {
        int header = getHeader(data, position);
        if (!FrameHeader.isFreeFormat(header)) return FrameHeader.getLength(header);
        // The length is the distance to the next header. The main data can have something that looks like one, so the frames have to fill the packet exactly with that distance
        int start = position + FrameHeader.getMainDataOffset(header);
        int last = Math.min(Math.min(end, data.length) - FrameHeader.SIZE, position + MAX_DISTANCE);
        for (int next = start; next <= last; next++) {
            if ((data[next] == -1) && isFreeFormatChain(data, position, next - position - FrameHeader.getPadding(header), end)) return next - position;
        }
        return Math.max(end - position, start - position);
    }

    /**
     * If the rest of the packet consists of frames in the free format with this length.
     *
     * @param length Without the padding.
     */
    private static boolean isFreeFormatChain(byte @NotNull [] data, int position, int length, int end) {
        int header = getHeader(data, position);
        int next = position;
        while (isHeader(data, next, end)) {
            int nextHeader = getHeader(data, next);
            if (!FrameHeader.isFreeFormat(nextHeader) || !FrameHeader.isSameTrack(header, nextHeader)) return false;
            next += length + FrameHeader.getPadding(nextHeader);
        }
        return next == end;
    }

}
