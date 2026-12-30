package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.ChapterType;
import de.keksuccino.persephone.media.video.player.loop.LoopMemory;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Videos that loop get recorded and play without a decoder afterwards. Nobody should notice that, except for the decoder.
 */
class LoopPlaybackTest {

    private static final long SECOND = 1_000_000L;

    private final List<PlaybackSimulation> simulations = new ArrayList<>();

    @NotNull
    private PlaybackSimulation create(int frames, double framesPerSecond, double audioSeconds, @NotNull LoopMemory memory) {
        PlaybackSimulation simulation = new PlaybackSimulation(frames, framesPerSecond, 30, (int) (audioSeconds * FakeMedia.SAMPLE_RATE), memory);
        this.simulations.add(simulation);
        simulation.engine.setLoop(true);
        return simulation;
    }

    /** A video with 2 seconds and 60 pictures that already plays from its recording. */
    @NotNull
    private PlaybackSimulation createRecorded() {
        PlaybackSimulation simulation = this.create(60, 30.0D, 2.0D, new LoopMemory(1L << 20));
        simulation.engine.play();
        simulation.runUntil(() -> simulation.loops == 1, 4000);
        simulation.run(100);
        assertPlaysRecording(simulation);
        return simulation;
    }

    private static void assertPlaysRecording(@NotNull PlaybackSimulation simulation) {
        assertEquals(0, simulation.media.openDecoders);
        assertTrue(simulation.loopMemory.getUsed() > 0L);
    }

    private static void assertShows(@NotNull PlaybackSimulation simulation, long time) {
        assertEquals(simulation.media.getFrameTime(simulation.media.getFrameAt(time)), simulation.getVisibleTime());
    }

    @AfterEach
    void closeEverything() {
        for (PlaybackSimulation simulation : this.simulations) {
            simulation.engine.close();
            simulation.run(5);
            assertTrue(simulation.isFinished());
            assertEquals(0, simulation.media.openReaders);
            assertEquals(0, simulation.media.openDecoders);
            assertFalse(simulation.media.hasLeakedPictures());
            assertEquals(0L, simulation.loopMemory.getUsed());
        }
    }

    /**
     * The last value is the difference between picture and sound. Loops can cut off the last pictures or show the last one for longer.
     */
    @ParameterizedTest
    @CsvSource({"24, 60, 0", "30, 60, 0", "60, 60, 0", "60, 144, 0", "60, 25, 0", "120, 60, 0", "25, 10, 0", "30, 60, -0.05", "30, 60, 0.4"})
    void looksTheSameAsWithADecoder(double framesPerSecond, double rendersPerSecond, double longerAudio) {
        int frames = (int) (framesPerSecond * 1.5D);
        List<List<Long>> results = new ArrayList<>();
        for (long memory : new long[] {0L, 1L << 20}) {
            PlaybackSimulation simulation = this.create(frames, framesPerSecond, 1.5D + longerAudio, new LoopMemory(memory));
            simulation.rendersPerSecond = rendersPerSecond;
            simulation.engine.play();
            simulation.run(8000);
            assertEquals((memory > 0L) ? 0 : 1, simulation.media.openDecoders);
            assertTrue(simulation.loops >= 3);
            List<Long> shown = new ArrayList<>();
            for (PlaybackSimulation.Shown picture : simulation.shown) {
                shown.add((long) picture.render());
                shown.add(picture.time());
            }
            results.add(shown);
        }
        assertEquals(results.get(0), results.get(1));
    }

    @Test
    void decodesOnlyOneLoop() {
        PlaybackSimulation simulation = this.createRecorded();
        int packets = simulation.media.submittedPackets;
        assertEquals(60, packets);
        simulation.run(10_000);
        assertEquals(packets, simulation.media.submittedPackets);
        assertEquals(VideoPlayerState.PLAYING, simulation.engine.getState());
        // The sound still has its own reader
        assertEquals(1, simulation.media.openReaders);
    }

    @Test
    void jumpsToEveryPosition() {
        PlaybackSimulation simulation = this.createRecorded();
        Random random = new Random(5L);
        for (int i = 0; i < 100; i++) {
            if (random.nextInt(4) == 0) simulation.engine.togglePause();
            boolean playing = simulation.engine.isPlayRequested();
            long target = random.nextLong(2L * SECOND);
            simulation.engine.seek(target, random.nextBoolean());
            simulation.runUntil(() -> simulation.engine.getPictureTime() == simulation.media.getFrameTime(simulation.media.getFrameAt(target)), 200);
            assertShows(simulation, target);
            simulation.run(random.nextInt(300));
            if (playing) assertTrue(Math.abs(simulation.engine.getTime() - simulation.engine.getPictureTime()) < (SECOND / 10L));
        }
        assertPlaysRecording(simulation);
        assertEquals(60, simulation.media.submittedPackets);
    }

    @Test
    void jumpsToChaptersWithoutThePictureBefore() {
        PlaybackSimulation simulation = this.createRecorded();
        // In the middle of the picture at 1 second
        long start = SECOND + 15_000L;
        simulation.engine.setChapters(List.of(new Chapter(1, 0, 0L, start * 1000L, ChapterType.CONTENT, List.of()), new Chapter(2, 0, start * 1000L, 2_000_000_000L, ChapterType.CONTENT, List.of())));
        simulation.engine.seek(100_000L, true);
        simulation.run(100);
        int shown = simulation.shown.size();
        assertTrue(simulation.engine.seekToNextChapter());
        simulation.run(200);
        assertEquals(simulation.media.getFrameTime(31), simulation.shown.get(shown).time());
    }

    @Test
    void stepsAndChangesItsSpeed() {
        PlaybackSimulation simulation = this.createRecorded();
        simulation.engine.seek(0L, true);
        simulation.engine.pause();
        simulation.run(100);
        for (int i = 1; i <= 61; i++) {
            simulation.engine.stepForward();
            simulation.run(50);
            assertEquals(simulation.media.getFrameTime(i % 60), simulation.getVisibleTime());
        }
        simulation.engine.setSpeed(4.0D);
        simulation.engine.play();
        int loops = simulation.loops;
        simulation.run(5000);
        assertEquals(loops + 10, simulation.loops, 1);
        assertEquals(60, simulation.media.submittedPackets);
    }

    @Test
    void endsWhenItShouldNotLoopAnymore() {
        PlaybackSimulation simulation = this.createRecorded();
        simulation.engine.setLoop(false);
        simulation.run(4000);
        assertEquals(VideoPlayerState.ENDED, simulation.engine.getState());
        assertEquals(simulation.media.getFrameTime(59), simulation.getVisibleTime());
        // Playing it again doesn't need the decoder either
        simulation.engine.play();
        simulation.run(1000);
        assertEquals(VideoPlayerState.PLAYING, simulation.engine.getState());
        assertPlaysRecording(simulation);
    }

    /**
     * The first pictures of the next loop are in the queue already when that loop gets cancelled. The game stands still until after the end, so all of them are late.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void theLastPictureStaysWhenTheNextLoopGetsCancelled(boolean recorded) {
        PlaybackSimulation simulation = this.create(60, 30.0D, 0.0D, new LoopMemory(recorded ? (1L << 20) : 0L));
        simulation.engine.play();
        simulation.runUntil(() -> simulation.loops == 1, 4000);
        simulation.run(1850);
        simulation.engine.setLoop(false);
        simulation.freeze(1000);
        simulation.run(500);
        assertEquals(VideoPlayerState.ENDED, simulation.engine.getState());
        assertEquals(simulation.media.getFrameTime(59), simulation.getVisibleTime());
    }

    @Test
    void recordsNothingWithoutLooping() {
        PlaybackSimulation simulation = this.create(60, 30.0D, 2.0D, new LoopMemory(1L << 20));
        simulation.engine.play();
        simulation.run(500);
        assertTrue(simulation.loopMemory.getUsed() > 0L);
        simulation.engine.setLoop(false);
        simulation.run(10);
        assertEquals(0L, simulation.loopMemory.getUsed());
        // The rest of this loop isn't enough for a recording
        simulation.engine.setLoop(true);
        simulation.runUntil(() -> simulation.loops == 1, 3000);
        simulation.run(100);
        assertEquals(1, simulation.media.openDecoders);
        simulation.runUntil(() -> simulation.loops == 2, 3000);
        simulation.run(100);
        assertPlaysRecording(simulation);
    }

    @Test
    void onlyRecordsCompleteLoops() {
        PlaybackSimulation simulation = this.create(90, 30.0D, 3.0D, new LoopMemory(1L << 20));
        simulation.engine.play();
        simulation.run(1000);
        simulation.engine.seek(2L * SECOND, true);
        simulation.runUntil(() -> simulation.loops == 1, 3000);
        simulation.run(100);
        assertEquals(1, simulation.media.openDecoders);
        simulation.runUntil(() -> simulation.loops == 2, 4000);
        simulation.run(100);
        assertPlaysRecording(simulation);
        int shown = simulation.shown.size();
        simulation.run(3000);
        assertEquals(90, simulation.shown.size() - shown, 1);
    }

    /**
     * When the game stood still for too long, the video goes on at a later key frame, so the pictures in front of it are missing in this loop. That key frame can be late already or come right in time.
     */
    @ParameterizedTest
    @ValueSource(ints = {1500, 1700, 1900})
    void neverRecordsLoopsWithAGap(int milliseconds) {
        PlaybackSimulation simulation = this.create(90, 30.0D, 0.0D, new LoopMemory(1L << 20));
        simulation.engine.play();
        simulation.run(300);
        simulation.freeze(milliseconds);
        simulation.runUntil(() -> simulation.loops == 1, 4000);
        simulation.run(100);
        assertEquals(1, simulation.media.openDecoders);
        simulation.runUntil(() -> simulation.media.openDecoders == 0, 20_000);
        assertPlaysRecording(simulation);
        int shown = simulation.shown.size();
        simulation.run(3000);
        assertEquals(90, simulation.shown.size() - shown, 1);
    }

    /**
     * The decoder tells about the broken picture right away, with one of the next packets, or only after the last one.
     */
    @ParameterizedTest
    @CsvSource({"20, false", "59, false", "-1, true"})
    void neverRecordsLoopsWithMissingPictures(int brokenFrame, boolean problemAtEnd) {
        PlaybackSimulation simulation = this.create(60, 30.0D, 2.0D, new LoopMemory(1L << 20));
        if (brokenFrame >= 0) simulation.media.brokenFrames.add(brokenFrame);
        simulation.media.problemAtEnd = problemAtEnd;
        simulation.engine.play();
        simulation.runUntil(() -> simulation.loops == 2, 6000);
        simulation.run(500);
        assertEquals(1, simulation.media.openDecoders);
        assertEquals(VideoPlayerState.PLAYING, simulation.engine.getState());
        // Real files don't get repaired, but a decoder can also fail because there was no memory for a moment
        simulation.media.brokenFrames.clear();
        simulation.media.problemAtEnd = false;
        simulation.runUntil(() -> simulation.media.openDecoders == 0, 20_000);
        assertPlaysRecording(simulation);
        int shown = simulation.shown.size();
        simulation.run(2000);
        assertEquals(60, simulation.shown.size() - shown, 1);
    }

    /**
     * Recording takes some time, and a file with a broken picture would need it in every loop for nothing.
     */
    @Test
    void waitsLongerAfterEveryFailedRecording() {
        PlaybackSimulation simulation = this.create(60, 30.0D, 2.0D, new LoopMemory(1L << 20));
        simulation.media.brokenFrames.add(40);
        simulation.engine.play();
        List<Integer> recordedLoops = new ArrayList<>();
        for (int i = 1; i <= 16; i++) {
            simulation.run(400);
            if (simulation.loopMemory.getUsed() > 0L) recordedLoops.add(i);
            int loop = i;
            simulation.runUntil(() -> simulation.loops == loop, 3000);
        }
        assertEquals(List.of(1, 3, 7, 15), recordedLoops);
    }

    @Test
    void neverRecordsPicturesWithLessQuality() {
        PlaybackSimulation simulation = this.create(120, 60.0D, 2.0D, new LoopMemory(1L << 20));
        // Too slow for 60 pictures per second
        simulation.media.decodeNanos = 25_000_000L;
        simulation.engine.play();
        simulation.runUntil(() -> simulation.loops == 3, 10_000);
        assertEquals(1, simulation.media.openDecoders);
        simulation.media.decodeNanos = 1_000_000L;
        simulation.runUntil(() -> simulation.media.openDecoders == 0, 60_000);
        assertPlaysRecording(simulation);
        int shown = simulation.shown.size();
        simulation.run(2000);
        assertEquals(120, simulation.shown.size() - shown, 2);
    }

    @Test
    void goesOnWithoutEnoughMemory() {
        LoopMemory memory = new LoopMemory(256L * 1024L);
        PlaybackSimulation first = this.create(60, 30.0D, 0.0D, memory);
        PlaybackSimulation second = this.create(60, 30.0D, 0.0D, memory);
        first.engine.play();
        first.run(3000);
        assertPlaysRecording(first);
        long used = memory.getUsed();
        second.engine.play();
        second.run(6500);
        // The first one keeps its memory
        assertEquals(used, memory.getUsed());
        assertEquals(1, second.media.openDecoders);
        assertEquals(3, second.loops);
        assertEquals(VideoPlayerState.PLAYING, second.engine.getState());
        first.run(3000);
        assertPlaysRecording(first);
        // Now there is enough memory for the second one
        first.engine.close();
        first.run(5);
        second.run(20_000);
        assertPlaysRecording(second);
        // Both share the memory, so it's only empty after closing this one too
        second.engine.close();
        second.run(5);
    }

    @Test
    void freesTheRecordingWhenNobodyWatches() {
        PlaybackSimulation simulation = this.createRecorded();
        simulation.watched = false;
        simulation.run(5000);
        // It would be a waste to record it again just because somebody looked away for a moment
        assertTrue(simulation.loopMemory.getUsed() > 0L);
        simulation.run(30_000);
        assertEquals(0L, simulation.loopMemory.getUsed());
        simulation.watched = true;
        simulation.run(1000);
        assertTrue(Math.abs(simulation.engine.getTime() - simulation.engine.getPictureTime()) < (SECOND / 10L));
        simulation.run(4000);
        assertPlaysRecording(simulation);
        simulation.engine.pause();
        simulation.run(31_000);
        assertEquals(0L, simulation.loopMemory.getUsed());
        assertEquals(0, simulation.media.openDecoders);
    }

    /**
     * Without sound, nothing else would wake the worker thread up again.
     */
    @Test
    void neverSleepsForeverWithARecording() throws InterruptedException {
        PlaybackSimulation simulation = this.create(60, 30.0D, 0.0D, new LoopMemory(1L << 20));
        simulation.engine.play();
        simulation.run(3000);
        assertPlaysRecording(simulation);
        simulation.watched = false;
        simulation.run(5000);
        simulation.engine.pause();
        simulation.run(10);
        assertNotEquals(PlaybackWorker.WAIT_FOR_CHANGE, simulation.engine.getWorker().work());
        simulation.run(31_000);
        assertEquals(0L, simulation.loopMemory.getUsed());
        assertEquals(PlaybackWorker.WAIT_FOR_CHANGE, simulation.engine.getWorker().work());
    }

    @Test
    void comesBackFromTheRecordingWhenSomebodyLooksAgain() {
        PlaybackSimulation simulation = this.createRecorded();
        for (int i = 0; i < 5; i++) {
            simulation.watched = false;
            simulation.run(3700);
            simulation.watched = true;
            simulation.run(100);
            assertTrue(Math.abs(simulation.engine.getTime() - simulation.engine.getPictureTime()) < (SECOND / 10L));
        }
        assertEquals(60, simulation.media.submittedPackets);
    }

    /**
     * All of this happens before, during and after the recording. Afterwards, the picture on screen always has to be the one of the current position.
     */
    @Test
    void randomCommandsAlwaysLeadToTheRightPicture() {
        Random random = new Random(11L);
        int recorded = 0;
        for (int round = 0; round < 60; round++) {
            PlaybackSimulation simulation = this.create(20 + random.nextInt(60), 30.0D, (random.nextInt(3) == 0) ? 1.0D : 0.0D, new LoopMemory(1L << 20));
            simulation.workerSleeps = true;
            for (int i = random.nextInt(25); i > 0; i--) {
                switch (random.nextInt(13)) {
                    case 0, 1, 2, 3 -> simulation.engine.play();
                    case 4 -> simulation.engine.pause();
                    case 5 -> simulation.engine.seek(random.nextLong(3L * SECOND), true);
                    case 6 -> simulation.engine.seek(random.nextLong(3L * SECOND), false);
                    case 7 -> simulation.engine.setLoop(random.nextInt(4) > 0);
                    case 8 -> simulation.engine.setSpeed(0.25D + (random.nextDouble() * 1.75D));
                    case 9 -> simulation.engine.stepForward();
                    case 10 -> simulation.freeze(random.nextInt(2000));
                    case 11 -> {
                        simulation.rendersPerSecond = 0.0D;
                        simulation.run(random.nextInt(4000));
                        simulation.rendersPerSecond = 60.0D;
                    }
                    default -> {
                        simulation.watched = false;
                        simulation.run(2500);
                        simulation.watched = true;
                    }
                }
                simulation.run(random.nextInt(3) * random.nextInt(500));
            }
            simulation.engine.pause();
            simulation.run(500);
            if ((simulation.media.openDecoders == 0) && (simulation.loopMemory.getUsed() > 0L)) recorded++;
            // At the end of a loop, the first picture of the next one is fine too
            long time = simulation.engine.getTime();
            if (time == simulation.engine.length) continue;
            assertEquals(simulation.media.getFrameTime(simulation.media.getFrameAt(time)), simulation.getVisibleTime(), "Round " + round + " at " + time);
        }
        assertTrue(recorded > 10, recorded + " recordings");
    }

    @Test
    void picturesBeforeTheStartDontGetRecorded() {
        PlaybackSimulation simulation = new PlaybackSimulation(60, 30.0D, 30, 0, new LoopMemory(1L << 20));
        this.simulations.add(simulation);
        simulation.media.firstFrameTime = -200_000L;
        simulation.engine.setLoop(true);
        simulation.engine.play();
        simulation.run(6000);
        assertPlaysRecording(simulation);
        assertTrue(simulation.shown.stream().allMatch(picture -> picture.time() >= 0L));
    }

    /**
     * These videos got cut in the middle. Without a recording, the decoder must not use the end of a loop for the start of the next one.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void videosWithoutAKeyFrameAtTheirStartLookTheSameInEveryLoop(boolean recorded) {
        PlaybackSimulation simulation = new PlaybackSimulation(60, 30.0D, 30, 0, new LoopMemory(recorded ? (1L << 20) : 0L));
        this.simulations.add(simulation);
        simulation.media.firstKeyFrame = 20;
        simulation.engine.setLoop(true);
        simulation.engine.play();
        simulation.runUntil(() -> simulation.loops == 3, 8000);
        assertEquals(recorded ? 0 : 1, simulation.media.openDecoders);
        assertTrue(simulation.shown.stream().allMatch(picture -> picture.time() >= simulation.media.getFrameTime(20)));
        assertEquals(3 * 40, simulation.shown.size(), 3);
    }

    /**
     * At every moment of the first loops there can be something that has to get freed, see {@link #closeEverything()}.
     */
    @Test
    void canGetClosedAtAnyMoment() {
        Random random = new Random(7L);
        for (int i = 0; i < 300; i++) {
            PlaybackSimulation simulation = this.create(8, 30.0D, 0.0D, new LoopMemory(1L << 20));
            simulation.media.decodeNanos = random.nextLong(20_000_000L);
            simulation.engine.play();
            simulation.run(random.nextDouble(1000.0D));
        }
    }

}
