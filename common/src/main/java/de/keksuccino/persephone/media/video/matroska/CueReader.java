package de.keksuccino.persephone.media.video.matroska;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * Reads the Cues element (RFC 9559, section 5.1.5). Large files with many tracks have a lot of cues, so only the ones of a single track get out of it.
 */
final class CueReader {

    static final long UNKNOWN = -1;

    private CueReader() {
    }

    /**
     * Gives all cues of a track to the visitor, in the order of the file. Does nothing if there is no intact Cues element at the position.
     */
    static void read(@NotNull EbmlReader reader, @NotNull Segment segment, long position, long track, @NotNull Visitor visitor) throws IOException {
        long end = reader.getEnd();
        if (!reader.readElement(position, end) || reader.getId() != ElementIds.CUES || reader.getDataSize() == EbmlReader.UNKNOWN_SIZE) return;
        end = Math.min(end, reader.getDataEnd());
        long next;
        for (long child = reader.getDataPosition(); reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            if (reader.getId() == ElementIds.CUE_POINT) readCuePoint(reader, segment, reader.getDataPosition(), next, track, visitor);
        }
    }

    private static void readCuePoint(EbmlReader reader, Segment segment, long position, long end, long track, Visitor visitor) throws IOException {
        long time = UNKNOWN;
        // The time nearly always comes first, so this only has to look at one element
        for (long child = position; time == UNKNOWN && reader.readChild(child, end); child = reader.getDataEnd()) {
            if (reader.getId() == ElementIds.CUE_TIME) time = reader.readUnsigned(UNKNOWN);
        }
        if (time < 0) return;
        long next;
        for (long child = position; reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            if (reader.getId() == ElementIds.CUE_TRACK_POSITIONS) readPositions(reader, segment, reader.getDataPosition(), next, time, track, visitor);
        }
    }

    private static void readPositions(EbmlReader reader, Segment segment, long position, long end, long time, long track, Visitor visitor) throws IOException {
        long cluster = UNKNOWN;
        long relativePosition = UNKNOWN;
        long duration = UNKNOWN;
        for (long child = position; reader.readChild(child, end); child = reader.getDataEnd()) {
            switch (reader.getId()) {
                case ElementIds.CUE_TRACK -> {
                    if (reader.readUnsigned(0) != track) return;
                }
                case ElementIds.CUE_CLUSTER_POSITION -> cluster = segment.toFilePosition(reader.readUnsigned(UNKNOWN));
                case ElementIds.CUE_RELATIVE_POSITION -> relativePosition = reader.readUnsigned(UNKNOWN);
                case ElementIds.CUE_DURATION -> duration = reader.readUnsigned(UNKNOWN);
                default -> {}
            }
        }
        if (cluster >= 0) visitor.visit(time, duration, cluster, relativePosition);
    }

    @FunctionalInterface
    interface Visitor {

        /**
         * @param time In ticks of the segment, never negative.
         * @param duration In ticks of the segment, or {@link #UNKNOWN}.
         * @param cluster Position in the file where the cluster should be.
         * @param relativePosition Position of the block inside of the data of the cluster, or {@link #UNKNOWN}.
         */
        void visit(long time, long duration, long cluster, long relativePosition);

    }

}
