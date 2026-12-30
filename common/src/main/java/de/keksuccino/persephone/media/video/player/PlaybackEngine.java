package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.player.loop.LoopMemory;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Plays one video. This is the heart of the {@link VideoPlayer}, without anything that needs Minecraft, a GPU or a sound card. All times are microseconds.<br><br>
 *
 * <b>Threads:</b> The worker thread ({@link PlaybackWorker}) reads the file and feeds the decoders. The audio thread ({@link AudioFeeder}) moves the decoded audio to the
 * sound card and keeps the clock in sync with it. The render thread only picks the picture that fits to the clock ({@link #renderFrame()}). Everything else can get called by
 * any thread and only writes down what should happen. All fields that aren't final are guarded by {@link #lock}, which never gets held while something slow happens.
 * {@link #pictureLock} makes sure that no picture gets released while another thread copies it, and it always gets locked before {@link #lock}. Copying can take several milliseconds, so the render thread
 * never waits for that lock.<br><br>
 *
 * <b>Timeline:</b> The clock and the timestamps of the decoded pictures and audio don't jump back when the video loops, every loop just starts later on the timeline
 * ({@link #loopStart}). So the start of the next loop gets prepared like any other part of the video, and there is no gap.<br><br>
 *
 * <b>Start:</b> The clock only starts when there are some finished pictures in advance ({@link #preparingPictures}). The decoder needs a moment to get up to speed, especially for
 * the first video, because Java still has to compile it. Without waiting, the first pictures after the start would come too late.<br><br>
 *
 * <b>Nobody watches:</b> When the game renders frames without the video for {@link #INVISIBLE_NANOS}, only the audio goes on. When a video doesn't play for {@link #IDLE_NANOS}, all decoders get
 * freed. They start again on their own at the right position as soon as they are needed. A game that renders nothing at all is something else, see {@link #MAX_FREEZE_NANOS}.<br><br>
 *
 * <b>Loops:</b> Quiet videos only get decoded once. The {@link VideoTrack} records a loop and plays it from its memory afterwards.
 */
final class PlaybackEngine {

    private static final Logger LOGGER = LogManager.getLogger();

    static final long INVISIBLE_NANOS = 2_000_000_000L;
    /**
     * How long the pictures still get decoded while the game doesn't render any frames. It often freezes for some seconds, like while it loads a world, and somebody who watched before still does afterwards. Starting the decoder again
     * would take much longer than going on, because it has to decode everything since the last key frame. There is a limit, because a game with a minimized window can look the same.
     */
    static final long MAX_FREEZE_NANOS = 10_000_000_000L;
    static final long IDLE_NANOS = 30_000_000_000L;
    /** Audio only starts when at least this much of it is there. */
    private static final long MIN_START_AUDIO = 100_000L;
    /** How long the first start of a video waits for more pictures after the first one is there. */
    static final long MAX_FIRST_PREPARATION_NANOS = 1_000_000_000L;
    /**
     * How long every later start waits for more pictures after the first one is there, like after a seek. Shorter than {@link #MAX_FIRST_PREPARATION_NANOS}, because the decoder is fast by then, and
     * nobody wants to wait after a click.
     */
    static final long MAX_PREPARATION_NANOS = 250_000_000L;
    /** A picture still belongs to a chapter if it appears this much too early. Both times are often rounded to milliseconds. It's less than half a picture, even with 240 of them per second. */
    private static final long MAX_ROUNDING = 2_000L;
    /** For how many moments after the current one the subtitles get drawn already. */
    private static final int PREPARED_SUBTITLES = 3;

    final MediaSource source;
    final PictureSink sink;
    final LongSupplier nanoTime;
    final LoopMemory loopMemory;
    final PictureMemory pictureMemory;
    private final Listener listener;
    private final Executor listenerExecutor;
    private final Consumer<AudioFeeder> audioWaker;
    private final AudioFeeder audioFeeder;
    private final PlaybackWorker worker;

    final Object lock = new Object();
    final ReentrantLock pictureLock = new ReentrantLock();
    final MediaClock clock = new MediaClock();
    final PictureQueue pictures = new PictureQueue();
    private final FrameTimeFilter frameTimes = new FrameTimeFilter();
    private final ArrayDeque<Runnable> events = new ArrayDeque<>();

    // What should happen. The volatile fields get written with the lock, but also read without it
    boolean playing;
    /** If the video must not play at the moment, see {@link #setSuspended(boolean)}. */
    private boolean suspended;
    /** If the video should play as soon as it isn't suspended anymore. */
    private boolean playAfterSuspension;
    boolean loop;
    private double speed = 1.0D;
    /** If the sound keeps its pitch at every speed. */
    boolean preservingPitch;
    @Nullable
    volatile Seek pendingSeek;
    /** If the last requested seek wasn't an exact one. */
    private boolean fastSeeking;
    int pendingSteps;
    volatile boolean closed;
    /** If the worker thread has to look for work, although the time it wanted to wait isn't over yet. */
    boolean workRequested;

    // Where playback is
    private VideoPlayerState state = VideoPlayerState.LOADING;
    @Nullable
    private volatile Exception error;
    @Nullable
    volatile MediaInfo info;
    /** If the first picture is or was there. */
    boolean loaded;
    /** If the video waits at its start, because it didn't get started yet or got stopped. */
    boolean atStart = true;
    private boolean ended;
    private int completedCycles;
    /** Where the loop that is playing right now starts on the timeline. */
    long loopStart;
    /** How long one loop is, or -1 if it isn't known yet. */
    long length = -1L;
    private final ChapterTracker chapters = new ChapterTracker();
    /**
     * Pictures that appear before this time on the timeline must not get shown, even if they are still visible for a moment at the current position. Chapters nearly never start exactly when a picture
     * appears, so without this, a jump to a chapter would first show the last picture of the chapter before. Stays the same until the next seek, because the decoder can start again at the same position.
     */
    long pictureStart = Long.MIN_VALUE;
    /** When the video stopped playing or got controlled the last time. */
    long lastUseNanos;

    // Pictures
    /** If playback has to wait for a picture, like after a seek. */
    boolean pictureNeeded = true;
    /** If playback has to wait until the picture queue is full, but never longer than {@link #getPreparationNanos(long)}. Always starts together with {@link #pictureNeeded}. */
    boolean preparingPictures = true;
    /** When the first picture of the current position was there. */
    private long firstPictureNanos;
    /** If the clock ever ran. */
    private boolean startedBefore;
    /** If the current position has a picture that isn't on screen yet. */
    boolean pictureMissing = true;
    /** If the pictures in the queue belong to the position before a seek. */
    boolean picturesOutdated;
    /** If the video decoder has to get started before there are more pictures. */
    boolean videoReleased = true;
    /** The next picture to show, if the worker thread copied its pixels into the sink already, so the render thread doesn't have to do that. It's still in the queue. */
    @Nullable
    DecodedPicture stagedPicture;
    /**
     * If {@link #uploadedPicture} should be on screen already, but the sink couldn't upload it yet. The worker thread must not copy the next picture into the sink before that, because it would appear too
     * early. Only the render thread can replace it, with a newer picture whose time has come.
     */
    private boolean uploadPending;
    /** The last picture that the render thread took out of the queue. It becomes the {@link #shownPicture} as soon as the sink shows it, or the one before it if the sink is too slow, see {@link #uploadPending}. */
    @Nullable
    private ShownPicture uploadedPicture;
    /** The picture that is on screen, NULL if there is none yet. */
    @Nullable
    private ShownPicture shownPicture;
    /** Counts the seeks, because times from before a seek have nothing to do with the ones after it. */
    private int seeks;
    /** The seek that the pictures in the queue belong to. */
    private int picturesSeek;
    long pictureInterval = 1_000_000L / 60L;
    /** When the last frame with the video got rendered. */
    long lastFrameNanos;
    /** When the game rendered its last frame, no matter if with or without the video. */
    private long lastGameFrameNanos;
    /** When the first frame without the video got rendered, if the last frame of the game was one of these. */
    private long unwatchedSinceNanos;
    /** Like {@link #lastFrameNanos}, but smoothed by the {@link FrameTimeFilter}. */
    private long lastFrameTime;
    /** What the clock showed at the start of the last frame. */
    private long lastFramePosition;

    // Audio
    /** The audio track that should play, NULL for none. It takes a moment until the worker thread follows. */
    @Nullable
    private TrackInfo audioSelection;
    /** If somebody chose {@link #audioSelection}, so the default of the file doesn't count. */
    private boolean audioSelected;
    /** Why the audio track that should have played doesn't. */
    @Nullable
    private volatile VideoFormatException audioProblem;
    /** NULL if the video plays without sound. */
    @Nullable
    PcmBuffer audioBuffer;
    /** If the audio buffer doesn't belong to the current position. */
    boolean audioOutdated = true;
    /** Changes when the content of the audio buffer gets outdated, because then everything that is already in the audio output is outdated too. */
    private int audioGeneration;
    /** If the audio output got the first samples since the last time the audio ran out. From then on, it doesn't matter anymore how much is left in the audio buffer. */
    boolean audioStarted;
    /** If everything up to the end of the video is in the audio buffer, so it's normal that it gets empty. */
    boolean audioDrained;

    /**
     * @param listenerExecutor Runs everything that calls the listener, in the same order. Must not run it right away, because the engine holds its lock while it calls the executor. The code of the
     *                         listener could block the render thread then, or lead to a deadlock.
     * @param audioWaker Has to make the audio thread call {@link AudioFeeder#service()} soon. Must not call it directly, because the engine can hold its lock here too, and the feeder belongs to the
     *                   audio thread.
     * @param loopMemory The memory for playing loops without a decoder, normally {@link LoopMemory#SHARED}.
     * @param pictureMemory The memory for the waiting pictures, normally {@link PictureMemory#SHARED}.
     */
    PlaybackEngine(@NotNull MediaSource source, @NotNull PictureSink sink, @NotNull AudioOutput audioOutput, @NotNull Listener listener, @NotNull Executor listenerExecutor, @NotNull Consumer<AudioFeeder> audioWaker, @NotNull LongSupplier nanoTime, @NotNull LoopMemory loopMemory, @NotNull PictureMemory pictureMemory) {
        this.source = source;
        this.sink = sink;
        this.listener = listener;
        this.listenerExecutor = listenerExecutor;
        this.audioWaker = audioWaker;
        this.nanoTime = nanoTime;
        this.loopMemory = loopMemory;
        this.pictureMemory = pictureMemory;
        this.lastFrameNanos = nanoTime.getAsLong();
        this.lastGameFrameNanos = this.lastFrameNanos;
        this.unwatchedSinceNanos = this.lastFrameNanos;
        this.lastFrameTime = this.lastFrameNanos;
        this.lastUseNanos = this.lastFrameNanos;
        this.audioFeeder = new AudioFeeder(this, audioOutput);
        this.worker = new PlaybackWorker(this);
    }

    @NotNull
    PlaybackWorker getWorker() {
        return this.worker;
    }

    @NotNull
    AudioFeeder getAudioFeeder() {
        return this.audioFeeder;
    }

    // -------- Commands --------

    void play() {
        synchronized (this.lock) {
            this.advance(this.nanoTime.getAsLong());
            if (this.isDead() || this.playing) return;
            if (this.suspended) {
                this.playAfterSuspension = true;
                return;
            }
            if (this.ended) this.requestSeek(0L, true);
            this.playing = true;
            this.atStart = false;
            this.pendingSteps = 0;
            this.useDecoders();
        }
        this.wakeAll();
    }

    void pause() {
        synchronized (this.lock) {
            long now = this.nanoTime.getAsLong();
            this.advance(now);
            this.playAfterSuspension = false;
            if (!this.playing) return;
            this.playing = false;
            this.clock.stop(now);
            this.lastUseNanos = now;
            this.updateState();
        }
        this.wakeAll();
    }

    void togglePause() {
        synchronized (this.lock) {
            if (this.isPlayRequested()) {
                this.pause();
            } else {
                this.play();
            }
        }
    }

    /**
     * Pauses the video until it isn't suspended anymore, without changing if it should play. Everything else still works in the meantime.
     */
    void setSuspended(boolean suspended) {
        synchronized (this.lock) {
            if (suspended == this.suspended) return;
            boolean play = this.isPlayRequested();
            this.pause();
            this.suspended = suspended;
            if (play) this.play();
        }
    }

    void stop() {
        synchronized (this.lock) {
            if (this.isDead()) return;
            this.playing = false;
            this.playAfterSuspension = false;
            this.completedCycles = 0;
            if (!this.atStart) this.requestSeek(0L, true);
            this.atStart = true;
            this.updateState();
        }
        this.wakeAll();
    }

    /**
     * @param exact If the picture of exactly this time should get shown, or the key frame before it, which is much faster.
     */
    void seek(long time, boolean exact) {
        synchronized (this.lock) {
            if (this.isDead()) return;
            this.requestSeek(Math.max(0L, time), exact);
            this.atStart = false;
            this.updateState();
        }
        this.wakeAll();
    }

    void seekBy(long difference) {
        synchronized (this.lock) {
            this.seek(this.getTime() + difference, true);
        }
    }

    /**
     * Goes to a place where something new begins, like a chapter. It's an exact seek, but the first picture and the first sound are never from before that place.
     */
    void seekToStart(long time) {
        synchronized (this.lock) {
            if (this.isDead()) return;
            this.seek(time, true);
            // The clock already has the right time, also if the video ends before
            long start = this.clock.get(this.nanoTime.getAsLong());
            // Nothing new begins at the end of the video, so its last picture is the right one
            if (start != this.length) this.pictureStart = start - MAX_ROUNDING;
        }
    }

    /**
     * @return If there was a chapter to go to. After the last one, a looping video goes on with its start.
     */
    boolean seekToNextChapter() {
        synchronized (this.lock) {
            long time = this.getTime();
            if (this.isDead() || this.chapters.getAll().isEmpty()) return false;
            long next = this.chapters.findNext(time);
            if ((next == ChapterTracker.NOT_FOUND) && !this.loop) return false;
            this.seekToStart(Math.max(0L, next));
            return true;
        }
    }

    /**
     * Goes to the start of the current chapter, or to the one before if the current one only just started.
     *
     * @return FALSE if the video has no chapters.
     */
    boolean seekToPreviousChapter() {
        synchronized (this.lock) {
            long time = this.getTime();
            if (this.isDead() || this.chapters.getAll().isEmpty()) return false;
            this.seekToStart(this.chapters.findPrevious(time));
            return true;
        }
    }

    /**
     * Goes to the end of the current chapter.
     *
     * @return FALSE if there is no current chapter.
     */
    boolean skipChapter() {
        synchronized (this.lock) {
            Chapter chapter = this.getChapter();
            if (this.isDead() || (chapter == null)) return false;
            this.seekToStart(Math.min(VideoTrack.END_OF_VIDEO, chapter.endNanos() / 1000L));
            return true;
        }
    }

    /**
     * @param chapters Replaces the chapters of the file, or NULL to use these again.
     */
    void setChapters(@Nullable List<Chapter> chapters) {
        synchronized (this.lock) {
            if (this.isDead()) return;
            this.chapters.setOwnChapters(chapters);
            this.advance(this.nanoTime.getAsLong());
        }
    }

    void stepForward() {
        synchronized (this.lock) {
            this.pause();
            if (this.isDead() || this.ended) return;
            this.atStart = false;
            this.pendingSteps++;
            this.useDecoders();
            this.applySteps();
        }
        this.wakeAll();
    }

    void setLoop(boolean loop) {
        synchronized (this.lock) {
            this.loop = loop;
        }
        this.wakeAll();
    }

    void setSpeed(double speed) {
        synchronized (this.lock) {
            this.speed = speed;
            this.clock.setSpeed(speed, this.nanoTime.getAsLong());
        }
        this.wakeAll();
    }

    void setPreservingPitch(boolean preservingPitch) {
        synchronized (this.lock) {
            this.preservingPitch = preservingPitch;
        }
        this.wakeAll();
    }

    boolean isPreservingPitch() {
        synchronized (this.lock) {
            return this.preservingPitch;
        }
    }

    /**
     * @param track NULL for no sound at all.
     */
    void selectAudio(@Nullable TrackInfo track) {
        synchronized (this.lock) {
            if (this.isDead()) return;
            if ((track != null) && (this.info != null) && !this.info.canPlay(track)) throw new IllegalArgumentException("The video has no audio track like this that can get played");
            this.audioSelection = track;
            this.audioSelected = true;
            this.audioProblem = null;
        }
        this.wakeAll();
    }

    /**
     * Closes the file right away. The threads of the player free everything else as soon as they notice it.
     */
    void close() {
        synchronized (this.lock) {
            if (this.closed) return;
            this.closed = true;
            this.playing = false;
            this.playAfterSuspension = false;
            this.clock.stop(this.nanoTime.getAsLong());
            this.updateState();
        }
        this.source.close();
        this.wakeAll();
    }

    /**
     * Stops playing for good because of a problem.
     */
    void fail(@NotNull Exception problem) {
        synchronized (this.lock) {
            if (this.isDead()) return;
            this.error = problem;
            this.playing = false;
            this.playAfterSuspension = false;
            this.clock.stop(this.nanoTime.getAsLong());
            this.updateState();
            this.addEvent(() -> this.listener.onFailed(problem));
        }
        this.wakeAll();
    }

    private void requestSeek(long time, boolean exact) {
        long now = this.nanoTime.getAsLong();
        if (this.length >= 0L) time = Math.min(time, this.length);
        // The key frames of the seek before can still get shown while dragging a seek bar
        if (exact || !this.fastSeeking) this.picturesOutdated = true;
        this.fastSeeking = !exact;
        this.pictureStart = Long.MIN_VALUE;
        this.pendingSeek = new Seek(time, exact);
        this.seeks++;
        this.pendingSteps = 0;
        this.ended = false;
        this.loopStart = 0L;
        this.lastUseNanos = now;
        this.clock.stop(now);
        this.clock.set(time, now);
    }

    /**
     * If the decoders got freed, the picture of the current position has to be there again before anything else can happen.
     */
    private void useDecoders() {
        this.lastUseNanos = this.nanoTime.getAsLong();
        if (this.videoReleased) this.requirePicture();
        this.updateState();
    }

    private void wakeAll() {
        this.source.wakeWaitingReaders();
        this.wakeWorker();
        this.wakeAudio();
    }

    private void wakeWorker() {
        synchronized (this.lock) {
            this.workRequested = true;
            this.lock.notifyAll();
        }
    }

    void wakeAudio() {
        this.audioWaker.accept(this.audioFeeder);
    }

    // -------- Getters --------

    @NotNull
    VideoPlayerState getState() {
        synchronized (this.lock) {
            this.advance(this.nanoTime.getAsLong());
            return this.state;
        }
    }

    /**
     * If the video plays, or will do so as soon as it can.
     */
    boolean isPlayRequested() {
        synchronized (this.lock) {
            this.advance(this.nanoTime.getAsLong());
            return this.playing || this.playAfterSuspension;
        }
    }

    /**
     * If the video waits at its current position until somebody plays it again. That's not the case while it's only suspended.
     */
    boolean isPaused() {
        synchronized (this.lock) {
            return !this.isPlayRequested() && (this.state == VideoPlayerState.PAUSED);
        }
    }

    /**
     * If the pictures move on right now.
     */
    boolean isRunning() {
        synchronized (this.lock) {
            return this.clock.isRunning();
        }
    }

    boolean isLooping() {
        synchronized (this.lock) {
            return this.loop;
        }
    }

    double getSpeed() {
        synchronized (this.lock) {
            return this.speed;
        }
    }

    /**
     * Current position in the video.
     */
    long getTime() {
        synchronized (this.lock) {
            long now = this.nanoTime.getAsLong();
            this.advance(now);
            long time = Math.max(0L, this.clock.get(now) - this.loopStart);
            return (this.length >= 0L) ? Math.min(time, this.length) : time;
        }
    }

    /**
     * Position of the picture that is on screen, or -1 if there is none yet.
     */
    long getPictureTime() {
        synchronized (this.lock) {
            return (this.shownPicture != null) ? this.shownPicture.position : -1L;
        }
    }

    /**
     * What is on screen right now, or NULL if there is no picture yet.
     */
    @Nullable
    ShownPicture getShownPicture() {
        synchronized (this.lock) {
            return this.shownPicture;
        }
    }

    /**
     * For which times subtitles are needed: first the one of the picture that is on screen, and then a few that come next. Empty if there is no picture yet. Only right after {@link #renderFrame()}.
     */
    @NotNull
    List<SubtitleMoment> getSubtitleMoments() {
        synchronized (this.lock) {
            ShownPicture shown = this.shownPicture;
            if (shown == null) return List.of();
            List<SubtitleMoment> moments = new ArrayList<>(1 + PREPARED_SUBTITLES);
            boolean current = shown.seek == this.seeks;
            long pictureTime = shown.time;
            long time = current ? SubtitleMoment.floor(pictureTime, this.lastFramePosition) : pictureTime;
            long position = shown.position + (time - pictureTime);
            // Nobody watched for a while, so the last picture is from an older loop
            if ((this.length >= 0L) && (position > this.length)) position = Math.floorMod(position, this.length);
            moments.add(new SubtitleMoment(shown.seek, time, position));
            // After a seek, there is nothing to prepare until its first picture is there
            if (this.picturesOutdated || (this.picturesSeek != this.seeks)) return moments;
            for (int i = 0; i < PREPARED_SUBTITLES; i++) {
                DecodedPicture next = current ? this.findNextPicture(pictureTime) : this.pictures.getFirst();
                if (next == null) {
                    // Either the decoder is too slow, or this is the last picture and stays for a while
                    if (!current || (i > 0)) break;
                    time = SubtitleMoment.next(time, pictureTime, Long.MAX_VALUE);
                } else {
                    if (next.timestamp > this.getLastVisibleTime()) break;
                    time = current ? SubtitleMoment.next(time, pictureTime, next.timestamp) : next.timestamp;
                    if (time == next.timestamp) pictureTime = time;
                    current = true;
                }
                moments.add(new SubtitleMoment(this.seeks, time, this.toPosition(time)));
            }
            return moments;
        }
    }

    /**
     * Returns the first picture after a time that can get visible. If the game has fewer frames per second than the video, it leaves some out, and preparing anything for them would only make a slow computer even slower. Needs the lock.
     */
    @Nullable
    private DecodedPicture findNextPicture(long time) {
        DecodedPicture picture = this.pictures.findAfter(time);
        if (!this.clock.isRunning()) return picture;
        long frameLength = Math.max(1L, this.getFrameLength());
        // Twice as much as the pictures have, because the next frames never come exactly when they are expected
        long tolerance = 2L * this.getTolerance();
        while (picture != null) {
            DecodedPicture next = this.pictures.findAfter(picture.timestamp);
            if (next == null) return picture;
            // The first frame that could show the picture. Every frame shows the last one whose time has come
            long frames = Math.max(1L, -Math.floorDiv(this.lastFramePosition + tolerance - picture.timestamp, frameLength));
            if ((this.lastFramePosition + (frames * frameLength)) < (next.timestamp + tolerance)) return picture;
            picture = next;
        }
        return null;
    }

    /**
     * Turns a time of the timeline into a position in the video. Around the end of a loop, the picture on screen can still be the last one of the loop before.
     */
    private long toPosition(long time) {
        long position = time - this.loopStart;
        return (this.length > 0L) ? Math.floorMod(position, this.length) : position;
    }

    /**
     * Returns 0 if it isn't known.
     */
    long getDuration() {
        synchronized (this.lock) {
            if (this.length >= 0L) return this.length;
            MediaInfo info = this.info;
            return (info != null) ? info.duration() : 0L;
        }
    }

    @NotNull
    List<Chapter> getChapters() {
        synchronized (this.lock) {
            return this.chapters.getAll();
        }
    }

    /**
     * Returns the chapter at the current position, or NULL if there is none.
     */
    @Nullable
    Chapter getChapter() {
        synchronized (this.lock) {
            this.advance(this.nanoTime.getAsLong());
            return this.chapters.getCurrent();
        }
    }

    int getCompletedCycles() {
        synchronized (this.lock) {
            this.advance(this.nanoTime.getAsLong());
            return this.completedCycles;
        }
    }

    @Nullable
    Exception getError() {
        return this.error;
    }

    /**
     * Returns NULL if the video plays without sound, or if it isn't loaded yet and nobody chose a track.
     */
    @Nullable
    TrackInfo getAudioSelection() {
        synchronized (this.lock) {
            return this.audioSelection;
        }
    }

    @Nullable
    VideoFormatException getAudioProblem() {
        return this.audioProblem;
    }

    // -------- State, everything here needs the lock --------

    boolean isDead() {
        return this.closed || (this.error != null);
    }

    /**
     * If the clock is allowed to run.
     */
    boolean mayPlay() {
        if (!this.playing || !this.loaded || this.pictureNeeded || (this.pendingSeek != null) || this.isDead()) return false;
        if (this.getPreparationNanos(this.nanoTime.getAsLong()) > 0L) return false;
        if ((this.audioBuffer == null) || this.audioStarted) return true;
        return !this.audioOutdated && (this.audioDrained || (this.audioBuffer.getSize() >= this.audioBuffer.getFrameCount(MIN_START_AUDIO)));
    }

    /**
     * Makes playback wait until the decoder has the picture of the current position and some more after it.
     */
    void requirePicture() {
        this.pictureNeeded = true;
        this.preparingPictures = true;
    }

    /**
     * Has to get called when the picture that got required is there.
     */
    void onPictureReady(long now) {
        this.pictureNeeded = false;
        this.firstPictureNanos = now;
        // From now on, the audio thread can find out how long it has to wait
        if (this.playing) this.wakeAudio();
    }

    /**
     * How long playback waits at most until there are enough pictures, or 0 if it doesn't wait for them. It only depends on the time, so playback also starts when the worker
     * thread is stuck in a slow download.
     */
    long getPreparationNanos(long now) {
        if (!this.preparingPictures || this.pictureNeeded) return 0L;
        return Math.max(0L, (this.startedBefore ? MAX_PREPARATION_NANOS : MAX_FIRST_PREPARATION_NANOS) - (now - this.firstPictureNanos));
    }

    /**
     * Notices when the clock reaches the end of the video. Gets called by everything that looks at the clock, so it doesn't matter which threads are busy.
     */
    void advance(long now) {
        this.stopIfStalled(now);
        if (this.audioBuffer == null) this.updateClockWithoutAudio(now);
        long passedLoops = (this.clock.isRunning() && (this.length >= 0L)) ? ((this.clock.get(now) - this.loopStart) / this.length) : 0L;
        if (passedLoops > 0L) {
            if (this.loop) {
                this.loopStart += passedLoops * this.length;
                this.completedCycles += (int) passedLoops;
                int cycles = this.completedCycles;
                this.addEvent(() -> this.listener.onLooped(cycles));
            } else {
                this.finishPlaying(now);
            }
        }
        if (this.chapters.isActive()) this.updateChapter(now);
        this.updateState();
    }

    private void updateChapter(long now) {
        long time = Math.max(0L, this.clock.get(now) - this.loopStart);
        // At the end of the video, its last chapter isn't over yet
        if (this.length >= 0L) time = Math.min(time, this.length - 1L);
        if (!this.chapters.update(time)) return;
        Chapter chapter = this.chapters.getCurrent();
        this.addEvent(() -> this.listener.onChapterChanged(chapter));
    }

    /**
     * Has to get called once, when the end of the video got found.
     */
    void setLength(long length) {
        this.length = length;
        this.chapters.setDuration(length);
        // Somebody went to a position behind the end while nobody knew where it is. The last picture isn't there then, because the pictures behind the end replaced it. So this has to go to the end again
        if (this.clock.get(this.nanoTime.getAsLong()) > (this.loopStart + length)) this.requestSeek(length, true);
    }

    private void updateClockWithoutAudio(long now) {
        if (this.mayPlay()) {
            this.runClock(now);
        } else {
            this.clock.stop(now);
        }
    }

    /**
     * When a web video doesn't get downloaded fast enough, the picture and the sound have to stop together. There is often still some sound left when the pictures run out, but
     * going on with it would leave out all pictures that come too late.
     */
    private void stopIfStalled(long now) {
        if (!this.clock.isRunning() || this.videoReleased || !this.pictures.isEmpty() || !this.source.isStalled()) return;
        this.requirePicture();
        this.clock.stop(now);
    }

    private void runClock(long now) {
        this.clock.start(now);
        this.startedBefore = true;
        // Nothing may stop the clock again just because there are fewer pictures for a moment
        this.preparingPictures = false;
    }

    private void finishPlaying(long now) {
        this.clock.stop(now);
        this.clock.set(this.loopStart + this.length, now);
        this.playing = false;
        this.ended = true;
        this.completedCycles++;
        this.lastUseNanos = now;
        this.markAudioOutdated();
        this.updateState();
        this.addEvent(this.listener::onEnded);
        this.wakeAudio();
    }

    void updateState() {
        VideoPlayerState oldState = this.state;
        VideoPlayerState newState = this.findState();
        if (newState == oldState) return;
        this.state = newState;
        this.addEvent(() -> this.listener.onStateChanged(oldState, newState));
    }

    @NotNull
    private VideoPlayerState findState() {
        if (this.closed) return VideoPlayerState.CLOSED;
        if (this.error != null) return VideoPlayerState.FAILED;
        if (!this.loaded) return VideoPlayerState.LOADING;
        // Even if everything is there, it takes a moment until the sound card starts and the clock runs
        if (this.playing) return (this.clock.isRunning() || this.mayPlay()) ? VideoPlayerState.PLAYING : VideoPlayerState.BUFFERING;
        if (this.ended) return VideoPlayerState.ENDED;
        return this.atStart ? VideoPlayerState.READY : VideoPlayerState.PAUSED;
    }

    private void addEvent(@NotNull Runnable event) {
        this.events.add(event);
        this.listenerExecutor.execute(this::runNextEvent);
    }

    private void runNextEvent() {
        Runnable event;
        synchronized (this.lock) {
            event = this.events.poll();
        }
        if (event != null) event.run();
    }

    /**
     * Moves to the next picture for every requested step, as far as the pictures are there already.
     */
    void applySteps() {
        while ((this.pendingSteps > 0) && this.loaded && !this.pictureNeeded && (this.pendingSeek == null)) {
            long now = this.nanoTime.getAsLong();
            DecodedPicture picture = this.pictures.findAfter(this.clock.get(now));
            if ((picture == null) || (picture.timestamp > this.getLastVisibleTime())) return;
            this.pendingSteps--;
            this.clock.set(picture.timestamp, now);
            if ((this.length >= 0L) && ((picture.timestamp - this.loopStart) >= this.length)) this.loopStart += this.length;
            this.pictureMissing = true;
            this.markAudioOutdated();
        }
    }

    /**
     * Pictures after this time never get shown. Most of them belong to a next loop that doesn't get played. It can be there anyway, because it gets prepared before the current one ends. The others are at the end of a video whose
     * sound is a bit shorter.
     */
    long getLastVisibleTime() {
        return ((this.length < 0L) || (this.loop && !this.ended)) ? Long.MAX_VALUE : (this.loopStart + this.length - 1L);
    }

    // -------- Changes of the worker thread --------

    void onOpened(@NotNull MediaInfo info, @NotNull List<Chapter> chapters) {
        synchronized (this.lock) {
            this.info = info;
            this.chapters.setDuration(info.duration());
            this.chapters.setFileChapters(chapters);
            if (this.audioSelected && ((this.audioSelection == null) || info.canPlay(this.audioSelection))) return;
            // Somebody chose a track of another file before this one was loaded
            this.audioSelection = info.audioTrack();
            this.audioProblem = info.audioProblem();
        }
    }

    /**
     * More chapters got downloaded.
     */
    void onChaptersFound(@NotNull List<Chapter> chapters) {
        synchronized (this.lock) {
            this.chapters.setFileChapters(chapters);
        }
    }

    /**
     * An audio track can't get played, so the video goes on with the one that played before.
     *
     * @param current NULL if there was no sound before.
     */
    void onAudioProblem(@NotNull TrackInfo track, @Nullable TrackInfo current, @NotNull VideoFormatException problem) {
        LOGGER.warn("[PERSEPHONE] An audio track of a video can't get played: {}", track, problem);
        synchronized (this.lock) {
            // Somebody could have chosen another one in the meantime
            if (!track.equals(this.audioSelection)) return;
            this.audioSelection = current;
            this.audioProblem = problem;
        }
    }

    // -------- Audio, everything here needs the lock --------

    /**
     * Goes on with the sound of another track.
     *
     * @param buffer NULL for no sound at all.
     * @param ready If the buffer belongs to the current position and has enough sound in it. The clock keeps running then. Otherwise, everything waits for the sound like after a seek.
     */
    void replaceAudioBuffer(@Nullable PcmBuffer buffer, boolean ready) {
        long now = this.nanoTime.getAsLong();
        if ((buffer != null) && !ready) this.clock.stop(now);
        // The old limit was the end of the old sound
        this.clock.setLimit(Long.MAX_VALUE, now);
        this.audioBuffer = buffer;
        this.markAudioOutdated();
        this.audioOutdated = !ready;
        this.updateState();
    }

    void markAudioOutdated() {
        this.audioOutdated = true;
        this.audioStarted = false;
        this.audioDrained = false;
        this.audioGeneration++;
    }

    int getAudioGeneration() {
        return this.audioGeneration;
    }

    /**
     * If the video doesn't play for so long that everything that costs memory should get freed.
     */
    boolean isIdle(long now) {
        return !this.playing && !this.pictureNeeded && ((now - this.lastUseNanos) >= IDLE_NANOS);
    }

    void startClock(long now) {
        this.runClock(now);
        this.updateState();
    }

    /**
     * There is no audio left, so everything has to wait until there is more.
     */
    void onAudioRanOut(long now) {
        this.audioStarted = false;
        this.clock.stop(now);
        this.updateState();
    }

    // -------- Render thread --------

    /**
     * Shows the picture that belongs to the current time. Has to get called for every frame in which the video is visible.
     */
    void renderFrame() {
        synchronized (this.lock) {
            if (this.isDead()) return;
            long now = this.nanoTime.getAsLong();
            this.lastFrameTime = this.frameTimes.next(now);
            this.lastFrameNanos = now;
            this.lastGameFrameNanos = now;
            this.unwatchedSinceNanos = now;
            this.advance(now);
            this.lastFramePosition = this.clock.get(this.lastFrameTime);
            // The worker thread sleeps when the video doesn't play, so it wouldn't notice that somebody wants to see the picture now
            if (this.videoReleased && this.pictureMissing) this.wakeWorker();
            if (!this.uploadPending && (this.findPictureToShow(this.lastFrameTime) == null)) return;
        }
        // The worker thread copies a picture at the moment, most likely the one that is due. It's ready for the next frame then
        if (!this.pictureLock.tryLock()) return;
        try {
            DecodedPicture picture;
            boolean staged;
            synchronized (this.lock) {
                if (this.closed) return;
                picture = this.findPictureToShow(this.lastFrameTime);
                staged = picture == this.stagedPicture;
                if (picture != null) {
                    this.pictures.take(picture);
                    this.stagedPicture = null;
                    this.pictureMissing = false;
                    this.uploadPending = true;
                    this.uploadedPicture = new ShownPicture(this.picturesSeek, picture.timestamp, this.toPosition(picture.timestamp), picture.width, picture.height, picture.colors);
                }
                if (!this.uploadPending) return;
            }
            UploadResult result;
            try {
                if ((picture != null) && !staged) this.sink.stage(picture);
                result = this.sink.uploadStaged(picture);
            } finally {
                if (picture != null) picture.release();
            }
            synchronized (this.lock) {
                this.uploadPending = result != UploadResult.LATEST;
                // An older one also counts. The latest one follows in a moment, and without this, nothing would ever get shown on a computer that is always too slow
                if (result != UploadResult.NOTHING) this.shownPicture = this.uploadedPicture;
                this.wakeWorker();
            }
        } finally {
            this.pictureLock.unlock();
        }
    }

    /**
     * Has to get called for every frame of the game in which the video isn't visible. Without that, it would look like the game is frozen, see {@link #isVisible(long)}.
     */
    void skipFrame() {
        synchronized (this.lock) {
            long now = this.nanoTime.getAsLong();
            // The first one after a frame with the video. The time between both doesn't count, because the game could have been frozen
            if (this.lastGameFrameNanos == this.lastFrameNanos) this.unwatchedSinceNanos = now;
            this.lastGameFrameNanos = now;
        }
    }

    @Nullable
    private DecodedPicture findPictureToShow(long frameTime) {
        if (this.picturesOutdated) return null;
        long tolerance = this.getTolerance();
        long time = Math.min(this.clock.get(frameTime), this.getLastVisibleTime() - tolerance);
        DecodedPicture picture = this.pictures.findDue(time, tolerance);
        if ((picture != null) || !this.pictureMissing) return picture;
        // The first picture of a video can come a bit later than the start of the video
        return this.hasPictureToShow() ? this.pictures.getFirst() : null;
    }

    /**
     * How much too early or too late a picture can get shown so that they come in regular intervals. Needs the lock.
     */
    private long getTolerance() {
        return this.clock.isRunning() ? (Math.min(this.getFrameLength(), this.pictureInterval) / 4L) : 0L;
    }

    /**
     * How much of the video passes between two frames of the game. Needs the lock.
     */
    private long getFrameLength() {
        return (long) ((this.frameTimes.getInterval() / 1000L) * this.speed);
    }

    /**
     * If the next picture belongs to a part of the video that gets shown. Needs the lock.
     */
    boolean hasPictureToShow() {
        DecodedPicture first = this.pictures.getFirst();
        return (first != null) && (first.timestamp <= this.getLastVisibleTime());
    }

    /**
     * Returns the picture that will most likely get shown in the next frame, or NULL if there is none or it's in the sink already. Needs the lock.
     */
    @Nullable
    DecodedPicture findPictureToStage(long now) {
        if (this.uploadPending || !this.isVisible(now) || (!this.clock.isRunning() && !this.pictureMissing)) return null;
        DecodedPicture picture = this.findPictureToShow(this.lastFrameTime + this.frameTimes.getInterval());
        if ((picture == null) && !this.picturesOutdated) picture = this.pictures.getFirst();
        return (picture == this.stagedPicture) ? null : picture;
    }

    /**
     * If nobody looked at the video for so long, or it didn't play for so long, that not even its recorded loop is worth its memory anymore. Needs the lock.
     */
    boolean isForgotten(long now) {
        return this.isIdle(now) || ((now - this.lastFrameNanos) >= IDLE_NANOS);
    }

    /**
     * If somebody looked at the video a moment ago, or did that right before the game froze. Needs the lock.
     */
    boolean isVisible(long now) {
        return ((this.lastGameFrameNanos - this.unwatchedSinceNanos) < INVISIBLE_NANOS) && ((now - this.lastGameFrameNanos) < MAX_FREEZE_NANOS);
    }

    // -------- Waiting of the worker thread --------

    /**
     * Has to get called before looking for work, so nothing that happens after that gets missed.
     */
    void clearWorkRequest() {
        synchronized (this.lock) {
            this.workRequested = false;
        }
    }

    /**
     * Waits until something changes or the time is over.
     */
    void awaitWorkRequest(long nanos) throws InterruptedException {
        synchronized (this.lock) {
            if (!this.workRequested) this.lock.wait(Math.max(1L, nanos / 1_000_000L));
        }
    }

    /**
     * Has to get called when the worker thread starts the last requested seek and empties the queue. All pictures that get added from now on belong to that seek. Needs the lock.
     */
    void onPicturesOutdated() {
        this.picturesSeek = this.seeks;
    }

    record Seek(long time, boolean exact) {
    }

    /**
     * @param seek Number of the seek it belongs to.
     * @param time When it appears on the timeline.
     * @param position When it appears in the video.
     */
    record ShownPicture(int seek, long time, long position, int width, int height, @NotNull VideoColors colors) {
    }

    /**
     * Gets called by the listener executor.
     */
    interface Listener {

        void onStateChanged(@NotNull VideoPlayerState oldState, @NotNull VideoPlayerState newState);

        /**
         * @param completedCycles How many times the video got played completely.
         */
        void onLooped(int completedCycles);

        void onEnded();

        /**
         * @param chapter NULL if the current position doesn't belong to a chapter.
         */
        void onChapterChanged(@Nullable Chapter chapter);

        void onFailed(@NotNull Exception problem);

    }

}
