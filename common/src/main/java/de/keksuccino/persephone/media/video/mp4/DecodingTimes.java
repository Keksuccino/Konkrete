package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * The Decoding Time to Sample Box (stts, ISO/IEC 14496-12, section 8.6.1.2): runs of samples with the same duration. The times are the sums of all durations before.
 */
final class DecodingTimes extends RunTable {

    static final int ENTRY_SIZE = 8;

    DecodingTimes(@NotNull Table table) {
        super(table, false);
    }

    /**
     * Some programs write negative durations when the times in their source go back. Times that go back can't be searched, so these samples have no duration.
     */
    static long toDuration(int value) {
        return Math.max(0, value);
    }

    /**
     * Duration of the samples in the current run, in ticks of the track.
     */
    long getDuration() {
        return toDuration(this.getField(1));
    }

    /**
     * Time of a sample in the current run.
     */
    long getTime(long sample) {
        return this.getStartTime() + (sample - this.getFirstSample()) * this.getDuration();
    }

    /**
     * Returns the last sample that starts at the time or before it, or -1 if there is none. Can be far behind the last sample of the track.
     */
    long find(long time) throws IOException {
        this.moveToTime(Math.min(time, MAX_SUM));
        if (time < this.getStartTime()) return -1;
        long last = this.getEndSample() - 1;
        long duration = this.getDuration();
        return (duration == 0) ? last : Math.min(last, this.getFirstSample() + (time - this.getStartTime()) / duration);
    }

}
