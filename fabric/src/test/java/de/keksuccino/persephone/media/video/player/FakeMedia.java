package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.subtitle.SubtitleOptions;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.audio.AudioDecoder;
import de.keksuccino.persephone.media.video.container.ChromaPosition;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.container.HdrMetadata;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.Degradation;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/**
 * A video that only exists as numbers. Every picture carries its time in the file in its first pixels, and every audio sample is made from its own position, so tests can see
 * and hear what really gets played. Only every second frame is used as a reference by others.
 */
final class FakeMedia implements MediaSource, Media {

    static final int SAMPLE_RATE = 48_000;
    static final int PACKET_FRAMES = 1024;
    /** The first one gets played by default. The samples of the second one are negative, so tests can tell which one they hear. The header of the third one is broken. */
    static final List<TrackInfo> AUDIO_TRACKS = List.of(createAudioTrack(1L, "de"), createAudioTrack(2L, "ja"), createAudioTrack(3L, "en"));

    final int frames;
    final double framesPerSecond;
    final int keyFrameInterval;
    final int audioFrames;
    private final LongSupplier nanoTime;
    /** Negative for videos with pictures before their start. Has to get set before anything else happens. */
    long firstFrameTime;

    /** How long the decoder works on one picture. */
    volatile long decodeNanos = 2_000_000L;
    /** Frames that get broken. */
    final Set<Integer> brokenFrames = Collections.synchronizedSet(new HashSet<>());
    /** Frames that are fine, but whose submit tells that an older one was broken, because real decoders work on several frames at once. They get decoded anyway. */
    final Set<Integer> framesWithOlderProblem = Collections.synchronizedSet(new HashSet<>());
    /** How many frames are there already, for web videos that still get loaded. */
    volatile int loadedFrames = Integer.MAX_VALUE;
    @Nullable
    volatile IOException openProblem;
    @Nullable
    volatile VideoFormatException decodeProblem;
    volatile boolean hdr;
    /** What the header of the file says about its length, or -1 for the truth. */
    volatile long headerDuration = -1L;
    volatile boolean waiting;
    volatile boolean closed;
    volatile int openReaders;
    volatile int openDecoders;
    volatile Degradation degradation = Degradation.NONE;
    volatile int submittedPackets;
    private final FramePool<VideoFrame> pool = new FramePool<>(VideoFrame::new, 128);
    private final Set<VideoFrame> knownFrames = Collections.newSetFromMap(new IdentityHashMap<>());

    FakeMedia(int frames, double framesPerSecond, int keyFrameInterval, int audioFrames, @NotNull LongSupplier nanoTime) {
        this.frames = frames;
        this.framesPerSecond = framesPerSecond;
        this.keyFrameInterval = keyFrameInterval;
        this.audioFrames = audioFrames;
        this.nanoTime = nanoTime;
    }

    long getFrameTime(int frame) {
        return this.firstFrameTime + Math.round(frame * 1_000_000.0D / this.framesPerSecond);
    }

    int getFrameAt(long time) {
        int frame = (int) Math.max(0L, Math.min(this.frames - 1, Math.round(((time - this.firstFrameTime) * this.framesPerSecond) / 1_000_000.0D) + 1));
        while ((frame > 0) && (this.getFrameTime(frame) > time)) frame--;
        return frame;
    }

    static short getSample(long audioFrame) {
        // Never 0, so silence can be told apart
        return (short) (1 + (audioFrame % 30_011L));
    }

    @Override
    @NotNull
    public Media open(@NotNull BooleanSupplier cancelled) throws IOException {
        this.awaitFrame(0);
        IOException problem = this.openProblem;
        if (problem != null) throw problem;
        return this;
    }

    @Override
    @NotNull
    public MediaInfo getInfo() {
        boolean audio = this.audioFrames > 0;
        long duration = this.headerDuration;
        return new MediaInfo(16, 16, this.framesPerSecond, (duration >= 0L) ? duration : this.getFrameTime(this.frames), 0L, audio ? AUDIO_TRACKS : List.of(), audio ? AUDIO_TRACKS.get(0) : null, null);
    }

    @NotNull
    private static TrackInfo createAudioTrack(long number, @NotNull String language) {
        return new TrackInfo(number, TrackType.AUDIO, "Test", language, null, Set.of(), null);
    }

    @Override
    @NotNull
    public SubtitleReader openSubtitles(@NotNull TrackInfo track, @NotNull SubtitleOptions options, @NotNull BooleanSupplier cancelled) {
        throw new UnsupportedOperationException("See SubtitleSimulation");
    }

    /**
     * Real readers wait here. The simulation only has one thread, so nothing could ever get loaded then. Instead, the read fails without changing anything and the engine tries
     * it again, which looks the same from the outside.
     */
    private void awaitFrame(int frame) throws IOException {
        if (this.closed) throw new IOException("closed");
        this.waiting = frame >= this.loadedFrames;
        if (this.waiting) throw new PacketReader.CancelledException("not loaded yet");
    }

    @Override
    public boolean isStalled() {
        return this.waiting;
    }

    @Override
    public void close() {
        this.closed = true;
    }

    /**
     * Checks that every picture got released.
     */
    boolean hasLeakedPictures() {
        synchronized (this.knownFrames) {
            for (int i = this.knownFrames.size(); i > 0; i--) {
                if (!this.knownFrames.contains(this.pool.acquire(16, 16, PixelFormat.MONOCHROME_8))) return true;
            }
        }
        return false;
    }

    static long readTime(@NotNull DecodedPicture picture) {
        long time = 0L;
        for (int i = 0; i < 8; i++) time = (time << 8) | (picture.frame.planes[0][VideoFrame.ORIGIN + i] & 0xFFL);
        return time;
    }

    @Override
    @NotNull
    public PacketReader openVideoReader() {
        return new Reader(true);
    }

    @Override
    @NotNull
    public PacketReader openAudioReader(@NotNull TrackInfo track) {
        return new Reader(false);
    }

    @Override
    @NotNull
    public VideoDecoder createPictureDecoder() {
        return new Decoder();
    }

    @Override
    @NotNull
    public AudioDecoder createAudioDecoder(@NotNull TrackInfo track) throws VideoFormatException {
        if (track.equals(AUDIO_TRACKS.get(2))) throw new VideoFormatException(Problem.BROKEN_DATA, "test");
        return new SampleDecoder(track.equals(AUDIO_TRACKS.get(1)));
    }

    private final class Reader implements PacketReader {

        private final boolean video;
        private int next;

        private Reader(boolean video) {
            this.video = video;
            FakeMedia.this.openReaders++;
        }

        private int getPackets() {
            return this.video ? FakeMedia.this.frames : (((FakeMedia.this.audioFrames + PACKET_FRAMES) - 1) / PACKET_FRAMES);
        }

        private long getTime(int packet) {
            return this.video ? FakeMedia.this.getFrameTime(packet) : ((packet * (long) PACKET_FRAMES * 1_000_000L) / SAMPLE_RATE);
        }

        @Override
        @Nullable
        public MediaPacket read() throws IOException {
            if (this.next >= this.getPackets()) return null;
            long time = this.getTime(this.next);
            FakeMedia.this.awaitFrame(FakeMedia.this.getFrameAt(time));
            int packet = this.next++;
            byte[] data = {(byte) (packet >> 24), (byte) (packet >> 16), (byte) (packet >> 8), (byte) packet};
            return new MediaPacket(data, 0, 4, time, 0L, 0L, !this.video || ((packet % FakeMedia.this.keyFrameInterval) == 0));
        }

        @Override
        public void seek(long time) {
            int frame = FakeMedia.this.getFrameAt(time);
            this.next = this.video ? (frame - (frame % FakeMedia.this.keyFrameInterval)) : (int) Math.max(0L, Math.min(this.getPackets(), (time * SAMPLE_RATE) / 1_000_000L / PACKET_FRAMES) - 3L);
        }

        @Override
        public long findKeyFrame(long time) {
            int frame = FakeMedia.this.getFrameAt(time);
            return FakeMedia.this.getFrameTime(frame - (frame % FakeMedia.this.keyFrameInterval));
        }

        @Override
        public long findEnd() {
            return FakeMedia.this.getFrameTime(FakeMedia.this.frames);
        }

        @Override
        public void close() {
            FakeMedia.this.openReaders--;
        }

    }

    private final class Decoder implements VideoDecoder {

        private final ArrayDeque<DecodedPicture> pictures = new ArrayDeque<>();
        private final ArrayDeque<Long> finishedAt = new ArrayDeque<>();
        private boolean started;
        /** Real decoders leave out the frames between a broken one and the next key frame. */
        private boolean skipping;
        private Degradation degradation = Degradation.NONE;

        private Decoder() {
            FakeMedia.this.openDecoders++;
        }

        @Override
        public void submit(byte @NotNull [] data, int offset, int size, long timestamp) throws VideoFormatException {
            FakeMedia.this.submittedPackets++;
            int frame = ((data[0] & 0xFF) << 24) | ((data[1] & 0xFF) << 16) | ((data[2] & 0xFF) << 8) | (data[3] & 0xFF);
            VideoFormatException problem = FakeMedia.this.decodeProblem;
            if (problem != null) throw problem;
            boolean broken = FakeMedia.this.brokenFrames.contains(frame);
            if (broken) this.skipping = true;
            if (((frame % FakeMedia.this.keyFrameInterval) == 0) && !broken) {
                this.started = true;
                this.skipping = false;
            }
            if (!this.skipping) this.decode(frame, timestamp);
            if (broken || FakeMedia.this.framesWithOlderProblem.remove(frame)) throw new VideoFormatException(Problem.BROKEN_DATA, "test");
        }

        private void decode(int frame, long timestamp) {
            if (!this.started) throw new AssertionError("Frame " + frame + " can't get decoded, because the decoder didn't see the key frame before it");
            if ((this.degradation == Degradation.SKIP_FRAMES) && ((frame % 2) == 1)) return;
            VideoFrame picture;
            synchronized (FakeMedia.this.knownFrames) {
                picture = FakeMedia.this.pool.acquire(16, 16, PixelFormat.MONOCHROME_8);
                FakeMedia.this.knownFrames.add(picture);
            }
            long time = FakeMedia.this.getFrameTime(frame);
            for (int i = 0; i < 8; i++) picture.planes[0][VideoFrame.ORIGIN + i] = (byte) (time >> (56 - (8 * i)));
            VideoColors colors = new VideoColors(VideoColors.UNSPECIFIED, FakeMedia.this.hdr ? ColorInfo.TRANSFER_PQ : VideoColors.UNSPECIFIED, VideoColors.UNSPECIFIED, false, true, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN);
            this.pictures.add(new DecodedPicture(picture, 16, 16, timestamp, colors, null));
            long now = FakeMedia.this.nanoTime.getAsLong();
            long cost = FakeMedia.this.decodeNanos;
            if (this.degradation == Degradation.SKIP_FILTERS) cost = (cost * 3L) / 4L;
            // The clock can have negative times, so an idle decoder has no useful time to compare with
            long start = this.finishedAt.isEmpty() ? now : this.finishedAt.peekLast();
            this.finishedAt.add(Math.max(start, now) + cost);
        }

        @Override
        @Nullable
        public DecodedPicture poll() {
            if (this.finishedAt.isEmpty() || ((this.finishedAt.peek() - FakeMedia.this.nanoTime.getAsLong()) > 0L)) return null;
            this.finishedAt.poll();
            return this.pictures.poll();
        }

        @Override
        @Nullable
        public DecodedPicture await(long timeoutMillis) {
            return this.poll();
        }

        @Override
        public int getPendingPictures() {
            return this.pictures.size();
        }

        @Override
        public void restart() {
        }

        @Override
        public void reset() {
            this.started = false;
            this.skipping = false;
            this.finishedAt.clear();
            for (DecodedPicture picture : this.pictures) picture.release();
            this.pictures.clear();
        }

        @Override
        public void setPace(long timestamp, double nanosPerUnit, long reserveNanos) {
        }

        @Override
        public void clearPace() {
        }

        @Override
        public long estimateNanos(int size, long timestamp) {
            return FakeMedia.this.decodeNanos;
        }

        @Override
        public double getLoad() {
            return (FakeMedia.this.decodeNanos * FakeMedia.this.framesPerSecond) / 1.0E9D;
        }

        @Override
        public void setDegradation(@NotNull Degradation degradation) {
            this.degradation = degradation;
            FakeMedia.this.degradation = degradation;
        }

        @Override
        public void close() {
            this.reset();
            FakeMedia.this.openDecoders--;
        }

    }

    private final class SampleDecoder implements AudioDecoder {

        private final boolean negative;
        private int lastPacket = -2;

        private SampleDecoder(boolean negative) {
            this.negative = negative;
        }

        @Override
        public int getChannels() {
            return 1;
        }

        @Override
        public int getSampleRate() {
            return SAMPLE_RATE;
        }

        @Override
        public int getMaxSamplesPerPacket() {
            return PACKET_FRAMES;
        }

        @Override
        public int decode(byte @NotNull [] packet, int offset, int size, short @NotNull [] output, int outputOffset) {
            int number = ((packet[0] & 0xFF) << 24) | ((packet[1] & 0xFF) << 16) | ((packet[2] & 0xFF) << 8) | (packet[3] & 0xFF);
            boolean ready = (number == 0) || (this.lastPacket == (number - 1));
            this.lastPacket = number;
            if (!ready) return 0;
            int count = Math.min(PACKET_FRAMES, FakeMedia.this.audioFrames - (number * PACKET_FRAMES));
            for (int i = 0; i < count; i++) {
                short sample = getSample((number * (long) PACKET_FRAMES) + i);
                output[outputOffset + i] = this.negative ? (short) -sample : sample;
            }
            return count;
        }

        @Override
        public void reset() {
            this.lastPacket = -2;
        }

    }

}
