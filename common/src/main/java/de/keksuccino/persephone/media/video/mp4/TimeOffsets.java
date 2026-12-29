package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;

/**
 * The Composition Time to Sample Box (ctts, ISO/IEC 14496-12, section 8.6.1.3): runs of samples that get shown by the same amount of time later than they get decoded.
 */
final class TimeOffsets extends RunTable {

    static final int ENTRY_SIZE = 8;

    TimeOffsets(@NotNull Table table) {
        super(table, false);
    }

    /**
     * Offset of the samples in the current run. Only version 1 of the box has negative ones by definition, but there are files with version 0 that have them too, and real offsets are never that large.
     */
    int getOffset() {
        return this.getField(1);
    }

}
