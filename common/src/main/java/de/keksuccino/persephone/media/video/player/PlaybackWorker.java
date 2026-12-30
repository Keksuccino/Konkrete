package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.player.PlaybackEngine.Seek;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

/**
 * Everything a {@link PlaybackEngine} does on its worker thread: opening the video, reading it, feeding the decoders and preparing the next loop. All methods belong to the
 * worker thread.
 */
final class PlaybackWorker {

    /** The return value of {@link #work()} when the engine is closed. */
    static final long FINISHED = -1L;
    /** The return value of {@link #work()} when there is nothing to do until something changes. */
    static final long WAIT_FOR_CHANGE = Long.MAX_VALUE;
    private static final long PLAYING_WAIT_NANOS = 50_000_000L;
    private static final long PICTURE_WAIT_MILLIS = 5L;
    /** Picture and sound rarely end at exactly the same time. If the difference is smaller than this, the longer one gets cut off, because a pause would be more annoying. */
    private static final long MAX_CUT_OFF = 100_000L;
    /** If the sound is only this many pictures longer, the last picture stays a bit longer instead, so nothing of the sound is missing. */
    private static final double MAX_LONGER_PICTURES = 1.5D;
    private static final long MIN_LENGTH = 10_000L;
    /** How often a web video gets asked for chapters that aren't downloaded yet. */
    private static final long CHAPTER_CHECK_NANOS = 1_000_000_000L;
    /** How much of another audio track has to be ready before it replaces the old one. More than {@link PlaybackEngine#mayPlay()} needs, because some time passes until the audio thread gets it. */
    private static final long NEXT_AUDIO_LENGTH = 300_000L;

    private final PlaybackEngine engine;
    private final Object lock;
    @Nullable
    private volatile Media media;
    private VideoTrack video;
    /** NULL if the video plays without sound. */
    @Nullable
    private AudioTrack audio;
    /** An audio track that somebody chose while the video plays. The old one goes on until there is enough sound of this one, so nothing has to stop. */
    @Nullable
    private AudioTrack nextAudio;
    /** The last seek that got started. */
    @Nullable
    private Seek activeSeek;
    /** If the file has chapters in a part that isn't downloaded yet. That's normally its end. */
    private boolean chaptersMissing;
    private long chapterCheckNanos;

    PlaybackWorker(@NotNull PlaybackEngine engine) {
        this.engine = engine;
        this.lock = engine.lock;
    }

    /**
     * Works until the engine gets closed.
     */
    void run() {
        try {
            long wait;
            while ((wait = this.work()) != FINISHED) {
                if (wait > 0L) this.engine.awaitWorkRequest(wait);
            }
        } catch (InterruptedException ex) {
            this.engine.close();
            this.releaseEverything();
        }
    }

    /**
     * Does the next small piece of work.
     *
     * @return How many nanoseconds the thread can wait if nothing changes until then, or {@link #FINISHED}.
     */
    long work() throws InterruptedException {
        this.engine.clearWorkRequest();
        try {
            if (this.isDead()) {
                this.releaseEverything();
                return this.engine.closed ? FINISHED : WAIT_FOR_CHANGE;
            }
            return this.play();
        } catch (PacketReader.CancelledException ex) {
            // The next call takes care of what is more important
            this.activeSeek = null;
        } catch (IOException | RuntimeException ex) {
            this.engine.fail(ex);
        } catch (OutOfMemoryError | StackOverflowError | LinkageError ex) {
            this.engine.fail(new IOException("Unexpected error while playing a video", ex));
        }
        return 0L;
    }

    private boolean isDead() {
        synchronized (this.lock) {
            return this.engine.isDead();
        }
    }

    private long play() throws IOException, InterruptedException {
        if (this.media == null) this.open();
        // Has to come first, because a video only gets recorded if it's known at its start that it loops
        this.updateLooping();
        this.startPendingSeek();
        this.updateVideoTrack();
        this.updateAudioSelection();
        this.updateAudioTrack();
        if (this.chaptersMissing) this.updateChapters();
        boolean worked = false;
        if (!this.video.isReleased()) {
            worked = this.video.pump();
            this.checkPictures();
            worked |= this.stageNextPicture();
        }
        if ((this.audio != null) && !this.audio.isReleased()) worked |= this.audio.fill();
        if (this.nextAudio != null) worked |= this.nextAudio.fill();
        worked |= this.prepareNextLoop();
        this.switchToNextAudio();
        this.checkAudio();
        if (worked || (!this.video.isReleased() && this.video.awaitPicture(PICTURE_WAIT_MILLIS))) return 0L;
        return this.getWaitTime();
    }

    private void open() throws IOException {
        // A seek can't cancel opening the video, because it needs the opened video itself
        Media media = this.engine.source.open(() -> this.engine.closed || ((this.media != null) && (this.engine.pendingSeek != null)));
        this.video = new VideoTrack(media, this.engine.pictures, this.engine.clock, this.lock, this.engine.nanoTime, this.engine.loopMemory, this.engine.pictureMemory);
        // Everybody who waits for the video to be loaded expects its chapters to be there too. This still belongs to opening the video, because it can wait for the rest of the header
        List<Chapter> chapters = media.readChapters();
        this.chaptersMissing = media.hasMissingChapters();
        // From here on, a seek can cancel everything that waits
        this.media = media;
        this.engine.onOpened(media.getInfo(), chapters);
        this.chapterCheckNanos = this.engine.nanoTime.getAsLong();
        // Has to be there before the clock runs for the first time, otherwise the video would start without sound
        this.updateAudioSelection();
        synchronized (this.lock) {
            if (this.engine.pendingSeek == null) this.engine.pendingSeek = new Seek(0L, true);
        }
    }

    private void updateChapters() throws IOException {
        long now = this.engine.nanoTime.getAsLong();
        if ((now - this.chapterCheckNanos) < CHAPTER_CHECK_NANOS) return;
        this.chapterCheckNanos = now;
        this.engine.onChaptersFound(this.media.readChapters());
        this.chaptersMissing = this.media.hasMissingChapters();
    }

    private void updateLooping() {
        boolean loop;
        synchronized (this.lock) {
            loop = this.engine.loop;
        }
        this.video.setLooping(loop);
    }

    private void startPendingSeek() throws IOException {
        Seek seek;
        long pictureStart;
        long lastVisibleTime;
        synchronized (this.lock) {
            seek = this.engine.pendingSeek;
            pictureStart = this.engine.pictureStart;
            lastVisibleTime = this.engine.getLastVisibleTime();
            if (seek == null) return;
            if (!seek.exact() && this.isFastSeekUnfinished()) return;
            this.engine.pendingSeek = null;
            this.engine.picturesOutdated = false;
            this.engine.onPicturesOutdated();
            this.engine.requirePicture();
            this.engine.pictureMissing = true;
            this.engine.clock.setLimit(Long.MAX_VALUE, this.engine.nanoTime.getAsLong());
            this.engine.markAudioOutdated();
            this.clearPictures();
        }
        this.activeSeek = seek;
        long duration = this.engine.getDuration();
        long time = (duration > 0L) ? Math.min(seek.time(), duration) : seek.time();
        this.setVideoReleased(false);
        if (seek.exact()) {
            this.video.start(0L, Math.min(time, lastVisibleTime), pictureStart);
        } else {
            time = this.video.startAtKeyFrame(0L, time);
        }
        synchronized (this.lock) {
            if (this.engine.pendingSeek == null) this.engine.clock.set(time, this.engine.nanoTime.getAsLong());
        }
    }

    /**
     * While somebody drags a seek bar, every key frame gets shown before the next seek starts. Otherwise, there would be nothing to see until the mouse stops.
     */
    private boolean isFastSeekUnfinished() {
        if ((this.activeSeek == null) || this.activeSeek.exact() || this.engine.picturesOutdated) return false;
        // Waiting for a picture that never gets shown would take forever, like after a seek to a broken key frame
        return this.engine.pictureNeeded || (this.engine.pictureMissing && this.engine.hasPictureToShow() && this.engine.isVisible(this.engine.nanoTime.getAsLong()));
    }

    /**
     * Starts and stops the video decoder, depending on if somebody needs its pictures.
     */
    private void updateVideoTrack() throws IOException {
        long time;
        long loopStart;
        long pictureStart;
        long lastVisibleTime;
        boolean needed;
        boolean tooFarBehind;
        boolean forgotten;
        synchronized (this.lock) {
            long now = this.engine.nanoTime.getAsLong();
            boolean visible = this.engine.isVisible(now);
            forgotten = this.engine.isForgotten(now);
            boolean playing = this.engine.playing;
            time = this.engine.clock.get(now);
            loopStart = this.engine.loopStart;
            pictureStart = this.engine.pictureStart;
            lastVisibleTime = this.engine.getLastVisibleTime();
            needed = this.engine.pictureNeeded || (this.engine.pendingSteps > 0) || (visible && (playing || this.engine.pictureMissing));
            if (!needed && !this.video.isReleased() && (playing || this.engine.isIdle(now))) {
                if (playing || (this.engine.pictures.findDue(time, 0L) != null)) this.engine.pictureMissing = true;
                this.engine.videoReleased = true;
                // Nobody sees if the first pictures come too late
                this.engine.preparingPictures = false;
                this.clearPictures();
            }
            needed |= !this.engine.videoReleased;
            tooFarBehind = this.engine.clock.isRunning() && (this.video.getOffset() < loopStart) && ((time - this.video.getPosition()) > VideoTrack.JUMP_LATENESS);
        }
        if (!needed) {
            this.video.release();
            if (forgotten) this.video.forgetLoop();
        } else if (this.video.isReleased() || tooFarBehind) {
            this.setVideoReleased(false);
            this.video.start(loopStart, Math.min(time, lastVisibleTime), pictureStart);
        }
    }

    private void setVideoReleased(boolean released) {
        synchronized (this.lock) {
            this.engine.videoReleased = released;
        }
    }

    private void clearPictures() {
        this.engine.pictures.clear();
        this.engine.stagedPicture = null;
    }

    /**
     * Follows the choice of the user. While the video plays, the new track only gets prepared here, see {@link #switchToNextAudio()}.
     */
    private void updateAudioSelection() throws IOException {
        TrackInfo selection = this.engine.getAudioSelection();
        if ((this.nextAudio != null) && !this.nextAudio.getInfo().equals(selection)) {
            this.nextAudio.close();
            this.nextAudio = null;
        }
        TrackInfo current = (this.audio != null) ? this.audio.getInfo() : null;
        if (Objects.equals(selection, current)) return;
        if (selection == null) {
            this.replaceAudio(null, false);
            return;
        }
        if (this.nextAudio == null) {
            try {
                this.nextAudio = new AudioTrack(this.media, selection, this.lock);
            } catch (VideoFormatException ex) {
                this.engine.onAudioProblem(selection, current, ex);
                return;
            }
        }
        long time;
        long loopStart;
        boolean audible;
        synchronized (this.lock) {
            time = this.engine.clock.get(this.engine.nanoTime.getAsLong());
            loopStart = this.engine.loopStart;
            audible = this.isNextAudioAudible();
        }
        if (!audible) {
            this.replaceAudio(this.nextAudio, false);
        } else if (!this.nextAudio.wasStarted() && !this.startAudio(this.nextAudio, current, loopStart, time)) {
            this.nextAudio.close();
            this.nextAudio = null;
        }
    }

    /**
     * Starts an audio track at a position. A web video can have more data by now than when it got opened, so it can turn out here that nobody can play the track, because it has another codec than what
     * its header says. That's no reason to stop the video.
     *
     * @param current The track that plays if this one can't, or NULL for none.
     * @return FALSE if the track can't get played.
     */
    private boolean startAudio(@NotNull AudioTrack track, @Nullable TrackInfo current, long loopStart, long time) throws IOException {
        try {
            track.start(loopStart, time);
            return true;
        } catch (VideoFormatException ex) {
            this.engine.onAudioProblem(track.getInfo(), current, ex);
            return false;
        }
    }

    /**
     * If the video plays right now, so nobody should notice that the next audio track still needs a moment. Otherwise, it just starts like the audio after a seek. Needs the lock.
     */
    private boolean isNextAudioAudible() {
        return this.engine.clock.isRunning() && (this.engine.pendingSeek == null) && ((this.engine.audioBuffer == null) || !this.engine.audioOutdated);
    }

    /**
     * Goes over to the next audio track as soon as it has enough sound after the current time.
     */
    private void switchToNextAudio() {
        if (this.nextAudio == null) return;
        synchronized (this.lock) {
            if (!this.isNextAudioAudible()) return;
            long time = this.engine.clock.get(this.engine.nanoTime.getAsLong());
            // Nobody plays this buffer yet. Without making space, it would stay full of old sound forever if getting ready took too long
            this.nextAudio.getBuffer().skipTo(time);
            if (!this.nextAudio.isDrained() && (this.nextAudio.getBuffer().getEndTime() < (time + NEXT_AUDIO_LENGTH))) return;
        }
        this.replaceAudio(this.nextAudio, true);
    }

    /**
     * @param ready If the new track is at the current position already, so the clock can go on without a pause.
     */
    private void replaceAudio(@Nullable AudioTrack track, boolean ready) {
        AudioTrack oldTrack = this.audio;
        this.audio = track;
        this.nextAudio = null;
        synchronized (this.lock) {
            this.engine.replaceAudioBuffer((track != null) ? track.getBuffer() : null, ready);
        }
        this.engine.wakeAudio();
        if (oldTrack != null) oldTrack.close();
    }

    private void updateAudioTrack() throws IOException {
        if (this.audio == null) return;
        long time;
        long loopStart;
        int generation;
        boolean start;
        boolean release;
        synchronized (this.lock) {
            long now = this.engine.nanoTime.getAsLong();
            time = this.engine.clock.get(now);
            loopStart = this.engine.loopStart;
            generation = this.engine.getAudioGeneration();
            boolean idle = this.engine.isIdle(now);
            // The start gets prepared early, so the video plays right away when somebody starts it
            boolean needed = this.engine.playing || (this.engine.atStart && !idle);
            start = needed && this.engine.audioOutdated && (this.engine.pendingSeek == null) && !this.isFastSeekUnfinished();
            release = idle && !this.audio.isReleased();
            if (release) this.engine.markAudioOutdated();
        }
        if (release) {
            this.audio.release();
            this.engine.wakeAudio();
        }
        if (!start) return;
        if (!this.startAudio(this.audio, null, loopStart, time)) {
            this.replaceAudio(null, false);
            return;
        }
        synchronized (this.lock) {
            if (generation == this.engine.getAudioGeneration()) this.engine.audioOutdated = false;
        }
    }

    private void checkPictures() throws IOException {
        synchronized (this.lock) {
            long now = this.engine.nanoTime.getAsLong();
            this.engine.pictureInterval = this.video.getInterval();
            if (this.engine.pictureNeeded && (!this.engine.pictures.isEmpty() || this.video.isDrained())) {
                if (!this.video.hadPicture()) {
                    VideoFormatException problem = this.video.getLastProblem();
                    throw (problem != null) ? problem : new VideoFormatException(Problem.BROKEN_DATA, "no pictures");
                }
                this.engine.onPictureReady(now);
                this.engine.loaded = true;
                DecodedPicture picture = this.engine.pictures.getFirst();
                MediaInfo info = this.engine.info;
                if ((picture != null) && ((info.width() <= 0) || (info.height() <= 0))) this.engine.info = info.withSize(picture.width, picture.height);
            }
            if (!this.engine.pictureNeeded && this.video.hasEnoughPictures()) this.engine.preparingPictures = false;
            this.engine.applySteps();
            // There is no next picture
            if (this.video.isDrained() && (!this.engine.loop || (this.engine.length < 0L))) this.engine.pendingSteps = 0;
            // Everything from the current position up to the end is broken, so the picture will never come. Waiting for it would keep the decoder forever
            if (!this.engine.pictureNeeded && !this.engine.loop && this.engine.pictures.isEmpty() && this.video.isDrained()) this.engine.pictureMissing = false;
            // Has to come first. If the video is over, the clock goes back to its end here. Otherwise, the pictures of a next loop that doesn't get played anymore would replace the last picture
            this.engine.advance(now);
            // Keeps the video in sync for a while when the game doesn't render. The render thread itself decides about the pictures that are just a bit late
            if (this.engine.clock.isRunning()) this.engine.pictures.dropLate(this.engine.clock.get(now) - this.engine.pictureInterval);
        }
    }

    /**
     * Copies the pixels of the next picture before the render thread needs them.
     */
    private boolean stageNextPicture() {
        this.engine.pictureLock.lock();
        try {
            DecodedPicture picture;
            synchronized (this.lock) {
                picture = this.engine.findPictureToStage(this.engine.nanoTime.getAsLong());
            }
            if (picture == null) return false;
            this.engine.sink.stage(picture);
            synchronized (this.lock) {
                this.engine.stagedPicture = picture;
            }
        } finally {
            this.engine.pictureLock.unlock();
        }
        return true;
    }

    /**
     * Both tracks go on with the next loop as soon as they are at the end of the video, long before the clock gets there.
     */
    private boolean prepareNextLoop() throws IOException {
        long length;
        boolean loop;
        synchronized (this.lock) {
            length = this.engine.length;
            loop = this.engine.loop;
        }
        if (length < 0L) {
            length = this.findLength();
            if (length < 0L) return false;
            synchronized (this.lock) {
                this.engine.setLength(length);
            }
        }
        boolean worked = this.prepareNextLoop(this.audio, length, loop) | this.prepareNextLoop(this.nextAudio, length, loop);
        if (loop && !this.video.isReleased() && this.video.isReadyForNextLoop()) {
            this.video.startNextLoop(this.video.getOffset() + length);
            worked = true;
        }
        return worked;
    }

    private boolean prepareNextLoop(@Nullable AudioTrack track, long length, boolean loop) throws IOException {
        if (track == null) return false;
        boolean worked = false;
        long end = track.getOffset() + length;
        if (!track.isEnded() && track.hasEverythingUntil(end)) {
            track.endLoop(end);
            worked = true;
        }
        if (loop && track.isDrained()) {
            track.startNextLoop(end);
            worked = true;
        }
        return worked;
    }

    /**
     * Finds out how long the video is as soon as that's possible without waiting.
     */
    private long findLength() throws IOException {
        long videoEnd = this.video.getEnd();
        if (this.audio == null) {
            // Nobody decodes the video at the moment, so it never gets to its end on its own
            if ((videoEnd < 0L) && this.video.isReleased()) videoEnd = this.video.findApproximateEnd();
            return (videoEnd >= 0L) ? Math.max(MIN_LENGTH, videoEnd) : -1L;
        }
        long audioEnd = this.audio.getEnd();
        if (audioEnd < 0L) return -1L;
        // The audio is read much further than the video, so the end of the video has to get searched to have enough time for preparing the next loop
        if (videoEnd < 0L) videoEnd = this.video.findEnd();
        boolean similar = (audioEnd > 0L) && (Math.abs(videoEnd - audioEnd) <= MAX_CUT_OFF);
        boolean cutAudio = similar && (audioEnd > (videoEnd + (MAX_LONGER_PICTURES * this.video.getInterval())));
        long length = similar ? (cutAudio ? videoEnd : audioEnd) : Math.max(videoEnd, audioEnd);
        return Math.max(MIN_LENGTH, length);
    }

    private void checkAudio() {
        if (this.audio == null) return;
        boolean wake;
        synchronized (this.lock) {
            this.engine.audioDrained = !this.engine.audioOutdated && this.audio.isDrained();
            wake = this.engine.mayPlay() && !this.engine.clock.isRunning();
        }
        if (wake) this.engine.wakeAudio();
    }

    private long getWaitTime() {
        synchronized (this.lock) {
            long now = this.engine.nanoTime.getAsLong();
            // Nobody else notices the end of a video without audio that isn't visible
            this.engine.advance(now);
            if (this.engine.playing || (this.engine.pendingSeek != null)) return PLAYING_WAIT_NANOS;
            // The recorded loop gets freed later than the decoder
            boolean released = this.video.isReleased() && !this.video.hasRecording() && ((this.audio == null) || this.audio.isReleased());
            long wait = released ? WAIT_FOR_CHANGE : ((this.engine.lastUseNanos + PlaybackEngine.IDLE_NANOS) - now);
            // Somebody still watches and needs the decoder for a picture, although nothing happened for so long. Nobody tells when that's over
            if (wait <= 0L) wait = PlaybackEngine.INVISIBLE_NANOS;
            return this.chaptersMissing ? Math.min(CHAPTER_CHECK_NANOS, wait) : wait;
        }
    }

    private void releaseEverything() {
        this.engine.pictureLock.lock();
        try {
            synchronized (this.lock) {
                this.clearPictures();
            }
            // After an error, the last picture stays on screen until the engine gets closed
            if (this.engine.closed) this.engine.sink.close();
        } finally {
            this.engine.pictureLock.unlock();
        }
        if (this.video != null) this.video.close();
        if (this.audio != null) this.audio.close();
        if (this.nextAudio != null) this.nextAudio.close();
        this.nextAudio = null;
        if (this.media != null) this.media.close();
        this.engine.source.close();
    }

}
