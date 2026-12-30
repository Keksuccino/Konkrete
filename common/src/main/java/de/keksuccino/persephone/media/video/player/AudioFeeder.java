package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.audio.TimeStretcher;
import de.keksuccino.persephone.media.video.player.AudioOutput.Status;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Moves the decoded audio of a {@link PlaybackEngine} to its {@link AudioOutput} and keeps the clock of the engine in sync with what can be heard. Without a working audio
 * device, the clock just goes on alone, and the audio joins in again at the right position as soon as there is one.<br><br>
 *
 * <b>Speed:</b> The output can play its samples faster or slower, but that also changes the pitch. To keep the pitch, a {@link TimeStretcher} changes the speed of the samples before they get queued.
 * What the output has already still has the old speed then, and would play for up to a third of a second. So after a change, the feeder goes back in the audio buffer to what can't be changed anymore, and
 * replaces everything after it. That would sound bad if it happened all the time, for example while somebody drags a slider. In between, the output plays the queued samples faster or slower, so the speed
 * is always right, and the pitch follows a moment later.<br><br>
 *
 * All methods belong to the audio thread, except for {@link #releaseOutput()}: the thread that destroys the OpenAL context calls it too. {@link AudioThread} holds a lock for both, so two threads
 * never work with a feeder at the same time.
 */
final class AudioFeeder {

    private static final Logger LOGGER = LogManager.getLogger();

    /** The return value of {@link #service()} when nothing has to happen until something changes. */
    static final long WAIT_FOR_CHANGE = Long.MAX_VALUE;
    private static final long PLAYING_INTERVAL_NANOS = 10_000_000L;
    private static final long WITHOUT_OUTPUT_INTERVAL_NANOS = 25_000_000L;
    /** The queued samples don't get replaced more often than that. */
    private static final long REPLACE_INTERVAL_NANOS = 150_000_000L;
    /** They also don't get replaced if there are fewer microseconds of sound left, because the output could run dry. */
    private static final long MIN_REPLACED = 200_000L;
    /** The position of the output moves in steps, so on average, it's already this many microseconds further. */
    private static final long MIXING_DELAY = 10_000L;
    /**
     * For how many microseconds the sound gets louder after the queued samples got replaced. When a source stops, OpenAL Soft fades it out for 64 samples of the audio device, and the new samples start at the same
     * moment with their full volume. Only if they get louder in exactly this time, both together are as loud as before. Without that, there is a click, and with a longer time, there is a short dip.
     */
    private static final long FADE_IN = 1_333L;

    private final PlaybackEngine engine;
    private final Object lock;
    private final AudioOutput output;
    private boolean broken;
    private boolean outputReady;
    private boolean outputPlaying;
    private short[] samples = new short[0];
    /** Samples on their way from the audio buffer to the stretcher. */
    private short[] unstretchedSamples = new short[0];
    /** The audio buffer that the stretcher belongs to. */
    @Nullable
    private PcmBuffer stretcherBuffer;
    /** NULL if there is no {@link #stretcherBuffer}. It also gets used if it doesn't have to change anything. */
    @Nullable
    private TimeStretcher stretcher;
    private final StretchedQueue stretchedQueue = new StretchedQueue();
    private long replacedNanos;
    /** If the next samples have to get louder slowly. */
    private boolean fadeIn;

    /** The state of the engine the queued audio belongs to, see {@link PlaybackEngine#getAudioGeneration()}. */
    private int generation;
    /** If something got queued since the last flush. */
    private boolean queued;
    /** Number of the frame in the audio buffer that belongs to the first queued one. */
    private long firstFrame;
    /** Silence that has to get queued before the next frame of the audio buffer. */
    private long silence;
    /** Number of the first frame in the audio buffer that got or gets queued. Everything between {@link #firstFrame} and this is silence. */
    private long firstSoundFrame;

    AudioFeeder(@NotNull PlaybackEngine engine, @NotNull AudioOutput output) {
        this.engine = engine;
        this.lock = engine.lock;
        this.output = output;
        // The clock can start at any number, also at a negative one
        this.replacedNanos = engine.nanoTime.getAsLong() - REPLACE_INTERVAL_NANOS;
    }

    /**
     * Does everything that has to get done right now.
     *
     * @return How many nanoseconds the thread can wait if nothing changes until then.
     */
    long service() {
        PcmBuffer buffer;
        boolean play;
        boolean idle;
        boolean outdated;
        double speed;
        boolean preservingPitch;
        long preparation;
        synchronized (this.lock) {
            long now = this.engine.nanoTime.getAsLong();
            this.engine.advance(now);
            buffer = this.engine.audioBuffer;
            play = this.engine.mayPlay();
            preparation = this.engine.getPreparationNanos(now);
            idle = this.engine.isDead() || this.engine.isIdle(now);
            outdated = this.generation != this.engine.getAudioGeneration();
            this.generation = this.engine.getAudioGeneration();
            speed = this.engine.clock.getSpeed();
            preservingPitch = this.engine.preservingPitch;
        }
        if (buffer == null) {
            // Somebody turned the sound off
            if (this.outputReady) this.releaseOutput();
            return WAIT_FOR_CHANGE;
        }
        if (idle || this.broken) {
            this.releaseOutput();
            return (idle || !play) ? WAIT_FOR_CHANGE : this.playWithoutOutput(buffer);
        }
        if (!play && !this.outputPlaying) {
            // What is still queued gets thrown away when it plays again
            if (outdated) this.queued = false;
            // Nothing changes when the time for preparing pictures is over, so nobody else would wake up this thread
            return (preparation > 0L) ? preparation : WAIT_FOR_CHANGE;
        }
        try {
            return this.updateOutput(buffer, play, outdated, speed, preservingPitch ? speed : 1.0D);
        } catch (RuntimeException | LinkageError | OutOfMemoryError ex) {
            LOGGER.error("[PERSEPHONE] The audio output of a video failed, so it goes on without sound.", ex);
            this.broken = true;
            // It could have created something before it failed, which nobody else knows about
            this.releaseOutput();
            return 0L;
        }
    }

    /**
     * @param speed How fast the video plays.
     * @param stretchedSpeed How much of that the stretcher should do. The rest of it changes the pitch.
     */
    private long updateOutput(@NotNull PcmBuffer buffer, boolean play, boolean outdated, double speed, double stretchedSpeed) {
        Status status = this.output.prepare(buffer.getSampleRate(), buffer.getChannels());
        this.outputReady = status != Status.UNAVAILABLE;
        if (status != Status.READY) {
            this.queued = false;
            this.outputPlaying = false;
        }
        if (status == Status.UNAVAILABLE) return play ? this.playWithoutOutput(buffer) : WAIT_FOR_CHANGE;
        if (outdated || !this.queued) {
            this.output.flush();
            this.queued = false;
            this.outputPlaying = false;
        }
        if (!play) {
            if (this.outputPlaying) this.output.pause();
            this.outputPlaying = false;
            return WAIT_FOR_CHANGE;
        }
        this.output.updateVolume();
        if (this.stretcherBuffer != buffer) {
            this.stretcherBuffer = buffer;
            this.stretcher = new TimeStretcher(buffer.getSampleRate(), buffer.getChannels());
        }
        this.stretcher.setSpeed(stretchedSpeed);
        if (this.queued) this.replaceOutdatedSpeed(buffer);
        this.fillOutput(buffer);
        if (!this.queued) return PLAYING_INTERVAL_NANOS;
        // Normally, everything in the queue has the same speed
        boolean mixedSpeeds = !this.stretchedQueue.hasOnly(this.stretcher.getSpeed(), 0L);
        double queuedSpeed = mixedSpeeds ? this.stretchedQueue.getSpeed(this.output.getMixedFrames() + buffer.getFrameCount(MIXING_DELAY)) : this.stretcher.getSpeed();
        this.output.setSpeed((float) (speed / queuedSpeed));
        this.output.play();
        this.outputPlaying = true;
        this.updateClock(buffer);
        return PLAYING_INTERVAL_NANOS;
    }

    private void fillOutput(@NotNull PcmBuffer buffer) {
        int bufferFrames = this.output.getBufferFrames();
        int channels = buffer.getChannels();
        if (this.samples.length != (bufferFrames * channels)) this.samples = new short[bufferFrames * channels];
        while (this.output.getFreeBuffers() > 0) {
            int frames;
            synchronized (this.lock) {
                if (this.generation != this.engine.getAudioGeneration()) return;
                if (!this.queued) this.alignToClock(buffer);
                int missing = this.stretcher.getMissingFrames(bufferFrames);
                // A small rest only gets played if nothing comes after it, because small buffers can run out too fast
                if (((this.silence + buffer.getSize()) < missing) && !this.engine.audioDrained) return;
                int added = this.fillStretcher(buffer, missing);
                frames = this.stretcher.read(this.samples, 0, bufferFrames, added < missing);
                if (frames == 0) {
                    // Playback starts right at the end of the video, so there is nothing to hear that could start the clock
                    if (!this.queued) this.startClockWithoutAudio(buffer);
                    return;
                }
                this.queued = true;
                this.engine.audioStarted = true;
            }
            if (this.fadeIn) this.fadeIn((int) Math.min(frames, buffer.getFrameCount(FADE_IN)), channels);
            this.fadeIn = false;
            this.output.queue(this.samples, frames);
            this.stretchedQueue.add(frames, this.stretcher.getSpeed());
        }
    }

    /**
     * Needs the lock.
     *
     * @return How many frames got added. That's only less than what is missing if there aren't more.
     */
    private int fillStretcher(@NotNull PcmBuffer buffer, int missing) {
        int channels = buffer.getChannels();
        if (this.unstretchedSamples.length < (missing * channels)) this.unstretchedSamples = new short[missing * channels];
        int frames = (int) Math.min(this.silence, missing);
        Arrays.fill(this.unstretchedSamples, 0, frames * channels, (short) 0);
        this.silence -= frames;
        frames += buffer.read(this.unstretchedSamples, frames, missing - frames);
        this.stretcher.write(this.unstretchedSamples, 0, frames);
        return frames;
    }

    private void fadeIn(int frames, int channels) {
        for (int i = 0; i < (frames * channels); i++) this.samples[i] = (short) ((this.samples[i] * (i / channels)) / frames);
    }

    /**
     * If the output has samples that the stretcher made for another speed, this removes all samples that can still get removed, and goes back to their start in the audio buffer.
     */
    private void replaceOutdatedSpeed(@NotNull PcmBuffer buffer) {
        long now = this.engine.nanoTime.getAsLong();
        double newSpeed = this.stretcher.getSpeed();
        if (this.stretchedQueue.hasOnly(newSpeed, 0L) || ((now - this.replacedNanos) < REPLACE_INTERVAL_NANOS)) return;
        long mixed = this.output.getMixedFrames();
        if (this.stretchedQueue.hasOnly(newSpeed, mixed)) return;
        synchronized (this.lock) {
            if (!this.canReplace(buffer, mixed)) return;
        }
        // Otherwise, the position could still move on until the flush, and a part of the sound would get played twice. It starts again right after this, before the audio device can run out of samples
        this.output.pause();
        this.outputPlaying = false;
        mixed = this.output.getMixedFrames();
        synchronized (this.lock) {
            if (!this.canReplace(buffer, mixed)) return;
            long frame = this.getFrame(mixed);
            long soundFrame = Math.max(frame, this.firstSoundFrame);
            buffer.goBackTo(soundFrame);
            this.firstFrame = frame;
            this.silence = soundFrame - frame;
        }
        this.output.flush();
        this.stretcher.reset();
        this.stretchedQueue.clear();
        this.replacedNanos = now;
        this.fadeIn = true;
    }

    /**
     * Needs the lock.
     *
     * @param position Where the output is.
     */
    private boolean canReplace(@NotNull PcmBuffer buffer, long position) {
        if (this.generation != this.engine.getAudioGeneration()) return false;
        long frame = this.getFrame(position);
        if (((buffer.getWriteFrame() - frame) < buffer.getFrameCount(MIN_REPLACED)) && !this.engine.audioDrained) return false;
        return buffer.canGoBackTo(Math.max(frame, this.firstSoundFrame));
    }

    /**
     * Number of the frame in the audio buffer that belongs to a position in the output.
     */
    private long getFrame(long position) {
        return this.firstFrame + (long) this.stretchedQueue.getSoundPosition(position);
    }

    /**
     * The clock runs already when an audio device comes back, so what should have been audible until now gets left out. If the audio starts later than the clock instead,
     * silence fills the gap.
     */
    private void alignToClock(@NotNull PcmBuffer buffer) {
        long time = this.engine.clock.get(this.engine.nanoTime.getAsLong());
        buffer.skipTo(time);
        this.firstFrame = Math.min(buffer.getFrame(time), buffer.getReadFrame());
        this.firstSoundFrame = buffer.getReadFrame();
        this.silence = this.firstSoundFrame - this.firstFrame;
        this.stretcher.reset();
        this.stretchedQueue.clear();
        this.fadeIn = false;
    }

    /**
     * Needs the lock.
     */
    private void startClockWithoutAudio(@NotNull PcmBuffer buffer) {
        if (!this.engine.mayPlay()) return;
        long now = this.engine.nanoTime.getAsLong();
        this.engine.clock.setLimit(this.getClockLimit(buffer.getEndTime()), now);
        this.engine.audioStarted = true;
        this.engine.startClock(now);
    }

    private void updateClock(@NotNull PcmBuffer buffer) {
        long played = this.output.getPlayedFrames();
        boolean dry = this.output.isDry();
        this.stretchedQueue.removeUntil(played);
        synchronized (this.lock) {
            if ((this.generation != this.engine.getAudioGeneration()) || !this.engine.mayPlay()) return;
            long now = this.engine.nanoTime.getAsLong();
            MediaClock clock = this.engine.clock;
            // Only what the output has, and not what still waits in the buffer. If the whole game stops for a second, the sound stops too as soon as the output is empty. A clock that went on until the end of the buffer
            // would have to go back afterwards, and the picture would stand still until the sound is there too
            clock.setLimit(this.getClockLimit(buffer.getTime(this.firstFrame + (long) this.stretchedQueue.getSoundEnd())), now);
            if (dry) {
                if (this.engine.audioDrained) {
                    // Only the rest of the time until the end of the video is left
                    this.engine.startClock(now);
                } else {
                    this.engine.onAudioRanOut(now);
                }
                return;
            }
            // It takes a moment until the first sample can be heard, and the picture has to wait for it. If the clock runs already, what can be heard until then is older than everything in the queue
            if (played <= 0L) return;
            if (!clock.isRunning()) this.engine.startClock(now);
            clock.measure(buffer.getTime(this.getFrame(played)), now);
            this.engine.advance(now);
        }
    }

    /**
     * If the audio output uses something that has to get freed.
     */
    boolean hasOutput() {
        return this.outputReady;
    }

    /**
     * The clock can't be further than the audio. At the end of the video there is no limit, because rounding could make it a tiny bit too low to ever reach the end.
     *
     * @param audioEnd The end of the audio that is there.
     */
    private long getClockLimit(long audioEnd) {
        return this.engine.audioDrained ? Long.MAX_VALUE : audioEnd;
    }

    private long playWithoutOutput(@NotNull PcmBuffer buffer) {
        synchronized (this.lock) {
            if (!this.engine.mayPlay()) return WAIT_FOR_CHANGE;
            this.startClockWithoutAudio(buffer);
            long now = this.engine.nanoTime.getAsLong();
            buffer.skipTo(this.engine.clock.get(now));
            if ((buffer.getSize() == 0) && !this.engine.audioDrained) this.engine.onAudioRanOut(now);
            this.engine.advance(now);
        }
        return WITHOUT_OUTPUT_INTERVAL_NANOS;
    }

    /**
     * Frees the audio output. It gets created again as soon as it's needed. Not only the audio thread calls this, see {@link AudioThread#releaseOutputs()}.
     */
    void releaseOutput() {
        this.queued = false;
        this.outputReady = false;
        this.outputPlaying = false;
        this.stretcherBuffer = null;
        this.stretcher = null;
        try {
            this.output.release();
        } catch (RuntimeException | LinkageError ex) {
            LOGGER.error("[PERSEPHONE] Failed to free the audio output of a video.", ex);
        }
    }

}
