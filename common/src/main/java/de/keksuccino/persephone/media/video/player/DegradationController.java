package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.decoder.Degradation;
import org.jetbrains.annotations.NotNull;

/**
 * Decides how much quality the decoder should give up to keep up with the video. It reacts fast when pictures come too late, but goes back slowly, and after every failed
 * attempt it waits longer, so the quality doesn't jump back and forth all the time. Not thread-safe.
 */
final class DegradationController {

    private static final Degradation[] LEVELS = {Degradation.NONE, Degradation.SKIP_FILTERS, Degradation.SKIP_FRAMES};
    /** That many more late than punctual pictures lead to the next level. */
    static final int MAX_LATE_PICTURES = 6;
    /** Time the last change gets to show an effect. */
    static final long MIN_RAISE_INTERVAL_NANOS = 500_000_000L;
    static final long MIN_HEALTHY_NANOS = 4_000_000_000L;
    static final long MAX_HEALTHY_NANOS = 64_000_000_000L;

    /** Index in {@link #LEVELS}. 0 is the full quality, higher levels are faster but look worse. */
    private int level;
    private int latePictures;
    /** How late the pictures were when the level got checked the last time, or 0 if they came in time since then. */
    private long lastLateness;
    /** If the level ever changed. Before that, {@link #lastChangeNanos} doesn't mean anything. */
    private boolean changed;
    private long lastChangeNanos;
    /** If there were always enough pictures since {@link #healthySinceNanos}. */
    private boolean healthy;
    private long healthySinceNanos;
    /** How long there have to be enough pictures all the time before the next better quality gets tried. Doubles after every attempt that failed. */
    private long requiredHealthyNanos = MIN_HEALTHY_NANOS;
    /** If the last change went back to a better quality. If the pictures get too late after that, this attempt failed. */
    private boolean lowered;

    /**
     * Has to get called for every picture that gets finished while the video plays.
     *
     * @param lateness How many microseconds ago the picture should have been on screen, or 0 if it came in time.
     * @param comfortable If enough pictures are waiting to get shown.
     */
    void update(long lateness, boolean comfortable, long now) {
        if (lateness > 0L) {
            this.healthy = false;
            this.latePictures++;
            if (this.latePictures < MAX_LATE_PICTURES) return;
            this.latePictures = 0;
            // If the pictures get less late, the current level is fast enough and only needs some time to catch up
            boolean improving = lateness < this.lastLateness;
            this.lastLateness = lateness;
            if (improving || (this.level == (LEVELS.length - 1)) || (this.changed && ((now - this.lastChangeNanos) < MIN_RAISE_INTERVAL_NANOS))) return;
            if (this.lowered) this.requiredHealthyNanos = Math.min(this.requiredHealthyNanos * 2L, MAX_HEALTHY_NANOS);
            this.lowered = false;
            this.setLevel(this.level + 1, now);
            return;
        }
        this.latePictures = Math.max(0, this.latePictures - 1);
        this.lastLateness = 0L;
        if (!comfortable) {
            this.healthy = false;
        } else if (!this.healthy) {
            this.healthy = true;
            this.healthySinceNanos = now;
        } else if ((now - this.healthySinceNanos) >= this.requiredHealthyNanos) {
            if (this.level > 0) {
                this.lowered = true;
                this.setLevel(this.level - 1, now);
            } else {
                this.lowered = false;
                this.requiredHealthyNanos = MIN_HEALTHY_NANOS;
            }
        }
    }

    private void setLevel(int level, long now) {
        this.level = level;
        this.latePictures = 0;
        this.changed = true;
        this.lastChangeNanos = now;
        this.healthy = false;
    }

    @NotNull
    Degradation getLevel() {
        return LEVELS[this.level];
    }

}
