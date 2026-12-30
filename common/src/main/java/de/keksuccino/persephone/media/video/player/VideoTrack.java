package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.Degradation;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.player.loop.LoopMemory;
import de.keksuccino.persephone.media.video.player.loop.LoopRecorder;
import de.keksuccino.persephone.media.video.player.loop.LoopRecording;
import de.keksuccino.persephone.media.video.player.loop.LoopReplay;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.function.LongSupplier;

/**
 * Reads and decodes the pictures of a video and puts them into the {@link PictureQueue}, always a few ahead of playback. Only used by the worker thread of the player.<br><br>
 *
 * Times are microseconds of the timeline of the player, which goes on without a jump when the video loops: every loop has an offset that gets added to the times in the file.
 * The pictures carry the time on the timeline as their timestamp.<br><br>
 *
 * When the video loops, one complete loop gets recorded while it plays, if there is enough memory for it. From then on, the decoder is closed and the pictures come from the {@link LoopRecording}. They are exactly the same
 * and have the same times, so nobody outside of this class notices it. Only loops without any problem get recorded: every picture has to be there in full quality.
 */
final class VideoTrack {

    private static final Logger LOGGER = LogManager.getLogger();

    /** Pictures that are this late lead to leaving out frames right away, without waiting for the {@link DegradationController}. */
    private static final long SKIP_LATENESS = 250_000L;
    /** A video that is this late jumps to the next key frame. */
    static final long JUMP_LATENESS = 500_000L;
    /** Decoding a key frame takes time, so the one to jump to can be a bit in the future. */
    private static final long JUMP_LEAD = 200_000L;
    private static final long JUMP_CHECK_INTERVAL = 250_000L;
    /** After a start, the pictures have to come in time after this many nanoseconds at the latest. */
    private static final long MAX_CATCH_UP_NANOS = 1_000_000_000L;
    /**
     * The part of all pictures that should be finished. Decoding them this early lets the decoder work with a few threads all the time, and hard frames don't need all of them at once, which would take the cores away from the
     * game for a moment. The rest is for the frames in the works.
     */
    private static final double FINISHED_PICTURES = 2.0D / 3.0D;
    private static final long DEFAULT_INTERVAL = 33_333L;
    private static final int MAX_BROKEN_PARTS = 20;
    /**
     * Only pictures that are visible for at most this long after the target get left out because of {@link #pictureStart}. Slides and still pictures can stay for many seconds. These belong to what comes
     * after the target too, and the next picture would be much too early.
     */
    private static final long MAX_LEFT_OUT = 100_000L;
    /** Later than every video, but still far away from an overflow. */
    static final long END_OF_VIDEO = 1L << 50;
    /** The timestamp of pictures that only get decoded because later ones need them. */
    private static final long NEVER_SHOWN = Long.MIN_VALUE;
    private static final byte[] NO_DATA = new byte[0];
    /** For how long the pictures of a recording get prepared. That's a lot less than for a decoder, because making one of them takes no time, and all of them need memory. */
    private static final long REPLAY_LEAD = 100_000L;
    private static final int MIN_REPLAY_PICTURES = 3;
    /** How many pictures that aren't in the queue anymore may wait for the recorder. Only a few, because in 4K, a single one can have more than 25 MB. */
    private static final int MAX_LATE_RECORDINGS = 2;
    /** From this many failures on, a loop gets recorded after every 31 other ones. */
    private static final int MAX_FAILED_RECORDINGS = 5;

    private final Media media;
    private final PictureQueue queue;
    private final MediaClock clock;
    /** Guards the queue and the clock. */
    private final Object lock;
    private final LongSupplier nanoTime;
    private final DegradationController degradation = new DegradationController();
    private final LoopMemory loopMemory;
    private final PictureMemory pictureMemory;

    @Nullable
    private PacketReader reader;
    /** NULL while the track is released. */
    @Nullable
    private VideoDecoder decoder;
    /** How many pictures may wait, together with the ones in the works. The first picture tells how much memory they really need, so it can change after that. It also gets higher when other videos end. */
    private int maxPictures = PictureMemory.MIN_PICTURES;
    /** The size of the frames that {@link #pictureMemory} knows about, or 0 if nothing is reserved. */
    private long reservedFrameBytes;
    /** The packet after the one that got submitted last. It gets read early, because it tells how long the picture before it is visible. */
    @Nullable
    private MediaPacket nextPacket;
    private boolean finished;
    private long offset;
    /** The first picture that gets shown is the one that is visible at this time. */
    private long target;
    /** Pictures that appear before this time on the timeline get left out, see {@link PlaybackEngine#pictureStart}. */
    private long pictureStart = Long.MIN_VALUE;
    /** True from a start until the pictures aren't late anymore, so the time it takes doesn't count as slow decoding, see {@link #countsAsPlaying}. */
    private boolean catchingUp;
    /** If the video already played while {@link #catchingUp}. Before that, {@link #catchUpNanos} doesn't mean anything. */
    private boolean catchUpMeasured;
    private long catchUpNanos;
    private long nextJumpCheck;
    /** The highest time of all packets since the last start or jump, in the time of the file. */
    private long furthestTime;
    private long interval;
    /** End of the last picture in the time of the file, or -1 if it isn't known yet. */
    private long end = -1L;
    /** How many parts of the video had problems since the last picture. A part ends at the next key frame. */
    private int brokenParts;
    private boolean inBrokenPart;
    private boolean hadPicture;
    @Nullable
    private VideoFormatException lastProblem;

    // Playing without a decoder
    private boolean looping;
    /** If it's worth to record a loop. Stays false once it's clear that the video is too large for that. */
    private boolean recordable = true;
    private int failedRecordings;
    /** How many loops don't get recorded, because it failed before. */
    private int loopsToWait;
    /** Only there while the current loop gets recorded. */
    @Nullable
    private LoopRecorder recorder;
    /** How many of the next pictures of the decoder still belong to the loop before the current one. */
    private int olderPictures;
    /** All pictures of the video, NULL as long as no loop got recorded completely. */
    @Nullable
    private LoopRecording recording;
    /** Makes the pictures of the {@link #recording}. NULL while the track is released. */
    @Nullable
    private LoopReplay replay;
    /** The picture of the recording that comes next. */
    private int nextReplayPicture;

    /**
     * @param loopMemory The memory for recording a loop.
     * @param pictureMemory The memory for the waiting pictures and the frames of the decoder.
     */
    VideoTrack(@NotNull Media media, @NotNull PictureQueue queue, @NotNull MediaClock clock, @NotNull Object lock, @NotNull LongSupplier nanoTime, @NotNull LoopMemory loopMemory, @NotNull PictureMemory pictureMemory) {
        this.media = media;
        this.queue = queue;
        this.clock = clock;
        this.lock = lock;
        this.nanoTime = nanoTime;
        this.loopMemory = loopMemory;
        this.pictureMemory = pictureMemory;
        double framesPerSecond = media.getInfo().framesPerSecond();
        this.interval = (framesPerSecond > 0.0D) ? Math.round(1_000_000.0D / framesPerSecond) : DEFAULT_INTERVAL;
    }

    /**
     * Starts at any position. Throws away what the decoder works on, but not the pictures that are in the queue already.
     *
     * @param offset Where the loop starts on the timeline.
     * @param target The first picture is the one that is visible at this time.
     * @param pictureStart See {@link PlaybackEngine#pictureStart}. The first picture comes a bit later than the target if the one that is visible there appeared before this time.
     */
    void start(long offset, long target, long pictureStart) throws IOException {
        this.stopRecording();
        this.target = target;
        this.pictureStart = pictureStart;
        this.catchingUp = true;
        this.catchUpMeasured = false;
        if (this.recording != null) {
            this.startReplay(offset, target - offset);
            return;
        }
        this.prepareDecoder();
        this.moveTo(offset, target - offset);
        if (target == offset) this.startRecording();
    }

    /**
     * Like {@link #start(long, long, long)}, but starts with the key frame at or before the target, which is much faster.
     *
     * @return Time of the key frame, or the start of the video if the key frame is before it.
     */
    long startAtKeyFrame(long offset, long target) throws IOException {
        this.start(offset, target, Long.MIN_VALUE);
        if (this.recording != null) {
            // Every picture is as fast as a key frame here
            this.target = offset + Math.min(target - offset, this.recording.getTime(this.recording.findPicture(target - offset)));
            return this.target;
        }
        this.nextPacket = this.reader.read();
        this.target = (this.nextPacket != null) ? (offset + Math.max(0L, this.nextPacket.timestamp())) : target;
        return this.target;
    }

    /**
     * Goes on with the first picture of the next loop, without throwing any pictures away. Only allowed after {@link #isReadyForNextLoop()}.
     */
    void startNextLoop(long offset) throws IOException {
        if (this.recorder != null) this.finishRecording();
        this.target = offset;
        this.pictureStart = Long.MIN_VALUE;
        if (this.recording != null) {
            this.startReplay(offset, 0L);
        } else {
            this.decoder.restart();
            this.moveTo(offset, 0L);
            this.olderPictures = this.decoder.getPendingPictures();
            this.startRecording();
        }
    }

    private void prepareDecoder() throws IOException {
        if (this.reader == null) this.reader = this.media.openVideoReader();
        if (this.decoder == null) {
            this.decoder = this.media.createPictureDecoder();
        } else {
            this.decoder.reset();
        }
        this.olderPictures = 0;
    }

    private void moveTo(long offset, long fileTime) throws IOException {
        this.nextPacket = null;
        this.finished = false;
        this.offset = offset;
        this.nextJumpCheck = Long.MIN_VALUE;
        this.furthestTime = Long.MIN_VALUE;
        this.reader.seek(Math.max(0L, fileTime));
    }

    /**
     * Collects finished pictures and submits the next packet if there is space. Not allowed while the track is released, see {@link #isReleased()}.
     *
     * @return If there was something to do.
     */
    boolean pump() throws IOException {
        if (this.replay != null) return this.pumpReplay();
        boolean worked = false;
        DecodedPicture picture;
        while ((picture = this.decoder.poll()) != null) {
            this.accept(picture);
            worked = true;
        }
        int waiting;
        boolean playing;
        long now;
        long time;
        double speed;
        synchronized (this.lock) {
            waiting = this.queue.size();
            playing = this.clock.isRunning();
            now = this.nanoTime.getAsLong();
            time = this.clock.get(now);
            speed = this.clock.getSpeed();
        }
        this.updatePace(playing, time, speed);
        if (this.finished || ((waiting + this.decoder.getPendingPictures()) >= this.maxPictures)) {
            // Not in the same call as the last missing picture, because the video can start as soon as the worker knows about that one
            return worked || this.recordPicture(playing, waiting);
        }
        if (playing) this.jumpIfFarBehind(time);
        this.submitNextPacket(playing, time, speed, now);
        return true;
    }

    /**
     * Tells the decoder when it needs the pictures. Everything that somebody waits for has to come as fast as possible: the first picture after a start or a jump, and all that the player needs before it can start.
     */
    private void updatePace(boolean playing, long time, double speed) {
        if (!playing || this.catchingUp) {
            this.decoder.clearPace();
            return;
        }
        double nanosPerMicro = 1000.0D / speed;
        this.decoder.setPace(time, nanosPerMicro, (long) (this.maxPictures * FINISHED_PICTURES * this.interval * nanosPerMicro));
    }

    /**
     * Waits a moment for the next picture if the decoder works on some. Not allowed while the track is released, see {@link #isReleased()}.
     *
     * @return If there are pictures in the works.
     */
    boolean awaitPicture(long timeoutMillis) throws InterruptedException {
        if ((this.replay != null) || (this.decoder.getPendingPictures() == 0)) return false;
        DecodedPicture picture = this.decoder.await(timeoutMillis);
        if (picture != null) this.accept(picture);
        return true;
    }

    private void accept(@NotNull DecodedPicture picture) {
        // Failed pictures never get here. Then the number is wrong, but the decoder also tells about the problem, and that stops the recording
        boolean older = this.olderPictures > 0;
        if (older) this.olderPictures--;
        this.hadPicture = true;
        this.brokenParts = 0;
        this.reserveMemory(picture.frame.getBytes());
        if (picture.timestamp == NEVER_SHOWN) {
            picture.release();
            return;
        }
        // Has to come first, because the queue can release the picture as soon as it has it
        if (!older && (this.recorder != null)) this.recorder.add(picture);
        this.addToQueue(picture);
    }

    /**
     * Decides how many pictures may wait. Only does something for the first picture of a decoder and when the size of the pictures changes. {@link #submitNextPacket} asks for more later.
     */
    private void reserveMemory(long frameBytes) {
        if (frameBytes == this.reservedFrameBytes) return;
        this.freeMemory();
        this.maxPictures = this.pictureMemory.reserve(frameBytes);
        this.reservedFrameBytes = frameBytes;
    }

    private void freeMemory() {
        if (this.reservedFrameBytes > 0L) this.pictureMemory.free(this.reservedFrameBytes, this.maxPictures);
        this.reservedFrameBytes = 0L;
    }

    private void addToQueue(@NotNull DecodedPicture picture) {
        synchronized (this.lock) {
            this.queue.add(picture);
            if (this.clock.isRunning() && (this.clock.get(this.nanoTime.getAsLong()) <= picture.timestamp)) {
                this.catchingUp = false;
                this.catchUpMeasured = false;
            }
        }
    }

    /**
     * When decoding is much too slow or the video starts again while the audio plays, going on at a later key frame is the fastest way to get back in sync.
     */
    private void jumpIfFarBehind(long time) throws IOException {
        MediaPacket packet = this.nextPacket;
        if ((packet == null) || (time < this.nextJumpCheck) || ((time - (this.offset + packet.timestamp())) < JUMP_LATENESS)) return;
        this.nextJumpCheck = time + JUMP_CHECK_INTERVAL;
        long fileTime = (time + JUMP_LEAD) - this.offset;
        long keyFrame = this.reader.findKeyFrame(fileTime);
        // Broken files can have times that go back, and jumping to the same key frame again would never end
        if (keyFrame <= Math.max(packet.timestamp(), this.furthestTime)) return;
        this.failRecording();
        this.decoder.reset();
        this.olderPictures = 0;
        this.moveTo(this.offset, fileTime);
        this.nextJumpCheck = time + JUMP_CHECK_INTERVAL;
        this.target = this.offset + keyFrame;
        this.catchingUp = true;
    }

    /**
     * @param time The current time. Only matters if the video plays, like the next two.
     * @param speed How fast the video plays.
     * @param now The current time in nanoseconds of the computer.
     */
    private void submitNextPacket(boolean playing, long time, double speed, long now) throws IOException {
        if (this.nextPacket == null) this.nextPacket = this.reader.read();
        MediaPacket packet = this.nextPacket;
        if (packet == null) {
            this.finish(this.end);
            return;
        }
        this.furthestTime = Math.max(this.furthestTime, packet.timestamp());
        this.nextPacket = this.reader.read();
        long packetEnd = this.getEnd(packet, this.nextPacket);
        if (this.nextPacket == null) this.finish(packetEnd);
        if (packet.keyFrame()) {
            this.inBrokenPart = false;
            // Another video could have ended. Any moment would do for that, but once in a few seconds is often enough
            if (this.reservedFrameBytes > 0L) this.maxPictures = this.pictureMemory.reserveMore(this.reservedFrameBytes, this.maxPictures);
        }

        // The last picture stays visible forever
        long visibleUntil = (this.nextPacket == null) ? Long.MAX_VALUE : (this.offset + packetEnd);
        // Cut videos can have pictures before their start, which must not mix with the ones of the loop before
        long appearance = this.offset + Math.max(0L, packet.timestamp());
        boolean neverShown = this.isNeverShown(appearance, visibleUntil);
        long timestamp = neverShown ? NEVER_SHOWN : appearance;
        if (playing && this.countsAsPlaying(now)) this.degradation.update((long) ((appearance - time) * (1000.0D / speed)), this.decoder.estimateNanos(packet.size(), appearance), this.decoder.getLoad(), packet.keyFrame(), now);
        Degradation degradation = neverShown ? Degradation.NOT_SHOWN : this.chooseDegradation(visibleUntil, playing, time);
        // Leaving out frames that nobody sees doesn't change the other ones
        if (!neverShown && (degradation != Degradation.NONE)) this.failRecording();
        this.decoder.setDegradation(degradation);
        try {
            this.decoder.submit(packet.data(), packet.offset(), packet.size(), timestamp);
        } catch (VideoFormatException ex) {
            this.handleProblem(ex);
        }
    }

    /**
     * The time it takes to start doesn't count as slow decoding. But on a computer that is too slow from the first picture on, no picture would ever come in time without a lower quality, so there is a limit for it.
     */
    private boolean countsAsPlaying(long now) {
        if (!this.catchingUp) return true;
        if (!this.catchUpMeasured) {
            this.catchUpMeasured = true;
            this.catchUpNanos = now;
        }
        return (now - this.catchUpNanos) >= MAX_CATCH_UP_NANOS;
    }

    /**
     * @param visibleUntil When the picture disappears again.
     * @param time The current time, only matters if the video plays.
     */
    @NotNull
    private Degradation chooseDegradation(long visibleUntil, boolean playing, long time) {
        if (playing) {
            // Without a lower quality, the pictures after these should be exact
            if (this.catchingUp && (visibleUntil <= time)) return (this.degradation.getLevel() == Degradation.NONE) ? Degradation.NOT_SHOWN : Degradation.SKIP_FRAMES;
            if (visibleUntil <= (time - SKIP_LATENESS)) return Degradation.SKIP_FRAMES;
            return this.degradation.getLevel();
        }
        // Somebody waits for exactly this picture, for example after a jump during a pause. So it must not get left out, no matter how slow the computer is
        return (this.degradation.getLevel() == Degradation.SKIP_FRAMES) ? Degradation.SKIP_FILTERS : this.degradation.getLevel();
    }

    /**
     * If a picture isn't needed, because the video starts with a later one.
     *
     * @param appearance When it appears on the timeline.
     * @param visibleUntil When the next one appears.
     */
    private boolean isNeverShown(long appearance, long visibleUntil) {
        return (visibleUntil <= this.target) || ((appearance < this.pictureStart) && (visibleUntil <= (this.target + MAX_LEFT_OUT)));
    }

    /**
     * The decoder leaves out everything that needs the broken data on its own, so this only decides if it's worth to go on.
     */
    private void handleProblem(@NotNull VideoFormatException ex) throws VideoFormatException {
        this.failRecording();
        if (ex.getProblem() != Problem.BROKEN_DATA) throw ex;
        if (!this.inBrokenPart && (++this.brokenParts > MAX_BROKEN_PARTS)) throw ex;
        this.inBrokenPart = true;
        if (this.lastProblem == null) LOGGER.warn("[PERSEPHONE] A part of a video is broken and gets skipped.", ex);
        this.lastProblem = ex;
    }

    private long getEnd(@NotNull MediaPacket packet, @Nullable MediaPacket next) {
        if (next != null) {
            long difference = next.timestamp() - packet.timestamp();
            if (difference > 0L) this.interval = difference;
            return Math.max(packet.timestamp(), next.timestamp());
        }
        return packet.timestamp() + ((packet.duration() > 0L) ? packet.duration() : this.interval);
    }

    private void finish(long end) {
        this.finished = true;
        this.end = Math.max(0L, end);
    }

    // Playing without a decoder

    /**
     * Tells if the video loops. Without that, nothing gets recorded. A complete recording stays, because the video can also get played again in another way.
     */
    void setLooping(boolean looping) {
        this.looping = looping;
        if (!looping) this.stopRecording();
    }

    /** Only allowed at the start of the video, before the decoder got anything of this loop. */
    private void startRecording() {
        if (!this.looping || !this.recordable) return;
        if (this.loopsToWait > 0) {
            this.loopsToWait--;
            return;
        }
        this.recorder = new LoopRecorder(this.loopMemory, this.offset, (this.end >= 0L) ? this.end : this.media.getInfo().duration());
    }

    /**
     * Stops a recording because of a problem that the next loop probably has too, like a broken picture, a computer that can't decode and record at the same time, or other videos that use the memory. After every failure, it takes
     * more loops until the next try, so a video that never gets a complete recording costs nearly nothing.
     */
    private void failRecording() {
        if (this.recorder == null) return;
        this.failedRecordings = Math.min(this.failedRecordings + 1, MAX_FAILED_RECORDINGS);
        this.loopsToWait = (1 << this.failedRecordings) - 1;
        this.stopRecording();
    }

    /**
     * Records a single picture, but only if nobody has to wait because of that: the decoder has enough packets, and there are enough pictures in the queue. Before the video starts, that's all of them. The
     * recorder goes through the pictures in the same order as the queue, so they normally are in both, and waiting for the recorder needs no memory.
     *
     * @param queued How many pictures are in the queue.
     * @return If there was something to do.
     */
    private boolean recordPicture(boolean playing, int queued) {
        if ((this.recorder == null) || (this.recorder.getWaitingPictures() == 0)) return false;
        boolean urgent = this.isDrained() || (this.recorder.getWaitingPictures() > (queued + MAX_LATE_RECORDINGS));
        if (!urgent && (queued < (playing ? (this.maxPictures / 2) : this.maxPictures))) return false;
        if (!this.recorder.record()) {
            this.recordable = this.recorder.isWorthAnotherTry();
            this.failRecording();
        }
        return true;
    }

    private void stopRecording() {
        LoopRecorder recorder = this.recorder;
        this.recorder = null;
        if (recorder != null) recorder.cancel();
    }

    /**
     * Has to get called when all pictures of a recorded loop are there. If the recording is good, it replaces the decoder.
     */
    private void finishRecording() throws VideoFormatException {
        try {
            // Without data, it only tells about problems of the last packets. Their pictures are missing then
            this.decoder.submit(NO_DATA, 0, 0, NEVER_SHOWN);
        } catch (VideoFormatException ex) {
            this.handleProblem(ex);
            return;
        }
        this.recording = this.recorder.finish();
        this.recorder = null;
        if (this.recording == null) return;
        this.closeDecoder();
        this.closeReader();
    }

    /**
     * @param fileTime The first picture is the one that is visible at this time.
     */
    private void startReplay(long offset, long fileTime) {
        if (this.replay == null) this.replay = new LoopReplay(this.recording);
        this.offset = offset;
        this.finished = false;
        this.nextReplayPicture = this.recording.findPicture(fileTime);
    }

    /**
     * Makes the next picture of the recording if there is space, or moves a bit closer to it. That takes several calls after a jump, so other things can happen in between.
     *
     * @return If there was something to do.
     */
    private boolean pumpReplay() {
        if (this.finished) return false;
        int waiting;
        long time;
        synchronized (this.lock) {
            waiting = this.queue.size();
            time = this.clock.isRunning() ? this.clock.get(this.nanoTime.getAsLong()) : Long.MIN_VALUE;
        }
        if (waiting >= this.getMaxReplayPictures()) return false;
        int picture = this.nextReplayPicture;
        boolean last = picture == (this.recording.getPictureCount() - 1);
        long appearance = this.offset + this.recording.getTime(picture);
        long visibleUntil = last ? Long.MAX_VALUE : (this.offset + this.recording.getTime(picture + 1));
        if (this.isNeverShown(appearance, visibleUntil) || (visibleUntil <= time)) {
            this.nextReplayPicture++;
            return true;
        }
        if (!this.replay.goTo(picture)) return true;
        DecodedPicture shown = this.replay.createPicture(appearance);
        synchronized (this.lock) {
            this.queue.add(shown);
        }
        if (last) this.finish(this.end);
        else this.nextReplayPicture++;
        return true;
    }

    private int getMaxReplayPictures() {
        return (int) Math.max(MIN_REPLAY_PICTURES, Math.min(this.maxPictures, REPLAY_LEAD / Math.max(1L, this.interval)));
    }

    /**
     * Frees the recording, so the video needs a decoder again. For videos that nobody watches anymore.
     */
    void forgetLoop() {
        this.stopRecording();
        this.closeReplay();
        if (this.recording != null) this.recording.free();
        this.recording = null;
    }

    /**
     * If there is a complete recording of the loop, which stays in the memory until {@link #forgetLoop()}.
     */
    boolean hasRecording() {
        return this.recording != null;
    }

    private void closeReplay() {
        if (this.replay != null) this.replay.close();
        this.replay = null;
    }

    /**
     * Frees the decoder and all pictures it has. The track can start again later. A complete recording of the loop stays until {@link #forgetLoop()}.
     */
    void release() {
        this.stopRecording();
        this.closeReplay();
        this.closeDecoder();
    }

    private void closeDecoder() {
        VideoDecoder decoder = this.decoder;
        this.decoder = null;
        this.nextPacket = null;
        this.freeMemory();
        if (decoder != null) decoder.close();
    }

    private void closeReader() {
        PacketReader reader = this.reader;
        this.reader = null;
        if (reader != null) reader.close();
    }

    void close() {
        this.release();
        this.forgetLoop();
        this.closeReader();
    }

    /**
     * If nothing makes pictures, because the track never started or got released. Everything that needs the decoder throws a {@link NullPointerException} then, which stops the video with an error. So
     * always check this before {@link #pump()}, {@link #awaitPicture(long)}, {@link #isReadyForNextLoop()}, {@link #isDrained()} and {@link #hasEnoughPictures()}.
     */
    boolean isReleased() {
        return (this.decoder == null) && (this.replay == null);
    }

    /**
     * If the next loop can start, because everything up to the end of the video got read. While a loop gets recorded, all of its pictures have to be finished and recorded too. Otherwise, the decoder would start with pictures that the
     * recording makes much faster. Not allowed while the track is released, see {@link #isReleased()}.
     */
    boolean isReadyForNextLoop() {
        return (this.recorder != null) ? (this.isDrained() && (this.recorder.getWaitingPictures() == 0)) : this.finished;
    }

    /**
     * If all pictures up to the end of the video are finished. Not allowed while the track is released, see {@link #isReleased()}.
     */
    boolean isDrained() {
        return this.finished && ((this.replay != null) || (this.decoder.getPendingPictures() == 0));
    }

    /**
     * If the queue is as full as it gets, which is also the case when there are no more pictures. Needs the lock. Not allowed while the track is released, see {@link #isReleased()}.
     */
    boolean hasEnoughPictures() {
        return (this.queue.size() >= ((this.replay != null) ? this.getMaxReplayPictures() : this.maxPictures)) || this.isDrained();
    }

    long getOffset() {
        return this.offset;
    }

    /**
     * How far the video got decoded, or the maximum if that isn't clear right now.
     */
    long getPosition() {
        if ((this.replay != null) && !this.finished) return this.offset + this.recording.getTime(this.nextReplayPicture);
        if (this.nextPacket != null) return this.offset + this.nextPacket.timestamp();
        return this.finished ? (this.offset + this.end) : Long.MAX_VALUE;
    }

    /**
     * Searches the end of the last picture, in the time of the file. Doesn't change the position.
     */
    long findEnd() throws IOException {
        if (this.end >= 0L) return this.end;
        long lastTimestamp = 0L;
        long lastDuration = this.interval;
        try (PacketReader reader = this.media.openVideoReader()) {
            reader.seek(END_OF_VIDEO);
            MediaPacket packet;
            while ((packet = reader.read()) != null) {
                if (packet.duration() > 0L) {
                    lastDuration = packet.duration();
                } else if ((lastTimestamp > 0L) && (packet.timestamp() > lastTimestamp)) {
                    lastDuration = packet.timestamp() - lastTimestamp;
                }
                lastTimestamp = Math.max(lastTimestamp, packet.timestamp());
            }
        }
        this.end = lastTimestamp + lastDuration;
        return this.end;
    }

    /**
     * Like {@link #findEnd()}, but only gives what the file tells about its duration. Never waits for a download.
     *
     * @return -1 if it isn't known yet.
     */
    long findApproximateEnd() throws IOException {
        if (this.reader == null) return -1L;
        return this.reader.findEnd();
    }

    /**
     * End of the video in the time of the file, or -1 if it isn't known yet.
     */
    long getEnd() {
        return this.end;
    }

    /**
     * Time between the last two pictures.
     */
    long getInterval() {
        return this.interval;
    }

    boolean hadPicture() {
        return this.hadPicture;
    }

    /**
     * What was wrong with the last broken data, or NULL if there was none.
     */
    @Nullable
    VideoFormatException getLastProblem() {
        return this.lastProblem;
    }

}
