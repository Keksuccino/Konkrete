package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.player.loop.LoopMemory;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.BooleanSupplier;

/**
 * Runs a {@link PlaybackEngine} on fake time in a single thread: every step lets one part of a millisecond pass and then calls everything that is due.
 */
final class PlaybackSimulation implements PlaybackEngine.Listener, PictureSink {

    private static final long STEP_NANOS = 250_000L;

    /** Starts close to the point where the numbers get negative, because real clocks can have any value. */
    private long now = -500_000_000L;
    final FakeMedia media;
    final FakeAudioOutput audio;
    final PlaybackEngine engine;
    final LoopMemory loopMemory;
    private final ArrayDeque<Runnable> events = new ArrayDeque<>();
    private final Random random = new Random(1234L);

    /** 0 while the game is frozen. */
    double rendersPerSecond = 60.0D;
    /** If the rendered frames show the video. */
    boolean watched = true;
    /** How much the moments differ at which the game asks for the picture. */
    long renderJitterNanos = 2_000_000L;
    private long nextRender;
    private long renderTime;
    private boolean workerBlocked;
    int workPerStep = 4;
    /**
     * If the worker thread only works when its real thread would be awake. Then it gets noticed if nobody wakes it up. Otherwise, it works in every step, so nothing depends on how long it sleeps, and two simulations show exactly the
     * same.
     */
    boolean workerSleeps;
    private long workerDue;
    private long audioDue;
    private boolean finished;

    final List<Shown> shown = new ArrayList<>();
    final List<VideoPlayerState> states = new ArrayList<>();
    /** Every chapter that the listener heard about, also NULL. */
    final List<Chapter> chapterChanges = new ArrayList<>();
    int loops;
    int ends;
    int failures;
    int renderedFrames;
    boolean sinkClosed;
    /** How often the worker thread did something. */
    int work;
    private long stagedTime = -1L;
    /** Only every nth frame can upload something. */
    int uploadInterval = 1;
    /** For how many tries the sink still shows older pictures, because preparing them takes too long. */
    int olderPictures;
    @Nullable
    private DecodedPicture stagedPicture;
    /** How many times the engine tried to show the staged picture. */
    private int tries;

    /** NULL for videos without subtitles, see {@link #showSubtitles(SubtitleSimulation)}. */
    @Nullable
    SubtitleSimulation subtitles;
    @Nullable
    SubtitleWorker subtitleWorker;
    /** What the subtitles in the last rendered frame belong to. */
    @Nullable
    SubtitleMoment subtitleMoment;
    /** What got requested in the last rendered frame. */
    private List<SubtitleMoment> preparedMoments = List.of();
    /** How many frames had a new picture that nobody knew about in the frame before, so its subtitles couldn't be ready. */
    int surprises;
    final List<Exception> subtitleProblems = new ArrayList<>();
    boolean subtitlesFinished;
    private long subtitlesDue;

    /**
     * There is enough memory for playing every loop without a decoder.
     */
    PlaybackSimulation(int frames, double framesPerSecond, int keyFrameInterval, int audioFrames) {
        this(frames, framesPerSecond, keyFrameInterval, audioFrames, new LoopMemory(1L << 30));
    }

    PlaybackSimulation(int frames, double framesPerSecond, int keyFrameInterval, int audioFrames, @NotNull LoopMemory loopMemory) {
        this(frames, framesPerSecond, keyFrameInterval, audioFrames, loopMemory, new PictureMemory(1L << 30));
    }

    PlaybackSimulation(int frames, double framesPerSecond, int keyFrameInterval, int audioFrames, @NotNull LoopMemory loopMemory, @NotNull PictureMemory pictureMemory) {
        this.loopMemory = loopMemory;
        this.media = new FakeMedia(frames, framesPerSecond, keyFrameInterval, audioFrames, () -> this.now);
        this.audio = new FakeAudioOutput(() -> this.now);
        this.engine = new PlaybackEngine(this.media, this, this.audio, this, this.events::add, feeder -> this.audioDue = this.now, () -> this.now, this.loopMemory, pictureMemory);
        this.workerDue = this.now;
        this.audioDue = this.now;
        this.nextRender = this.now;
        this.subtitlesDue = this.now;
        this.renderTime = this.now;
    }

    @NotNull
    PlaybackSimulation run(double milliseconds) {
        long end = this.now + (long) (milliseconds * 1_000_000.0D);
        while (this.now < end) {
            this.now += STEP_NANOS;
            this.step();
        }
        return this;
    }

    /**
     * Lets time pass while none of the threads gets to do anything, like when the whole computer is busy.
     */
    void freeze(double milliseconds) {
        this.now += (long) (milliseconds * 1_000_000.0D);
    }

    void setWorkerBlocked(boolean blocked) {
        this.workerBlocked = blocked;
    }

    private void step() {
        if (!this.workerBlocked && !this.finished && (!this.workerSleeps || this.engine.workRequested || ((this.workerDue - this.now) <= 0L))) {
            try {
                for (int i = 0; i < this.workPerStep; i++) {
                    long wait = this.engine.getWorker().work();
                    this.workerDue = this.now + Math.min(wait, 3_600_000_000_000L);
                    if (wait == PlaybackWorker.FINISHED) this.finished = true;
                    if (wait != 0L) break;
                    this.work++;
                }
            } catch (InterruptedException ex) {
                throw new AssertionError(ex);
            }
        }
        if ((this.subtitleWorker != null) && !this.subtitlesFinished && ((this.subtitlesDue - this.now) <= 0L)) {
            this.runSubtitleWorker();
        }
        if ((this.audioDue - this.now) <= 0L) {
            long wait = this.engine.getAudioFeeder().service();
            this.audioDue = this.now + ((wait == AudioFeeder.WAIT_FOR_CHANGE) ? 3_600_000_000_000L : wait);
        }
        if ((this.rendersPerSecond > 0.0D) && ((this.nextRender - this.now) <= 0L)) {
            if (this.watched) {
                this.engine.renderFrame();
                this.renderedFrames++;
                if (this.subtitles != null) this.updateSubtitles();
            } else {
                this.engine.skipFrame();
            }
            long interval = (long) (1_000_000_000.0D / this.rendersPerSecond);
            this.renderTime = Math.max(this.renderTime + interval, this.now - interval);
            this.nextRender = this.renderTime + ((this.renderJitterNanos > 0L) ? this.random.nextLong(Math.min(this.renderJitterNanos, interval / 2L)) : 0L);
        }
        Runnable event;
        while ((event = this.events.poll()) != null) event.run();
    }

    /**
     * Only calls the worker as often as its real thread would, so it gets noticed if nobody wakes it up.
     */
    private void runSubtitleWorker() {
        long wait;
        int steps = 0;
        do {
            if (++steps > 1000) throw new AssertionError("The subtitles never get finished: " + this.engine.getSubtitleMoments());
            this.subtitles.waitingForDownload = false;
            wait = this.subtitleWorker.work();
        } while ((wait == 0L) && !this.subtitles.waitingForDownload);
        this.subtitlesFinished = wait == SubtitleWorker.FINISHED;
        // Real readers wait for the download on their own, here they get asked again in every step
        if (this.subtitles.waitingForDownload) wait = 0L;
        this.subtitlesDue = this.now + Math.min(wait, 3_600_000_000_000L);
    }

    /**
     * Shows subtitles from now on, which get drawn and compared in every rendered frame.
     */
    void showSubtitles(@NotNull SubtitleSimulation subtitles) {
        this.subtitles = subtitles;
        subtitles.drawingTime = () -> this.now += subtitles.drawingNanos;
        this.subtitleWorker = new SubtitleWorker(subtitles, (opener, problem) -> this.subtitleProblems.add(problem), () -> this.subtitlesDue = this.now, () -> this.now);
        this.subtitleWorker.show(subtitles.opener, subtitles.offset, false);
    }

    private void updateSubtitles() {
        List<SubtitleMoment> moments = this.engine.getSubtitleMoments();
        if (moments.isEmpty()) return;
        SubtitleMoment moment = moments.get(0);
        this.subtitles.show(moment);
        boolean prepared = this.preparedMoments.contains(moment);
        if (!prepared) this.surprises++;
        if (prepared && this.subtitles.inTime && this.subtitleProblems.isEmpty()) this.subtitles.check(moment.position() + this.subtitles.offset);
        this.subtitleMoment = moment;
        this.preparedMoments = moments;
        this.subtitleWorker.request(moments, this.subtitles.canvas, this.engine.isRunning());
    }

    long getNow() {
        return this.now;
    }

    /**
     * Runs until the condition is true.
     *
     * @return How many milliseconds it took.
     */
    double runUntil(@NotNull BooleanSupplier condition, double maxMilliseconds) {
        long start = this.now;
        while (!condition.getAsBoolean()) {
            if ((this.now - start) > (maxMilliseconds * 1_000_000.0D)) throw new AssertionError("It didn't happen in " + maxMilliseconds + " ms, state: " + this.engine.getState() + ", time: " + this.engine.getTime());
            this.run(0.25D);
        }
        return (this.now - start) / 1_000_000.0D;
    }

    boolean isFinished() {
        return this.finished;
    }

    /**
     * Time in the file of the picture that is on screen, or -1.
     */
    long getVisibleTime() {
        return this.shown.isEmpty() ? -1L : this.shown.get(this.shown.size() - 1).time();
    }

    @Override
    public void stage(@NotNull DecodedPicture picture) {
        this.stagedTime = FakeMedia.readTime(picture);
        this.stagedPicture = picture;
        this.tries = 0;
    }

    @Override
    public UploadResult uploadStaged(@Nullable DecodedPicture picture) {
        if (this.stagedTime < 0L) throw new AssertionError("There is no staged picture");
        if (picture != ((this.tries == 0) ? this.stagedPicture : null)) throw new AssertionError("The sink got the wrong picture");
        this.tries++;
        if ((this.renderedFrames % this.uploadInterval) != 0) return UploadResult.NOTHING;
        if (this.tries <= this.olderPictures) return UploadResult.OLDER;
        this.shown.add(new Shown(this.now, this.renderedFrames, this.stagedTime, this.engine.getTime(), this.audio.getCurrentSample()));
        this.stagedTime = -1L;
        return UploadResult.LATEST;
    }

    @Override
    public void close() {
        this.sinkClosed = true;
    }

    @Override
    public void onStateChanged(@NotNull VideoPlayerState oldState, @NotNull VideoPlayerState newState) {
        this.states.add(newState);
    }

    @Override
    public void onLooped(int completedCycles) {
        this.loops++;
    }

    @Override
    public void onEnded() {
        this.ends++;
    }

    @Override
    public void onChapterChanged(@Nullable Chapter chapter) {
        this.chapterChanges.add(chapter);
    }

    @Override
    public void onFailed(@NotNull Exception problem) {
        this.failures++;
    }

    /**
     * @param nanos When it got shown.
     * @param render Number of the rendered frame.
     * @param time Time of the picture in the file.
     * @param position What the engine said about its position.
     * @param sample What could be heard at the same moment.
     */
    record Shown(long nanos, int render, long time, long position, short sample) {
    }

}
