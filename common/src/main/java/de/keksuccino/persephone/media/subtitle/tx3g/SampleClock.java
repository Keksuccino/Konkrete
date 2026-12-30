package de.keksuccino.persephone.media.subtitle.tx3g;

/**
 * Turns the times inside of a sample into the ones of its event in the script, which are milliseconds since the start of the event.
 *
 * @param timeScale Ticks per second.
 * @param skipped How much of the sample is over when the event starts, in milliseconds.
 * @param duration Duration of the event in milliseconds. 0 if it's unknown.
 */
record SampleClock(long timeScale, int skipped, long duration) {

    /**
     * @param ticks Since the start of the sample, at most 32 bits.
     * @return Negative if it was before the start of the event. Limited to the end of the event if that's known.
     */
    int toEventTime(long ticks) {
        return this.limit(((ticks * 1000L) / Math.max(1L, this.timeScale)) - this.skipped);
    }

    int limit(long time) {
        return (int) Math.min(time, this.hasEnd() ? Math.min(this.duration, Integer.MAX_VALUE) : Integer.MAX_VALUE);
    }

    boolean hasEnd() {
        return this.duration > 0L;
    }

}
