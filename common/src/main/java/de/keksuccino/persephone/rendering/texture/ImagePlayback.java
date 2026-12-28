package de.keksuccino.persephone.rendering.texture;

import de.keksuccino.persephone.media.image.animated.AnimatedFrameStream;
import de.keksuccino.persephone.media.image.animated.AnimatedFrameUpdate;
import de.keksuccino.persephone.media.image.animated.AnimatedImage;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Decides when an image shows which frame. The time only goes on while {@link #update} gets called, which belongs to the main thread. Everything public works in every thread.
 */
final class ImagePlayback {

    /** After a short hiccup, playback skips ahead to catch up. If it's more than this, it just continues from there. */
    private static final long MAX_LAG_NANOS = 250_000_000L;
    /** For animations that are faster than the frame rate of the game. */
    private static final int MAX_FRAMES_PER_UPDATE = 8;

    private final Output output;

    private volatile int plays = AnimatedImage.INFINITE_PLAYS;
    private volatile Control control;
    private volatile boolean restartRequested;
    /** If all plays are over. */
    private volatile boolean finished;
    private final AtomicInteger completedPlays = new AtomicInteger();

    // Only for the main thread
    private boolean frameShown;
    private boolean startEventPending = true;
    private int shownPlay;
    private long nextFrameNanos;
    /** Since when the visible frame waits for playback to continue, or -1. */
    private long heldSinceNanos = -1L;

    ImagePlayback(@NotNull Output output, boolean playing) {
        this.output = output;
        this.control = playing ? Control.PLAYING : Control.STOPPED;
    }

    /**
     * Has to get called before the first update.
     */
    void setPlays(int plays) {
        this.plays = plays;
    }

    public void play() {
        if (this.finished) this.restart();
        this.control = Control.PLAYING;
    }

    public void pause() {
        if (this.control == Control.PLAYING) this.control = Control.PAUSED;
    }

    public void stop() {
        this.control = Control.STOPPED;
        this.requestRestart();
    }

    public void restart() {
        this.requestRestart();
        this.control = Control.PLAYING;
    }

    public boolean isPlaying() {
        return (this.control == Control.PLAYING) && !this.finished;
    }

    public boolean isPaused() {
        return this.control == Control.PAUSED;
    }

    public boolean isFinished() {
        return this.finished;
    }

    public int getCompletedPlays() {
        return this.completedPlays.get();
    }

    private void requestRestart() {
        this.resetProgress();
        // The main thread can be in the middle of an update that still changes the progress, so it resets it once more when it sees this
        this.restartRequested = true;
    }

    private void resetProgress() {
        this.finished = false;
        this.completedPlays.set(0);
    }

    /**
     * Ends an animation that can't play any further. The visible frame stays.
     */
    void finish() {
        this.finished = true;
    }

    /**
     * Images without an animation count as played once as soon as they are visible, so code that waits for the end of a texture doesn't wait forever.
     */
    void updateStillImage() {
        if (this.restartRequested) {
            this.restartRequested = false;
            this.resetProgress();
        }
        if (this.finished || (this.control != Control.PLAYING)) return;
        this.completedPlays.set(1);
        this.finished = true;
    }

    boolean isFrameShown() {
        return this.frameShown;
    }

    /**
     * Shows all frames that are due.
     */
    void update(@NotNull AnimatedFrameStream stream, long now) {
        if (this.restartRequested) {
            this.restartRequested = false;
            this.resetProgress();
            this.startEventPending = true;
            if (this.frameShown) {
                AnimatedFrameUpdate first = stream.restart();
                this.shownPlay = 0;
                this.nextFrameNanos = now;
                if (first != null) this.showFirstFrame(stream, first, now);
            }
        }
        if (!this.frameShown) {
            AnimatedFrameUpdate first = stream.poll();
            if (first != null) this.showFirstFrame(stream, first, now);
            return;
        }
        if (this.finished) return;
        if (this.control != Control.PLAYING) {
            /*
             * Only the time in which the texture gets rendered while it's paused counts as pause. If two things share a texture, one of them can pause it while the other one still shows it.
             * Counting the time between pause() and play() would make it stand still then.
             */
            if (this.heldSinceNanos < 0L) this.heldSinceNanos = now;
            return;
        }
        if (this.heldSinceNanos >= 0L) {
            // The visible frame continues with the time it had left
            this.nextFrameNanos += Math.max(0L, now - this.heldSinceNanos);
            this.heldSinceNanos = -1L;
            // The first frame was already visible before it started to play
            this.announceStart();
        }
        if ((now - this.nextFrameNanos) > MAX_LAG_NANOS) this.nextFrameNanos = now;
        this.showDueFrames(stream, now);
    }

    private void showDueFrames(@NotNull AnimatedFrameStream stream, long now) {
        // Only the last one of all due frames is really visible, so the ones before it only need an upload if it doesn't replace everything
        AnimatedFrameUpdate due = null;
        for (int count = 0; (count < MAX_FRAMES_PER_UPDATE) && (now >= this.nextFrameNanos); count++) {
            AnimatedFrameUpdate update = stream.poll();
            if (update == null) {
                // The last frame was visible for its full time
                if (stream.isFinished()) this.finishLastPlay();
                break;
            }
            // If the stream dropped frames because nobody rendered the texture, whole plays can be missing, which count as well
            int finishedPlays = update.getPlay() - this.shownPlay;
            if ((finishedPlays > 0) && !this.finishPlays(finishedPlays)) {
                stream.recycle(update);
                break;
            }
            this.shownPlay = update.getPlay();
            this.nextFrameNanos += update.getDelayNanos();
            if (due != null) this.show(stream, due, !update.replacesCanvas(stream.getWidth(), stream.getHeight()));
            due = update;
        }
        if (due != null) this.show(stream, due, true);
    }

    private void showFirstFrame(@NotNull AnimatedFrameStream stream, @NotNull AnimatedFrameUpdate update, long now) {
        this.nextFrameNanos = now + update.getDelayNanos();
        // While it doesn't play, its time only starts later. An older pause would add too much time to it.
        this.heldSinceNanos = (this.control == Control.PLAYING) ? -1L : now;
        this.shownPlay = update.getPlay();
        this.show(stream, update, true);
    }

    private void show(@NotNull AnimatedFrameStream stream, @NotNull AnimatedFrameUpdate update, boolean upload) {
        try {
            if (upload && !update.isContentUnchanged()) this.output.showFrame(update);
            this.frameShown = true;
            if ((update.getFrameIndex() == 0) && (this.control == Control.PLAYING)) this.announceStart();
        } finally {
            stream.recycle(update);
        }
    }

    private void announceStart() {
        if (!this.startEventPending) return;
        this.startEventPending = false;
        this.output.onPlayStarted(this.hasPlaysAfter(this.completedPlays.get() + 1));
    }

    private boolean hasPlaysAfter(int completedPlays) {
        return (this.plays == AnimatedImage.INFINITE_PLAYS) || (completedPlays < this.plays);
    }

    /**
     * @return If there is another play.
     */
    private boolean finishPlays(int count) {
        int completed = this.completedPlays.addAndGet(count);
        boolean playsAgain = this.hasPlaysAfter(completed);
        this.startEventPending = playsAgain;
        // Has to happen before the event, because listeners can start it again
        if (!playsAgain) this.finished = true;
        this.output.onPlayFinished(playsAgain);
        return playsAgain;
    }

    private void finishLastPlay() {
        // The stream could have dropped the end of the last play and all plays before it
        this.completedPlays.set(Math.max(this.completedPlays.get() + 1, this.plays));
        this.finished = true;
        this.output.onPlayFinished(false);
    }

    private enum Control {
        PLAYING,
        PAUSED,
        STOPPED
    }

    interface Output {

        void showFrame(@NotNull AnimatedFrameUpdate update);

        void onPlayStarted(boolean playsAgain);

        void onPlayFinished(boolean playsAgain);

    }

}
