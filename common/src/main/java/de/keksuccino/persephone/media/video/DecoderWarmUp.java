package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.job.DecoderThreads;
import de.keksuccino.persephone.media.video.decoder.job.ThreadedDecoder;
import de.keksuccino.persephone.threading.DaemonThreads;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
 * Prepares the decoders before the first video starts. Java first runs new code very slowly and only compiles what gets used a lot, so the first second of the first video needs several times as long as the rest.
 * Decoding tiny videos over and over again in the background gets that done early.<br><br>
 *
 * <b>Why the videos have to be special:</b> Java leaves out all branches of a method that never ran before it got compiled. Once a real video takes one of them, Java throws the compiled code away and needs the slow one
 * again, right when the video starts. So the videos have to take as many of the branches as possible that real videos take, see {@link WarmUpVideo}.<br><br>
 *
 * <b>Nobody should notice it:</b>
 * <ul>
 *     <li>All decoding happens in the background, see {@link ThreadedDecoder#setBackground()}. It uses a single thread, and only while no real video has anything to do. More threads wouldn't make it much faster,
 *     because Java needs most of the time for compiling.</li>
 *     <li>It sleeps longer than it works, so a game that loads at the same time only gets a bit slower. A low priority would look like the better way, but it's dangerous, see {@link DecoderThreads#lock}.</li>
 *     <li>Compiling happens on threads of Java with normal priority, which nobody can change. A real video that just starts needs them for itself. So the warm-up doesn't do anything until all frames of real
 *     videos are finished, and ends when one of them plays.</li>
 * </ul>
 */
final class DecoderWarmUp {

    static final DecoderWarmUp INSTANCE = new DecoderWarmUp(DecoderWarmUp::play);

    private static final Logger LOGGER = LogManager.getLogger();
    /** Nearly everything important is compiled after this many pictures. Twice as many need a lot more CPU time, and only make the start of a video a bit faster. */
    private static final int PICTURES = 3000;
    /** Normally, it takes less than 10 seconds. It can be more than 30 while the game loads, and even longer while videos get opened. */
    private static final long MAX_NANOS = 120_000_000_000L;
    /** Like the queue of a real video. Submitting everything at once would need memory for all pictures of the file. */
    private static final int MAX_PENDING_PICTURES = 8;
    private static final long WAIT_MILLIS = 1000L;
    /**
     * How much longer the warm-up sleeps after every round than the round took. If all cores are busy, for example because the game loads, the whole warm-up always costs about 1.5 seconds. A longer pause only spreads them over
     * more time: with this one, everything else is about 13 % slower while the warm-up runs, and without any pause it would be 25 %.
     */
    private static final int PAUSE_FACTOR = 2;
    /** How long real videos must have nothing to do before the warm-up goes on. */
    private static final long PAUSE_MILLIS = 500L;

    private final Player player;
    /** The videos that wait, run or are done. {@link #start} ignores them. */
    private final Set<WarmUpVideo> started = EnumSet.noneOf(WarmUpVideo.class);
    private final ArrayDeque<WarmUpVideo> waiting = new ArrayDeque<>();
    private boolean running;

    /**
     * Only for tests, everybody else uses {@link #INSTANCE}.
     */
    DecoderWarmUp(@NotNull Player player) {
        this.player = player;
    }

    /**
     * Starts the warm-up in the background, one video after the other. A video that waits, runs or is done already gets ignored. If a real video came in between, the next call starts it again.
     *
     * @param videos The most important one first.
     */
    synchronized void start(@NotNull List<WarmUpVideo> videos) {
        for (WarmUpVideo video : videos) {
            if (this.started.add(video)) this.waiting.add(video);
        }
        if (this.running || this.waiting.isEmpty()) return;
        DaemonThreads.start("Persephone-VideoDecoderWarmUp", this::run);
        // Starting a thread can fail, so this has to come afterwards. The thread can't be over already, because it needs the lock of this method to end.
        this.running = true;
    }

    private void run() {
        for (WarmUpVideo video = this.takeNext(); video != null; video = this.takeNext()) {
            boolean completed = false;
            try {
                if (!this.player.play(video)) this.forget(video);
                completed = true;
            } catch (Exception ex) {
                // Trying it again wouldn't help. The first real video is slower then, and the others still get their warm-up.
                LOGGER.warn("[PERSEPHONE] The warm-up of a video decoder failed: {}", video, ex);
                completed = true;
            } finally {
                if (!completed) this.abort(video);
            }
        }
    }

    @Nullable
    private synchronized WarmUpVideo takeNext() {
        WarmUpVideo video = this.waiting.poll();
        if (video == null) this.running = false;
        return video;
    }

    private synchronized void forget(WarmUpVideo video) {
        this.started.remove(video);
    }

    /**
     * An error ends the thread, for example when the game has no memory left. The next call of {@link #start} creates a new one, which also goes on with the videos that still wait.
     */
    private synchronized void abort(WarmUpVideo video) {
        this.forget(video);
        this.running = false;
    }

    /**
     * The {@link Player} of the {@link #INSTANCE}.<br>
     * A video that got opened but not started yet only decodes its first pictures and then waits, sometimes for a long time. That's a good moment for the warm-up, so only a video that plays ends it.
     */
    static boolean play(@NotNull WarmUpVideo video) throws Exception {
        List<byte[]> packets = video.readPackets();
        DecoderThreads threads = DecoderThreads.INSTANCE;
        long end = System.nanoTime() + MAX_NANOS;
        // No real number, so it always starts with a pause. A video that just got opened starts its first frame in a moment.
        long lastFrame = -1L;
        int pictures = 0;
        try (ThreadedDecoder<?> decoder = video.createDecoder()) {
            decoder.setBackground();
            while ((pictures < PICTURES) && (System.nanoTime() < end) && !threads.hasPlayingDecoders()) {
                long frame = threads.getStartedFrames();
                if ((frame == lastFrame) && !threads.hasBusyDecoders()) {
                    long start = System.nanoTime();
                    pictures += decode(decoder, packets, frame);
                    TimeUnit.NANOSECONDS.sleep(PAUSE_FACTOR * (System.nanoTime() - start));
                } else {
                    lastFrame = frame;
                    Thread.sleep(PAUSE_MILLIS);
                }
            }
        }
        return pictures >= PICTURES;
    }

    /**
     * Decodes the video once, or until a real video starts a frame. The next round can start anyway, because the video starts with a key frame.
     *
     * @param frame The number of frames that real videos started so far.
     * @return How many pictures got finished.
     */
    private static int decode(ThreadedDecoder<?> decoder, List<byte[]> packets, long frame) throws Exception {
        int pictures = 0;
        for (byte[] packet : packets) {
            if (DecoderThreads.INSTANCE.getStartedFrames() != frame) break;
            decoder.submit(packet, 0, packet.length, 0L);
            pictures += finishPictures(decoder, MAX_PENDING_PICTURES);
        }
        return pictures + finishPictures(decoder, 0);
    }

    /**
     * Waits until there are only a few pictures left, and returns how many got finished.
     */
    private static int finishPictures(ThreadedDecoder<?> decoder, int left) throws Exception {
        int count = 0;
        while (decoder.getPendingPictures() > left) {
            DecodedPicture picture = decoder.await(WAIT_MILLIS);
            // A real video can need all the time for itself. Then it's better to look what's going on.
            if (picture == null) break;
            if (picture.grain != null) copy(picture);
            picture.release();
            count++;
        }
        return count;
    }

    /**
     * The film grain doesn't get added by the decoder, but by everything that reads the pixels.
     */
    private static void copy(DecodedPicture picture) {
        for (int plane = 0; plane < picture.frame.numPlanes; plane++) picture.copyPlane(plane);
    }

    /**
     * Decodes a video until the decoder is fast.
     */
    @FunctionalInterface
    interface Player {

        /**
         * @return False if it couldn't get finished, because real videos were more important.
         */
        boolean play(@NotNull WarmUpVideo video) throws Exception;

    }

}
