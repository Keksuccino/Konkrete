package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.decoder.Degradation;
import org.jetbrains.annotations.NotNull;

/**
 * Decides how much quality the decoder should give up to keep up with the video. Before every packet, it compares how long the decoder still needs for it with the time that is left. So the quality gets worse before the
 * first picture comes too late, and hard parts of the video that the waiting pictures can hide don't matter.<br><br>
 *
 * Going back is slow, because a quality that jumps back and forth is much easier to notice than a low one. There has to be enough free computing time for a while, and after every attempt that failed, this takes twice as
 * long. Full quality only comes back at a key frame if there is one soon, because all pixels are new there anyway.<br><br>
 *
 * Not thread-safe. All times are nanoseconds.
 */
final class DegradationController {

    /** The part of the time that is left for a packet that the decoder may need for it. The rest is for everything that takes longer than expected. */
    private static final double MAX_TIME = 2.0D / 3.0D;
    /** Going back to full quality needs a {@link de.keksuccino.persephone.media.video.decoder.VideoDecoder#getLoad() load} below this one, because it gets a lot higher with all filters. */
    private static final double MAX_FILTER_LOAD = 0.7D;
    /** The same for going back to all frames, which can double the load. */
    private static final double MAX_FRAME_LOAD = 0.5D;
    /** For how long pictures have to be too late before some of them get left out. Everybody sees that, so it's not worth it for a single hard frame. */
    static final long MIN_LATE_NANOS = 500_000_000L;
    static final long MIN_CALM_NANOS = 2_000_000_000L;
    static final long MAX_CALM_NANOS = 64_000_000_000L;
    /** How much longer it takes to go back to full quality without a key frame. */
    static final long KEY_FRAME_NANOS = 5_000_000_000L;

    @NotNull
    private Degradation level = Degradation.NONE;
    /** If the pictures were always too late since {@link #lateSince}. */
    private boolean late;
    private long lateSince;
    /** If there was always enough free computing time since {@link #calmSince}. */
    private boolean calm;
    private long calmSince;
    /** How long it has to stay calm before the next better quality gets tried. */
    private long requiredCalmNanos = MIN_CALM_NANOS;
    /** If the quality ever got better. Before that, {@link #improvedNanos} doesn't mean anything. */
    private boolean improved;
    private long improvedNanos;

    /**
     * Has to get called before every packet that gets submitted while the video plays in time.
     *
     * @param timeLeft How long it takes until the picture of the packet appears on screen. Can be negative.
     * @param neededTime How long the decoder needs until the packet is finished.
     * @param load See {@link de.keksuccino.persephone.media.video.decoder.VideoDecoder#getLoad()}.
     * @param keyFrame If the packet has a key frame.
     */
    void update(long timeLeft, long neededTime, double load, boolean keyFrame, long now) {
        boolean endangered = neededTime > (timeLeft * MAX_TIME);
        if (this.level == Degradation.NONE) {
            if (endangered) this.lowerQuality(Degradation.SKIP_FILTERS, now);
            return;
        }
        boolean late = neededTime > timeLeft;
        if (late && !this.late) this.lateSince = now;
        this.late = late;
        if (late && (this.level == Degradation.SKIP_FILTERS) && ((now - this.lateSince) >= MIN_LATE_NANOS)) {
            this.lowerQuality(Degradation.SKIP_FRAMES, now);
            return;
        }
        boolean filtersNext = this.level == Degradation.SKIP_FILTERS;
        boolean calm = !endangered && (load <= (filtersNext ? MAX_FILTER_LOAD : MAX_FRAME_LOAD));
        if (calm && !this.calm) this.calmSince = now;
        this.calm = calm;
        if (!calm) return;
        long required = (filtersNext && !keyFrame) ? (this.requiredCalmNanos + KEY_FRAME_NANOS) : this.requiredCalmNanos;
        if ((now - this.calmSince) < required) return;
        this.improved = true;
        this.improvedNanos = now;
        this.setLevel(filtersNext ? Degradation.NONE : Degradation.SKIP_FILTERS);
    }

    private void lowerQuality(Degradation level, long now) {
        boolean failed = this.improved && ((now - this.improvedNanos) < (this.requiredCalmNanos * 2L));
        this.requiredCalmNanos = failed ? Math.min(this.requiredCalmNanos * 2L, MAX_CALM_NANOS) : MIN_CALM_NANOS;
        this.setLevel(level);
    }

    private void setLevel(Degradation level) {
        this.level = level;
        this.late = false;
        this.calm = false;
    }

    @NotNull
    Degradation getLevel() {
        return this.level;
    }

}
