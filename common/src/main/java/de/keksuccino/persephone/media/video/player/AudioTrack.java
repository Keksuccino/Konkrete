package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * Reads and decodes the audio of a video into a {@link PcmBuffer}, always up to a second ahead of playback. Only used by the worker thread of the player.<br><br>
 *
 * Every sample gets written to exactly the place in the buffer that belongs to its time: gaps get filled with silence and overlapping parts get cut off. So the buffer
 * never has holes, and the audio output only needs to play it without a pause to stay in sync, also over the end of a loop. Times are microseconds of the timeline of the
 * player, see {@link VideoTrack}.
 */
final class AudioTrack {

    private static final Logger LOGGER = LogManager.getLogger();

    /** Audio before the start gets decoded too, because the first packets of a decoder don't sound right. That's enough for most codecs, some need more. */
    private static final long MIN_PRE_ROLL = 200_000L;
    /** Broken files can claim that their codec needs much more than that. */
    private static final long MAX_PRE_ROLL = 1_000_000L;
    /** The times in a file are rounded, so small differences to the length of the samples before are normal and don't mean that there is a gap. */
    private static final long MAX_TIME_ERROR = 60_000L;
    /**
     * If a packet comes less than this too late, there is no packet missing before it. Its time is only inexact: the times of recordings are up to 10 milliseconds wrong, and files that got joined
     * have a step of 12 milliseconds. See {@link #isBehindGap(MediaPacket)}.
     */
    private static final long MIN_GAP = 15_000L;
    /** How much the length of a gap can differ from one or more whole packets, so they still count as missing. */
    private static final long MAX_GAP_ERROR = 2000L;
    /**
     * Many files say that their audio starts a few milliseconds after the video, only because the first packet has no samples. The start can also be a bit too early, because
     * the times in most files are rounded to milliseconds. Both would make a small gap in every loop, so audio that starts between these times just starts at 0, and all of it moves by the same time.
     */
    private static final long MIN_IGNORED_START = -1000L;
    private static final long MAX_IGNORED_START = 50_000L;
    /**
     * If several packets behind each other are broken, silence fills their time right away, except for this last part of it. The next packet that works still can be a bit too early, or be moved by
     * {@link #MAX_IGNORED_START}.
     */
    private static final long OPEN_SILENCE = 100_000L;
    /** Keeps one call of {@link #fill()} short. */
    private static final int MAX_PACKETS_PER_FILL = 8;
    private static final long BUFFER_LENGTH = 1_000_000L;
    /** What the audio output has already, but didn't play yet, can get needed again, see {@link AudioFeeder}. At the highest speed, that's this long. */
    private static final long BUFFER_HISTORY = 750_000L;

    private final Media media;
    private final TrackInfo info;
    /** How much earlier than the start decoding begins. */
    private final long preRoll;
    private final PcmBuffer buffer;
    /** Guards the buffer. */
    private final Object lock;

    /** NULL while the track is released. */
    @Nullable
    private PacketReader reader;
    @Nullable
    private AudioDecoder decoder;
    /** The samples of the last packet, interleaved if there are two channels. */
    private short[] samples;
    private long offset;
    /** Packets before this time in the file don't get decoded. */
    private long decodeFrom;
    /** Time of the last packet in the file if it got left out because of {@link #decodeFrom}, otherwise -1. */
    private long skippedTime = -1L;
    /** If the first samples of the file come next. */
    private boolean atFileStart;
    private boolean finished;
    /** If the end of the loop got filled up with silence or cut off, so the next loop can follow. */
    private boolean ended;
    /** Number of the frame in the buffer that the next decoded sample belongs to. */
    private long position;
    /** If not, the time of the next packet decides about it. */
    private boolean positionKnown;
    /** How much later than in the file the audio gets played, normally 0. See {@link #MAX_IGNORED_START}. It also counts after a seek, so the sound doesn't jump against the video. */
    private long shift;
    /** End of the last sample in the time of the file, or -1 if it isn't known yet. */
    private long end = -1L;
    /** How long the last packet is, 0 if there is none or if nobody knows it. Some files count a gap behind a packet as a part of its duration, so this comes from the decoder. */
    private long packetLength;
    /** If the packets don't all have the same length, like the ones of Vorbis. */
    private boolean variableLength;
    /** When the last packet ends in the time of the file, or the smallest number if there is none. Without a {@link #packetLength}, it's when it starts. */
    private long packetEnd;
    private boolean brokenPacketLogged;

    // What still has to get written into the buffer: first the silence, then the rest of the samples of the last packet
    private long silence;
    private int blockStart;
    private int blockEnd;

    /**
     * Only creates the decoder and the buffer. Everything else happens in {@link #start(long, long)}.
     *
     * @param info An audio track that can get played.
     * @param lock Guards the buffer.
     * @throws de.keksuccino.persephone.media.video.VideoFormatException If the headers of the codec are broken or say something that isn't supported.
     */
    AudioTrack(@NotNull Media media, @NotNull TrackInfo info, @NotNull Object lock) throws IOException {
        this.media = media;
        this.info = info;
        this.preRoll = Math.max(MIN_PRE_ROLL, Math.min(MAX_PRE_ROLL, media.getAudioPreRoll(info)));
        this.lock = lock;
        this.createDecoder();
        int sampleRate = this.decoder.getSampleRate();
        this.buffer = new PcmBuffer(sampleRate, this.decoder.getChannels(), (int) ((sampleRate * BUFFER_LENGTH) / 1_000_000L), (int) ((sampleRate * BUFFER_HISTORY) / 1_000_000L));
    }

    private void createDecoder() throws IOException {
        this.decoder = this.media.createAudioDecoder(this.info);
        this.samples = new short[this.decoder.getMaxSamplesPerPacket() * this.decoder.getChannels()];
    }

    /**
     * Starts at any position and empties the buffer.
     *
     * @param offset Where the loop starts on the timeline.
     */
    void start(long offset, long time) throws IOException {
        if (this.reader == null) this.reader = this.media.openAudioReader(this.info);
        if (this.decoder == null) this.createDecoder();
        synchronized (this.lock) {
            this.buffer.reset(time);
        }
        this.moveTo(offset, time - offset);
    }

    /**
     * Goes on with the start of the next loop. Only allowed after {@link #endLoop(long)}, when {@link #isDrained()} is true.
     */
    void startNextLoop(long offset) throws IOException {
        this.moveTo(offset, 0L);
    }

    private void moveTo(long offset, long fileTime) throws IOException {
        this.offset = offset;
        this.skippedTime = -1L;
        this.finished = false;
        this.ended = false;
        this.silence = 0L;
        this.blockStart = 0;
        this.blockEnd = 0;
        this.positionKnown = false;
        this.packetLength = 0L;
        this.packetEnd = Long.MIN_VALUE;
        this.atFileStart = fileTime <= 0L;
        this.decodeFrom = this.atFileStart ? Long.MIN_VALUE : (fileTime - this.preRoll);
        this.decoder.reset();
        this.reader.seek(Math.max(0L, fileTime - this.preRoll));
    }

    /**
     * Decodes until the buffer is full or some packets got decoded. Does nothing before the first {@link #start(long, long)}.
     *
     * @return If there was something to do.
     */
    boolean fill() throws IOException {
        if (!this.wasStarted()) return false;
        boolean worked = false;
        for (int i = 0; i < MAX_PACKETS_PER_FILL; i++) {
            synchronized (this.lock) {
                int free = this.buffer.getFree();
                this.writePending();
                worked |= this.buffer.getFree() != free;
            }
            if (this.hasPending() || this.finished || this.ended) return worked;
            MediaPacket packet = this.reader.read();
            worked = true;
            if ((packet == null) && (this.skippedTime >= 0L)) {
                // The start is behind the end of the audio. Its last packet has to get decoded to find out where exactly that is
                this.moveTo(this.offset, this.skippedTime);
            } else if (packet == null) {
                this.finished = true;
                if (this.end < 0L) this.end = 0L;
            } else if ((packet.timestamp() + packet.duration()) >= this.decodeFrom) {
                this.skippedTime = -1L;
                this.decode(packet);
            } else if (packet.size() > 0) {
                this.skippedTime = packet.timestamp();
            }
        }
        return worked;
    }

    private void writePending() {
        if (this.silence > 0L) this.silence -= this.buffer.writeSilence(this.silence);
        if ((this.silence == 0L) && (this.blockStart < this.blockEnd)) this.blockStart += this.buffer.write(this.samples, this.blockStart, this.blockEnd - this.blockStart);
    }

    private boolean hasPending() {
        return (this.silence > 0L) || (this.blockStart < this.blockEnd);
    }

    private void decode(@NotNull MediaPacket packet) {
        if (packet.size() == 0) {
            this.pause(packet.timestamp());
            return;
        }
        if (this.isBehindGap(packet)) {
            // Most codecs need something from the packet before. MP3 would even read its data from the wrong place, which is loud noise
            this.decoder.reset();
            this.positionKnown = false;
        }
        int frames = 0;
        try {
            frames = this.decoder.decode(packet.data(), packet.offset(), packet.size(), this.samples, 0);
        } catch (RuntimeException ex) {
            if (!this.brokenPacketLogged) LOGGER.warn("[PERSEPHONE] A part of the audio of a video is broken and gets skipped.", ex);
            this.brokenPacketLogged = true;
            this.decoder.reset();
        }
        long length = (frames > 0) ? ((frames * 1_000_000L) / this.buffer.getSampleRate()) : packet.duration();
        if ((frames > 0) && (this.packetLength > 0L) && (Math.abs(length - this.packetLength) > MAX_GAP_ERROR)) this.variableLength = true;
        long previousEnd = this.packetEnd;
        this.packetLength = length;
        this.packetEnd = packet.timestamp() + this.packetLength;
        if (frames <= 0) {
            this.skip(packet, previousEnd);
            return;
        }
        synchronized (this.lock) {
            int discarded = (int) Math.min(frames, Math.abs(this.buffer.getFrameCount(packet.discardPadding())));
            // The first packets can have nothing that belongs to the audio
            if (this.atFileStart && (discarded < frames)) this.findShift(packet.timestamp() + Math.max(0L, -packet.discardPadding()));
            long expected = this.buffer.getFrame(this.offset + packet.timestamp() + this.shift);
            long error = this.buffer.getTime(expected) - this.buffer.getTime(this.position);
            // A packet that gets cut off at its start begins another part of a cut file. Its time is always right, and earlier than the end of the packet before
            if (!this.positionKnown || (packet.discardPadding() < 0L) || (Math.abs(error) > MAX_TIME_ERROR)) this.position = expected;
            this.positionKnown = true;
            this.blockStart = (packet.discardPadding() < 0L) ? discarded : 0;
            this.blockEnd = (packet.discardPadding() > 0L) ? (frames - discarded) : frames;
            long firstFrame = this.position + this.blockStart;
            // What gets cut off at the end never was a part of the audio. Files that consist of several joined ones have such packets in the middle, and the next one follows without a gap
            this.position += this.blockEnd;
            this.end = this.buffer.getTime(firstFrame + (this.blockEnd - this.blockStart)) - this.offset;
            // As long as there is nothing to play, the audio can still move, see findShift
            if (this.blockStart == this.blockEnd) return;
            long missing = firstFrame - this.buffer.getWriteFrame();
            if (missing >= 0L) {
                this.silence = missing;
            } else {
                this.blockStart = (int) Math.min(this.blockEnd, this.blockStart - missing);
            }
        }
    }

    /**
     * See {@link #MAX_IGNORED_START}.
     *
     * @param start When the audio starts in the file.
     */
    private void findShift(long start) {
        this.atFileStart = false;
        if ((start < MIN_IGNORED_START) || (start > MAX_IGNORED_START)) return;
        this.shift = -start;
        this.positionKnown = false;
    }

    /**
     * The file has no audio before this time, so silence can fill all of it without waiting for the next packet, see {@link de.keksuccino.persephone.media.video.container.Packet}.
     */
    private void pause(long time) {
        // What comes next has nothing to do with the sound before
        if (this.packetLength > 0L) this.decoder.reset();
        this.packetLength = 0L;
        this.positionKnown = false;
        synchronized (this.lock) {
            this.silence = Math.max(0L, this.buffer.getFrame(this.offset + time + this.shift) - this.buffer.getWriteFrame());
        }
    }

    /**
     * Broken packets have no samples, and neither does the first one that some decoders get. The next packet that works fills their time with silence. But if there are many of them, waiting for it would
     * read the file far too fast, and the video would have to wait too, because it needs the sound to go on. So the time before that gets filled here.
     *
     * @param previousEnd The {@link #packetEnd} of the packet before.
     */
    private void skip(@NotNull MediaPacket packet, long previousEnd) {
        // Without a duration, only the time of the next packet tells how long this one was
        if (packet.duration() <= 0L) this.positionKnown = false;
        this.position += this.buffer.getFrameCount(Math.max(0L, packet.duration() - Math.max(0L, packet.discardPadding())));
        // The time of a single broken packet can be broken too. If it's far too late, silence up to there would replace everything that comes next
        long time = Math.min(packet.timestamp(), previousEnd);
        if (time == Long.MIN_VALUE) return;
        synchronized (this.lock) {
            this.silence = Math.max(0L, this.buffer.getFrame(this.offset + time + this.shift - OPEN_SILENCE) - this.buffer.getWriteFrame());
        }
    }

    /**
     * If there are packets missing before this one, so silence has to fill their time. That's only the case if the gap is as long as one or more whole packets, or very long. If the packets have different
     * lengths, nobody knows how long the missing ones are, so every gap from {@link #MIN_GAP} on counts. All other gaps are only inexact times and get ignored, until they add up to more than
     * {@link #MAX_TIME_ERROR}.
     */
    private boolean isBehindGap(@NotNull MediaPacket packet) {
        if (this.packetLength <= 0L) return false;
        long gap = packet.timestamp() - this.packetEnd;
        if (gap < MIN_GAP) return false;
        if (this.variableLength || (gap > MAX_TIME_ERROR)) return true;
        long packets = Math.max(1L, (gap + (this.packetLength / 2L)) / this.packetLength);
        return Math.abs(gap - (packets * this.packetLength)) <= MAX_GAP_ERROR;
    }

    /**
     * Makes the audio end exactly at the given time, by adding silence or cutting off the end. Only allowed when {@link #hasEverythingUntil(long)} is true for this time.
     */
    void endLoop(long time) {
        this.ended = true;
        this.blockStart = 0;
        this.blockEnd = 0;
        synchronized (this.lock) {
            this.silence = Math.max(0L, this.buffer.getFrame(time) - this.buffer.getWriteFrame());
            this.buffer.cutAt(time);
        }
    }

    /**
     * Frees the decoder. The track can start again later.
     */
    void release() {
        this.decoder = null;
        this.samples = null;
        this.finished = false;
        this.ended = false;
    }

    void close() {
        this.release();
        PacketReader reader = this.reader;
        this.reader = null;
        if (reader != null) reader.close();
    }

    boolean isReleased() {
        return this.decoder == null;
    }

    /**
     * If {@link #start(long, long)} got called before.
     */
    boolean wasStarted() {
        return this.reader != null;
    }

    @NotNull
    TrackInfo getInfo() {
        return this.info;
    }

    /**
     * Only for use with the lock.
     */
    @NotNull
    PcmBuffer getBuffer() {
        return this.buffer;
    }

    /**
     * If everything up to the end of the audio is in the buffer.
     */
    boolean isFinished() {
        return this.finished && !this.hasPending();
    }

    /**
     * If there won't be more audio before this time. It doesn't have to be the end of the file: the length of a video doesn't change when somebody chooses another audio track, and that one can be much longer.
     */
    boolean hasEverythingUntil(long time) {
        // The buffer of a released track still has its old samples
        if (this.isReleased()) return false;
        if (this.isFinished()) return true;
        synchronized (this.lock) {
            return this.buffer.getWriteFrame() >= this.buffer.getFrame(time);
        }
    }

    /**
     * If everything up to the end of the loop is in the buffer.
     */
    boolean isDrained() {
        return this.ended && !this.hasPending();
    }

    boolean isEnded() {
        return this.ended;
    }

    long getOffset() {
        return this.offset;
    }

    /**
     * End of the audio in the time of the file, or -1 if it isn't known yet.
     */
    long getEnd() {
        return this.finished ? this.end : -1L;
    }

}
