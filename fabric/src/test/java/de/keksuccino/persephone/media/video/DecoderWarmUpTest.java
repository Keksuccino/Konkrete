package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

@Timeout(20)
class DecoderWarmUpTest {

    private static final long WAIT_MILLIS = 10000L;

    private final BlockingQueue<WarmUpVideo> played = new LinkedBlockingQueue<>();

    @Test
    void everyVideoGetsPlayedOnceInTheRightOrder() throws InterruptedException {
        DecoderWarmUp warmUp = this.create(video -> true);
        warmUp.start(List.of(WarmUpVideo.VP9, WarmUpVideo.AV1, WarmUpVideo.VP9));
        assertEquals(WarmUpVideo.VP9, this.next());
        assertEquals(WarmUpVideo.AV1, this.next());
        warmUp.start(List.of(WarmUpVideo.AV1, WarmUpVideo.VP8, WarmUpVideo.VP9));
        assertEquals(WarmUpVideo.VP8, this.next());
        assertNull(this.played.poll(50L, TimeUnit.MILLISECONDS));
    }

    /** The thread uses a decoder, and a low priority is dangerous there, see the lock of the decoder threads. */
    @Test
    void theThreadHasNoLowPriority() throws InterruptedException {
        BlockingQueue<Integer> priorities = new LinkedBlockingQueue<>();
        new DecoderWarmUp(video -> priorities.add(Thread.currentThread().getPriority())).start(List.of(WarmUpVideo.AV1));
        assertEquals(Thread.NORM_PRIORITY, priorities.poll(WAIT_MILLIS, TimeUnit.MILLISECONDS));
    }

    @Test
    void theNextCallRepeatsWhatARealVideoStopped() throws InterruptedException {
        DecoderWarmUp warmUp = this.create(video -> false);
        warmUp.start(List.of(WarmUpVideo.AV1));
        assertEquals(WarmUpVideo.AV1, this.next());
        this.startUntilPlayed(warmUp, WarmUpVideo.AV1);
    }

    @Test
    void anExceptionDoesNotStopTheOtherVideos() throws InterruptedException {
        DecoderWarmUp warmUp = this.create(video -> {
            if (video == WarmUpVideo.AV1) throw new IllegalStateException("Only a test");
            return true;
        });
        warmUp.start(List.of(WarmUpVideo.AV1, WarmUpVideo.VP9));
        assertEquals(WarmUpVideo.AV1, this.next());
        assertEquals(WarmUpVideo.VP9, this.next());
    }

    /** An error ends the thread, like when the game has no memory left. */
    @Test
    void theNextCallContinuesAfterAnError() throws InterruptedException {
        boolean[] failed = new boolean[1];
        DecoderWarmUp warmUp = this.create(video -> {
            if (failed[0]) return true;
            failed[0] = true;
            throw new StackOverflowError("Only a test");
        });
        warmUp.start(List.of(WarmUpVideo.AV1, WarmUpVideo.VP9));
        assertEquals(WarmUpVideo.AV1, this.next());
        this.startUntilPlayed(warmUp, WarmUpVideo.VP9);
        assertEquals(WarmUpVideo.AV1, this.next());
    }

    @Test
    void aVideoThatPlaysEndsTheWarmUp() throws Exception {
        BlockingQueue<Boolean> results = new LinkedBlockingQueue<>();
        try (VideoDecoder decoder = WarmUpVideo.VP8.createDecoder()) {
            new DecoderWarmUp(video -> results.add(DecoderWarmUp.play(video))).start(List.of(WarmUpVideo.AV1));
            // Only videos that play have a pace
            decoder.setPace(0L, 1.0D, 0L);
            assertEquals(false, results.poll(WAIT_MILLIS, TimeUnit.MILLISECONDS));
        }
    }

    @NotNull
    private DecoderWarmUp create(@NotNull DecoderWarmUp.Player player) {
        return new DecoderWarmUp(video -> {
            this.played.add(video);
            return player.play(video);
        });
    }

    private WarmUpVideo next() throws InterruptedException {
        return this.played.poll(WAIT_MILLIS, TimeUnit.MILLISECONDS);
    }

    /** The thread needs a moment to end after its last video, and calls before that don't do anything. */
    private void startUntilPlayed(DecoderWarmUp warmUp, WarmUpVideo video) throws InterruptedException {
        WarmUpVideo next = null;
        for (long end = System.nanoTime() + (WAIT_MILLIS * 1_000_000L); (next == null) && (System.nanoTime() < end); next = this.played.poll(1L, TimeUnit.MILLISECONDS)) warmUp.start(List.of(WarmUpVideo.AV1));
        assertEquals(video, next);
    }

}
