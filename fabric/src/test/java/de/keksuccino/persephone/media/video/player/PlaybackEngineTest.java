package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.TrackInfo;
import de.keksuccino.persephone.media.video.container.TrackType;
import de.keksuccino.persephone.media.video.decoder.Degradation;
import de.keksuccino.persephone.media.video.player.PlaybackSimulation.Shown;
import de.keksuccino.persephone.media.video.player.loop.LoopMemory;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Plays simulated videos on fake time and checks what can be seen and heard, see {@link PlaybackSimulation}.
 */
class PlaybackEngineTest {

    private static final long SECOND = 1_000_000L;
    private static final int SAMPLE_RATE = FakeMedia.SAMPLE_RATE;

    private final List<PlaybackSimulation> simulations = new ArrayList<>();

    @NotNull
    private PlaybackSimulation create(int frames, double framesPerSecond, int keyFrameInterval, double audioSeconds) {
        PlaybackSimulation simulation = new PlaybackSimulation(frames, framesPerSecond, keyFrameInterval, (int) (audioSeconds * SAMPLE_RATE));
        this.simulations.add(simulation);
        return simulation;
    }

    /**
     * Every test ends with closing its players, which has to free everything no matter what happened before.
     */
    @AfterEach
    void closeEverything() {
        for (PlaybackSimulation simulation : this.simulations) {
            simulation.engine.close();
            simulation.run(5);
            assertTrue(simulation.isFinished());
            assertTrue(simulation.sinkClosed);
            assertTrue(simulation.media.closed);
            assertFalse(simulation.audio.isCreated());
            assertEquals(0, simulation.media.openReaders);
            assertEquals(0, simulation.media.openDecoders);
            assertFalse(simulation.media.hasLeakedPictures());
            assertEquals(0L, simulation.loopMemory.getUsed());
            assertSame(VideoPlayerState.CLOSED, simulation.engine.getState());
        }
    }

    // -------- Audio tracks --------

    /**
     * How many milliseconds the sound at the moment is behind the clock.
     */
    private static double getAudioDelay(@NotNull PlaybackSimulation simulation) {
        long expected = ((simulation.engine.getTime() * SAMPLE_RATE) / SECOND) % 30_011L;
        long difference = Math.floorMod((expected - (Math.abs(simulation.audio.getCurrentSample()) - 1L)) + 15_000L, 30_011L) - 15_000L;
        return (difference * 1000.0D) / SAMPLE_RATE;
    }

    @Test
    void anotherAudioTrackJoinsInWithoutStoppingTheVideo() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.engine.play();
        simulation.run(3000);
        assertEquals(FakeMedia.AUDIO_TRACKS.get(0), simulation.engine.getAudioSelection());
        assertTrue(simulation.audio.getCurrentSample() > 0);
        int states = simulation.states.size();
        int pictures = simulation.shown.size();
        long time = simulation.engine.getTime();
        simulation.engine.selectAudio(FakeMedia.AUDIO_TRACKS.get(1));
        assertEquals(FakeMedia.AUDIO_TRACKS.get(1), simulation.engine.getAudioSelection());
        double wait = simulation.runUntil(() -> simulation.audio.getCurrentSample() < 0, 200.0D);
        // The old track stops at once and the new one needs a moment to start
        assertEquals(0.0D, getAudioDelay(simulation), 60.0D);
        simulation.run(3000.0D - wait);
        assertEquals(0.0D, getAudioDelay(simulation), 30.0D);
        assertEquals(3_000_000.0D, simulation.engine.getTime() - time, 60_000.0D);
        assertEquals(180.0D, simulation.shown.size() - pictures, 4.0D);
        for (int i = pictures + 1; i < simulation.shown.size(); i++) {
            assertTrue((simulation.shown.get(i).nanos() - simulation.shown.get(i - 1).nanos()) < 45_000_000L, "The picture stopped at " + simulation.shown.get(i));
        }
        assertEquals(states, simulation.states.size());
        assertEquals(2, simulation.media.openReaders);
    }

    @Test
    void theOldAudioTrackPlaysUntilTheNewOneIsThere() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.engine.play();
        simulation.run(1000);
        simulation.setWorkerBlocked(true);
        simulation.engine.selectAudio(FakeMedia.AUDIO_TRACKS.get(1));
        simulation.run(300);
        assertTrue(simulation.audio.getCurrentSample() > 0);
        simulation.setWorkerBlocked(false);
        simulation.runUntil(() -> simulation.audio.getCurrentSample() < 0, 200.0D);
        assertEquals(0.0D, getAudioDelay(simulation), 60.0D);
    }

    /**
     * The worker thread needs so long to fill the buffer of the new track that most of the sound in there is over already. It has to throw that away. Otherwise, the buffer stays full and the new
     * track never takes over.
     */
    @Test
    void anAudioTrackThatNeedsLongToGetReadyStillTakesOver() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.engine.play();
        simulation.run(1000);
        simulation.workPerStep = 1;
        simulation.engine.selectAudio(FakeMedia.AUDIO_TRACKS.get(1));
        simulation.run(0.25D);
        simulation.setWorkerBlocked(true);
        simulation.run(850);
        assertTrue(simulation.audio.getCurrentSample() > 0);
        simulation.setWorkerBlocked(false);
        simulation.runUntil(() -> simulation.audio.getCurrentSample() < 0, 500.0D);
        assertEquals(0.0D, getAudioDelay(simulation), 60.0D);
        assertEquals(VideoPlayerState.PLAYING, simulation.engine.getState());
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void audioTracksCanChangeWhileNothingPlays(boolean paused) {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        if (paused) {
            simulation.engine.play();
            simulation.run(2000);
            simulation.engine.pause();
        }
        simulation.run(500);
        long time = simulation.engine.getTime();
        simulation.engine.selectAudio(FakeMedia.AUDIO_TRACKS.get(1));
        simulation.run(500);
        assertEquals(time, simulation.engine.getTime());
        assertEquals(paused ? VideoPlayerState.PAUSED : VideoPlayerState.READY, simulation.engine.getState());
        int heard = simulation.audio.heardFrames;
        simulation.engine.play();
        simulation.run(1000);
        assertTrue(simulation.audio.heardFrames > (heard + (SAMPLE_RATE / 2)));
        for (int i = heard; i < simulation.audio.heardFrames; i++) assertTrue(simulation.audio.heard[i] <= 0, "The old track can still be heard");
        assertEquals(0.0D, getAudioDelay(simulation), 30.0D);
    }

    @Test
    void theAudioTrackCanGetChosenBeforeTheVideoIsLoaded() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.engine.selectAudio(FakeMedia.AUDIO_TRACKS.get(1));
        simulation.engine.play();
        simulation.run(1000);
        assertTrue(simulation.audio.getCurrentSample() < 0);
        assertThrows(IllegalArgumentException.class, () -> simulation.engine.selectAudio(new TrackInfo(9L, TrackType.AUDIO, "Test", null, null, Set.of(), null)));
        PlaybackSimulation other = this.create(600, 60.0D, 60, 10.0D);
        other.engine.selectAudio(new TrackInfo(9L, TrackType.AUDIO, "Test", null, null, Set.of(), null));
        other.engine.play();
        other.run(1000);
        assertEquals(FakeMedia.AUDIO_TRACKS.get(0), other.engine.getAudioSelection());
        assertTrue(other.audio.getCurrentSample() > 0);
    }

    @Test
    void theSoundCanGetTurnedOffAndOnWhileTheVideoPlays() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.engine.play();
        simulation.run(2000);
        int pictures = simulation.shown.size();
        simulation.engine.selectAudio(null);
        simulation.run(100);
        assertFalse(simulation.audio.isCreated());
        assertEquals(1, simulation.media.openReaders);
        simulation.run(1900);
        simulation.engine.selectAudio(FakeMedia.AUDIO_TRACKS.get(0));
        simulation.run(2000);
        assertEquals(0.0D, getAudioDelay(simulation), 30.0D);
        assertEquals(240.0D, simulation.shown.size() - pictures, 5.0D);
        assertEquals(6_000_000.0D, simulation.engine.getTime(), 200_000.0D);
    }

    @Test
    void aBrokenAudioTrackKeepsTheOldOne() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.engine.play();
        simulation.run(1000);
        simulation.engine.selectAudio(FakeMedia.AUDIO_TRACKS.get(2));
        simulation.run(1000);
        assertEquals(FakeMedia.AUDIO_TRACKS.get(0), simulation.engine.getAudioSelection());
        assertTrue(simulation.audio.getCurrentSample() > 0);
        assertSame(Problem.BROKEN_DATA, simulation.engine.getAudioProblem().getProblem());
        simulation.engine.selectAudio(FakeMedia.AUDIO_TRACKS.get(1));
        assertNull(simulation.engine.getAudioProblem());
    }

    /**
     * In web videos, the real codec of the sound can turn out late.
     */
    @Test
    void audioThatTurnsOutToBeUnsupportedDoesNotStopTheVideo() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.media.audioProblem = new VideoFormatException(Problem.AUDIO_CODEC, "MP2");
        simulation.engine.play();
        simulation.run(1000);
        assertEquals(VideoPlayerState.PLAYING, simulation.engine.getState());
        assertEquals(60.0D, simulation.shown.size(), 5.0D);
        assertNull(simulation.engine.getAudioSelection());
        assertSame(simulation.media.audioProblem, simulation.engine.getAudioProblem());

        // The one that plays goes on if only the next one has a problem
        simulation.media.audioProblem = null;
        simulation.engine.selectAudio(FakeMedia.AUDIO_TRACKS.get(0));
        simulation.run(1000);
        simulation.media.audioProblem = new VideoFormatException(Problem.AUDIO_CODEC, "MP2");
        simulation.engine.selectAudio(FakeMedia.AUDIO_TRACKS.get(1));
        simulation.run(1000);
        assertEquals(FakeMedia.AUDIO_TRACKS.get(0), simulation.engine.getAudioSelection());
        assertTrue(simulation.audio.getCurrentSample() > 0);
        assertSame(simulation.media.audioProblem, simulation.engine.getAudioProblem());
    }

    @Test
    void audioTracksChangeAtTheEndOfALoop() {
        PlaybackSimulation simulation = this.create(120, 60.0D, 60, 2.0D);
        simulation.engine.setLoop(true);
        simulation.engine.play();
        for (int i = 0; i < 12; i++) {
            simulation.run(1890);
            simulation.engine.selectAudio(FakeMedia.AUDIO_TRACKS.get((i + 1) % 2));
            simulation.run(250);
            assertEquals(((i % 2) == 0) ? -1 : 1, Integer.signum(simulation.audio.getCurrentSample()));
            assertEquals(VideoPlayerState.PLAYING, simulation.engine.getState());
        }
        assertEquals(12, simulation.loops);
        // The one of the current audio track. The pictures come from the recorded loop
        assertEquals(1, simulation.media.openReaders);
    }

    /**
     * The length doesn't change anymore once it's known. Here, it's the one of the pictures, because there was no sound at first. The sound that somebody turns on later is much longer, and the rest of it must not play
     * over the start of the next loop.
     */
    @Test
    void soundThatIsLongerThanTheLoopEndsWithIt() {
        PlaybackSimulation simulation = this.create(180, 60.0D, 60, 8.0D);
        simulation.engine.setLoop(true);
        simulation.engine.selectAudio(null);
        simulation.engine.play();
        simulation.run(4000);
        long length = simulation.engine.length;
        assertEquals(3_000_000.0D, length, 1.0D);
        simulation.engine.selectAudio(FakeMedia.AUDIO_TRACKS.get(0));
        simulation.run(500);
        for (int i = 0; i < 90; i++) {
            simulation.run(100);
            // Right at the border, the sound is still the one of the end
            if (simulation.engine.getTime() > 60_000L) assertEquals(0.0D, getAudioDelay(simulation), 30.0D, "At " + simulation.engine.getTime());
        }
        assertEquals(4, simulation.loops);
        // Without the loop, the video ends at its length too
        simulation.engine.setLoop(false);
        simulation.run(3000);
        assertEquals(VideoPlayerState.ENDED, simulation.engine.getState());
        assertEquals(length, simulation.engine.getTime());
    }

    // -------- Smoothness and sync --------

    @ParameterizedTest(name = "{0} FPS video at {1} FPS, audio: {2}")
    @CsvSource({"60, 60, true", "60, 60, false", "59.94, 60, true", "60, 59.94, true", "30, 60, true", "24, 60, true", "25, 144, true", "60, 144, true", "60, 500, true", "60, 20, true", "24, 20, true", "60, 75, false", "120, 60, true"})
    void everyPictureStaysOnScreenForTheRightNumberOfFrames(double videoFps, double gameFps, boolean audio) {
        PlaybackSimulation simulation = this.create((int) (videoFps * 22.0D), videoFps, 60, audio ? 22.0D : 0.0D);
        simulation.rendersPerSecond = gameFps;
        simulation.engine.play();
        // The first second is for getting in sync with the sound
        simulation.run(1500);
        int first = simulation.shown.size();
        simulation.run(20_000);
        List<Shown> shown = simulation.shown.subList(first, simulation.shown.size());
        int skipped = 0;
        for (int i = 1; i < shown.size(); i++) {
            int renders = shown.get(i).render() - shown.get(i - 1).render();
            long frames = Math.round(((shown.get(i).time() - shown.get(i - 1).time()) * videoFps) / SECOND);
            double expected = (frames * gameFps) / videoFps;
            assertTrue((renders >= Math.floor(expected - 0.01D)) && (renders <= Math.ceil(expected + 0.01D)), renders + " rendered frames instead of " + expected);
            skipped += (int) (frames - 1);
        }
        assertEquals(Math.max(0.0D, videoFps - gameFps) * 20.0D, skipped, 2.0D);
    }

    @Test
    void picturesFitToTheSound() {
        PlaybackSimulation simulation = this.create(180, 60.0D, 60, 3.0D);
        simulation.engine.setLoop(true);
        simulation.engine.play();
        simulation.run(10_000);
        for (Shown shown : simulation.shown) {
            if (shown.sample() == 0) continue;
            // The samples only tell the time within a loop of 30011
            long heardFrame = shown.sample() - 1;
            long expectedFrame = (shown.position() * SAMPLE_RATE) / SECOND;
            long difference = Math.floorMod((heardFrame - (expectedFrame % 30_011L)) + 15_000L, 30_011L) - 15_000L;
            // The fake sound card reports its position up to 21 ms too low. The end of a loop is no multiple of the sample pattern
            if ((shown.position() < (100_000L)) || (shown.position() > 2_900_000L)) continue;
            assertTrue(Math.abs(difference) < (SAMPLE_RATE / 30), "Sound and clock differ by " + ((difference * 1000L) / SAMPLE_RATE) + " ms at " + shown);
            assertTrue(Math.abs(shown.position() - shown.time()) < 25_000L, shown.toString());
        }
        assertEquals(3, simulation.loops);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 3})
    void thePictureTimeIsTheOneOfThePictureOnScreen(int uploadInterval) {
        PlaybackSimulation simulation = this.create(60, 30.0D, 30, 2.0D);
        simulation.uploadInterval = uploadInterval;
        simulation.engine.setLoop(true);
        assertEquals(-1L, simulation.engine.getPictureTime());
        simulation.engine.play();
        // Goes over the end of several loops, and goes back to the first one with a seek while a picture of a later loop is on screen
        for (int i = 0; i < 1400; i++) {
            if (i == 1000) simulation.engine.seek(700_000L, true);
            simulation.run(5);
            assertEquals(simulation.getVisibleTime(), simulation.engine.getPictureTime(), "after " + (i * 5) + " ms");
        }
        assertEquals(3, simulation.loops);
    }

    @Test
    void startsRightAwayWhenEverythingIsReady() {
        PlaybackSimulation simulation = this.create(120, 30.0D, 30, 4.0D);
        simulation.run(100);
        for (int i = 0; i < 3; i++) {
            simulation.states.clear();
            simulation.engine.play();
            simulation.run(200);
            assertEquals(List.of(VideoPlayerState.PLAYING), simulation.states);
            assertEquals(170_000L, simulation.engine.getTime(), 20_000.0D);
            simulation.engine.stop();
            simulation.run(100);
        }
    }

    @Test
    void theStartDoesNotStutterWhenTheWorkerIsBusy() {
        // The only picture is there before there is much sound
        PlaybackSimulation simulation = this.create(1, 30.0D, 30, 4.0D);
        simulation.media.decodeNanos = 0L;
        simulation.workPerStep = 1;
        simulation.engine.play();
        // There is just enough sound to start, and the audio output takes nearly all of it
        simulation.runUntil(simulation.audio::isPlaying, 1000);
        assertTrue(simulation.engine.audioBuffer.getSize() < (SAMPLE_RATE / 20));
        simulation.setWorkerBlocked(true);
        simulation.run(80);
        assertTrue(simulation.audio.isPlaying());
        simulation.setWorkerBlocked(false);
        simulation.run(500);
        assertEquals(simulation.states.indexOf(VideoPlayerState.PLAYING), simulation.states.size() - 1);
        assertHeardWithoutGap(simulation, 0L, 0);
    }

    @Test
    void speedChangesPicturesAndSound() {
        for (double speed : new double[]{0.25D, 2.0D}) {
            PlaybackSimulation simulation = this.create(1200, 60.0D, 60, 20.0D);
            simulation.engine.play();
            simulation.run(1000);
            simulation.engine.setSpeed(speed);
            long start = simulation.engine.getTime();
            int heard = simulation.audio.heardFrames;
            simulation.run(4000);
            assertEquals(4.0D * speed * SECOND, simulation.engine.getTime() - start, 40_000.0D);
            assertEquals(4.0D * speed * SAMPLE_RATE, simulation.audio.heardFrames - heard, 2000.0D);
            assertHeardWithoutGap(simulation, 0L, 0);
        }
    }

    @ParameterizedTest(name = "speed: {0}")
    @ValueSource(doubles = {0.25D, 0.6D, 1.3D, 2.0D})
    void soundWithItsNormalPitchFitsToTheClock(double speed) {
        PlaybackSimulation simulation = this.create(1200, 60.0D, 60, 20.0D);
        simulation.engine.setPreservingPitch(true);
        simulation.engine.play();
        simulation.run(1000);
        // Nothing has to change as long as the speed is normal
        assertHeardWithoutGap(simulation, 0L, 0);
        simulation.engine.setSpeed(speed);
        long start = simulation.engine.getTime();
        for (int i = 0; i < 40; i++) {
            simulation.run(100);
            assertEquals((i + 1) * 0.1D * speed * SECOND, simulation.engine.getTime() - start, 40_000.0D);
            assertStretchedSoundFitsToClock(simulation, speed);
            // Also right after the change, although the output had enough sound with the old speed
            assertEquals(1.0D, simulation.audio.getSpeed(), "The output changes the pitch");
        }
        int heard = simulation.audio.heardFrames;
        simulation.run(2000);
        assertEquals(2.0D * SAMPLE_RATE, simulation.audio.heardFrames - heard, SAMPLE_RATE / 100.0D);
        assertEquals(simulation.states.indexOf(VideoPlayerState.PLAYING), simulation.states.size() - 1);
    }

    /**
     * Like somebody who drags a slider: there is no time for replacing the sound after every change.
     */
    @Test
    void manySpeedChangesNeverStopTheSound() {
        PlaybackSimulation simulation = this.create(1800, 60.0D, 60, 30.0D);
        simulation.engine.setPreservingPitch(true);
        simulation.engine.play();
        simulation.run(1000);
        double expected = simulation.engine.getTime();
        for (int i = 0; i < 300; i++) {
            double speed = 1.125D + (0.875D * Math.sin(i / 20.0D));
            simulation.engine.setSpeed(speed);
            simulation.run(16);
            expected += speed * 16_000.0D;
            assertTrue(simulation.audio.isPlaying());
            assertEquals(expected, simulation.engine.getTime(), 60_000.0D);
            assertStretchedSoundFitsToClock(simulation, speed);
        }
        simulation.run(300);
        assertEquals(1.0D, simulation.audio.getSpeed());
        assertEquals(simulation.states.indexOf(VideoPlayerState.PLAYING), simulation.states.size() - 1);
    }

    @Test
    void theNormalPitchCanGetTurnedOnAndOffWhileTheVideoPlays() {
        PlaybackSimulation simulation = this.create(1200, 60.0D, 60, 20.0D);
        simulation.engine.setSpeed(1.5D);
        simulation.engine.play();
        simulation.run(1000);
        assertEquals(1.5D, simulation.audio.getSpeed());
        long start = simulation.engine.getTime();
        for (int i = 1; i <= 6; i++) {
            boolean preserving = (i % 2) == 1;
            simulation.engine.setPreservingPitch(preserving);
            simulation.run(1000);
            assertEquals(preserving ? 1.0D : 1.5D, simulation.audio.getSpeed());
            assertEquals(i * 1.5D * SECOND, simulation.engine.getTime() - start, 40_000.0D);
            assertStretchedSoundFitsToClock(simulation, 1.5D);
        }
    }

    @Test
    void theSpeedCanChangeWhileThePauseKeepsTheSound() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.engine.setPreservingPitch(true);
        simulation.engine.play();
        simulation.run(1000);
        simulation.engine.pause();
        simulation.run(100);
        simulation.engine.setSpeed(0.5D);
        simulation.run(500);
        long start = simulation.engine.getTime();
        simulation.engine.play();
        simulation.run(1000);
        assertEquals(0.5D * SECOND, simulation.engine.getTime() - start, 40_000.0D);
        assertEquals(1.0D, simulation.audio.getSpeed());
        assertStretchedSoundFitsToClock(simulation, 0.5D);
    }

    /**
     * The sound of a loop and the one of the next loop are one stream, so the stretched sound must not have a gap between them either.
     */
    @Test
    void loopsAndEndsWorkWithTheNormalPitch() {
        PlaybackSimulation simulation = this.create(60, 30.0D, 30, 2.0D);
        simulation.engine.setPreservingPitch(true);
        simulation.engine.setSpeed(2.0D);
        simulation.engine.setLoop(true);
        simulation.engine.play();
        simulation.run(4500);
        assertEquals(4, simulation.loops);
        for (int i = 0; i < simulation.audio.heardFrames; i++) assertTrue(simulation.audio.heard[i] != 0, "Silence at sample " + i);
        simulation.engine.setLoop(false);
        simulation.run(2500);
        assertSame(VideoPlayerState.ENDED, simulation.engine.getState());
        // All loops, without a rest that is missing. It takes a moment until the output stops
        assertEquals((simulation.loops + 1) * SAMPLE_RATE, simulation.audio.heardFrames, SAMPLE_RATE / 50.0D);
        simulation.engine.play();
        simulation.run(500);
        assertStretchedSoundFitsToClock(simulation, 2.0D);
    }

    // -------- Pictures in advance --------

    /**
     * What a decoder does in a game that just started: the first pictures take very long, and then it's just fast enough.
     */
    @ParameterizedTest(name = "audio: {0}")
    @ValueSource(booleans = {true, false})
    void noPictureIsLateWhenTheDecoderIsOnlySlowAtFirst(boolean audio) {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, audio ? 10.0D : 0.0D);
        simulation.media.decodeNanos = 70_000_000L;
        simulation.engine.play();
        simulation.runUntil(() -> !simulation.shown.isEmpty(), 200);
        // The first picture is on screen, but nothing else happens yet
        simulation.run(400);
        assertSame(VideoPlayerState.BUFFERING, simulation.engine.getState());
        assertTrue(simulation.engine.isPlayRequested());
        assertEquals(1, simulation.shown.size());
        assertEquals(0L, simulation.engine.getTime());
        assertEquals(0, simulation.audio.heardFrames);
        double waited = simulation.runUntil(() -> simulation.engine.getState() == VideoPlayerState.PLAYING, 1000);
        // As soon as the queue is full, long before the limit
        assertTrue(waited < 500.0D, "Waited " + waited + " ms longer");
        simulation.media.decodeNanos = 12_500_000L;
        simulation.run(3000);
        assertEquals(3L * SECOND, simulation.engine.getTime(), 60_000.0D);
        assertEquals(simulation.states.indexOf(VideoPlayerState.PLAYING), simulation.states.size() - 1);
        for (Shown shown : simulation.shown) assertTrue((shown.position() - shown.time()) < 25_000L, "Too late: " + shown);
        long missing = Math.round((simulation.getVisibleTime() * 60.0D) / SECOND) + 1L - simulation.shown.size();
        // The clock gets in sync with the sound at first, which can leave out a picture
        assertTrue(missing <= (audio ? 1L : 0L), missing + " pictures are missing");
        if (audio) assertHeardWithoutGap(simulation, 0L, 0);
    }

    @ParameterizedTest(name = "audio: {0}")
    @ValueSource(booleans = {true, false})
    void theWaitForPicturesHasALimit(boolean audio) {
        PlaybackSimulation simulation = this.create(300, 30.0D, 30, audio ? 10.0D : 0.0D);
        simulation.media.decodeNanos = 200_000_000L;
        simulation.engine.play();
        simulation.runUntil(() -> !simulation.shown.isEmpty(), 300);
        // Also when the worker thread doesn't get to do anything anymore, like while a web video gets downloaded
        simulation.run(300);
        simulation.setWorkerBlocked(true);
        double waited = 300.0D + simulation.runUntil(() -> simulation.engine.getState() == VideoPlayerState.PLAYING, 2000);
        assertEquals(PlaybackEngine.MAX_FIRST_PREPARATION_NANOS / 1_000_000.0D, waited, 20.0D);
        simulation.run(200);
        assertEquals(200_000L, simulation.engine.getTime(), 60_000.0D);
        simulation.setWorkerBlocked(false);
        simulation.run(100);

        // Seeking waits too, but not as long
        simulation.media.decodeNanos = 60_000_000L;
        simulation.engine.seek(5L * SECOND, true);
        simulation.shown.clear();
        simulation.runUntil(() -> !simulation.shown.isEmpty(), 1000);
        assertSame(VideoPlayerState.BUFFERING, simulation.engine.getState());
        waited = simulation.runUntil(() -> simulation.engine.getState() == VideoPlayerState.PLAYING, 1000);
        assertEquals(PlaybackEngine.MAX_PREPARATION_NANOS / 1_000_000.0D, waited, 20.0D);
        assertEquals(5L * SECOND, simulation.engine.getTime(), 30_000.0D);
    }

    @ParameterizedTest(name = "{0} pictures, audio: {1}, loop: {2}")
    @CsvSource({"1, false, false", "1, true, true", "5, false, true", "5, true, false", "11, false, false"})
    void videosWithFewerPicturesThanTheQueueDoNotWaitForMore(int pictures, boolean audio, boolean loop) {
        PlaybackSimulation simulation = this.create(pictures, 10.0D, 10, audio ? (pictures / 10.0D) : 0.0D);
        simulation.media.decodeNanos = 10_000_000L;
        simulation.engine.setLoop(loop);
        simulation.engine.play();
        // Decoding all of them takes less than 110 ms, or a few more for the next loops
        simulation.runUntil(() -> simulation.engine.getState() == VideoPlayerState.PLAYING, 200);
        simulation.run(pictures * 250.0D);
        if (loop) {
            assertTrue(simulation.loops >= 1);
            assertSame(VideoPlayerState.PLAYING, simulation.engine.getState());
        } else {
            assertEquals(1, simulation.ends);
            assertEquals(simulation.media.getFrameTime(pictures - 1), simulation.getVisibleTime());
        }
    }

    @Test
    void nothingWaitsWhenThePicturesAreThereAlready() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.engine.play();
        simulation.run(1000);
        // From now on, every picture that would have to get decoded first would take too long
        for (int i = 0; i < 3; i++) {
            simulation.engine.pause();
            simulation.run(300);
            simulation.media.decodeNanos = 100_000_000L;
            simulation.states.clear();
            long time = simulation.engine.getTime();
            simulation.engine.play();
            simulation.run(100);
            assertEquals(List.of(VideoPlayerState.PLAYING), simulation.states);
            assertTrue(simulation.engine.getTime() > (time + 40_000L));
            simulation.media.decodeNanos = 2_000_000L;
            simulation.run(500);
        }
    }

    @Test
    void nothingWaitsWhenNobodyWatches() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.engine.play();
        simulation.run(500);
        simulation.watched = false;
        simulation.run(2500);
        simulation.media.decodeNanos = 40_000_000L;
        simulation.engine.seek(5L * SECOND, true);
        // Only the first picture gets decoded
        double waited = simulation.runUntil(() -> simulation.engine.getState() == VideoPlayerState.PLAYING, 1000);
        assertTrue(waited < 100.0D, "Waited " + waited + " ms");
        // Somebody looks at it again, which must not stop the sound
        int heard = simulation.audio.heardFrames;
        simulation.watched = true;
        simulation.states.clear();
        simulation.run(1000);
        assertTrue(simulation.states.isEmpty(), simulation.states.toString());
        assertEquals(SAMPLE_RATE, simulation.audio.heardFrames - heard, SAMPLE_RATE / 10.0D);
    }

    @ParameterizedTest(name = "audio: {0}")
    @ValueSource(booleans = {true, false})
    void webVideosNeverGetStuckWithTooFewPictures(boolean audio) {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, audio ? 10.0D : 0.0D);
        // Never enough to fill the queue in time
        for (int loaded = 9; loaded < 200; loaded += 9) {
            simulation.media.loadedFrames = loaded;
            simulation.engine.play();
            simulation.run(400);
        }
        assertTrue(simulation.engine.getTime() > (2L * SECOND), "Only at " + simulation.engine.getTime());
        simulation.media.loadedFrames = Integer.MAX_VALUE;
        simulation.run(1000);
        assertSame(VideoPlayerState.PLAYING, simulation.engine.getState());
        for (int i = 1; i < simulation.shown.size(); i++) assertTrue((simulation.shown.get(i).time() - simulation.shown.get(i - 1).time()) < 60_000L);
        if (audio) assertHeardWithoutGap(simulation, 0L, 0);
    }

    // -------- Loops and the end --------

    @ParameterizedTest(name = "{0} seconds of audio")
    // The same length, a bit shorter or longer, without audio, and much shorter or longer
    @ValueSource(doubles = {2.0D, 1.97D, 2.04D, 0.0D, 1.0D, 2.5D})
    void loopsHaveNoGap(double audioSeconds) {
        PlaybackSimulation simulation = this.create(120, 60.0D, 60, audioSeconds);
        simulation.engine.setLoop(true);
        simulation.engine.play();
        double length = (audioSeconds == 0.0D) ? 2.0D : ((Math.abs(audioSeconds - 2.0D) < 0.1D) ? Math.min(audioSeconds, 2.0D) : Math.max(audioSeconds, 2.0D));
        simulation.run(length * 4500.0D);
        assertEquals(4, simulation.loops);
        assertEquals(4, simulation.engine.getCompletedCycles());
        assertEquals(length * SECOND, simulation.engine.getDuration(), 1.0D);
        assertEquals(0, simulation.ends);
        assertSame(VideoPlayerState.PLAYING, simulation.states.get(simulation.states.size() - 1));
        assertEquals(simulation.states.indexOf(VideoPlayerState.PLAYING), simulation.states.size() - 1);
        int jumps = 0;
        for (int i = 1; i < simulation.shown.size(); i++) {
            long difference = simulation.shown.get(i).time() - simulation.shown.get(i - 1).time();
            if (difference < 0L) jumps++;
            else assertTrue(difference < 40_000L);
            // The last picture stays a bit longer if the audio is longer than the video
            double pause = (simulation.shown.get(i).nanos() - simulation.shown.get(i - 1).nanos()) / 1_000_000.0D;
            if (i > 10) assertTrue(pause < (60.0D + Math.max(0.0D, (length - 2.0D) * 1000.0D)), "A picture stayed for " + pause + " ms");
        }
        assertEquals(4, jumps);
        if (audioSeconds == 0.0D) return;
        int loopFrames = (int) Math.round(length * SAMPLE_RATE);
        for (int i = 0; i < simulation.audio.heardFrames; i++) {
            int position = i % loopFrames;
            assertEquals((position < (audioSeconds * SAMPLE_RATE)) ? FakeMedia.getSample(position) : 0, simulation.audio.heard[i], "Sample " + i);
        }
    }

    @ParameterizedTest(name = "audio: {0}")
    @ValueSource(booleans = {true, false})
    void picturesBeforeTheStartNeverGetShown(boolean audio) {
        PlaybackSimulation simulation = this.create(60, 25.0D, 60, audio ? 2.0D : 0.0D);
        // The first 10 pictures are only there because the others need them
        simulation.media.firstFrameTime = -400_000L;
        simulation.engine.setLoop(true);
        simulation.engine.play();
        simulation.run(6500);
        assertEquals(3, simulation.loops);
        for (int i = 0; i < 150; i++) assertEquals((i % 50) * 40_000L, simulation.shown.get(i).time());
        simulation.engine.seek(100_000L, false);
        simulation.run(300);
        assertEquals(simulation.engine.getTime(), simulation.getVisibleTime(), 60_000.0D);
    }

    @Test
    void endsAndPlaysAgain() {
        PlaybackSimulation simulation = this.create(60, 60.0D, 30, 1.0D);
        simulation.engine.play();
        simulation.run(1500);
        assertSame(VideoPlayerState.ENDED, simulation.engine.getState());
        assertEquals(1, simulation.ends);
        assertEquals(1, simulation.engine.getCompletedCycles());
        assertEquals(simulation.engine.getDuration(), simulation.engine.getTime());
        assertEquals(simulation.media.getFrameTime(59), simulation.getVisibleTime());
        assertEquals(SAMPLE_RATE, simulation.audio.heardFrames);

        simulation.engine.play();
        assertEquals(0L, simulation.engine.getTime());
        simulation.run(1500);
        assertEquals(2, simulation.ends);
        assertEquals(2, simulation.engine.getCompletedCycles());

        simulation.engine.stop();
        simulation.run(50);
        assertSame(VideoPlayerState.READY, simulation.engine.getState());
        assertEquals(0, simulation.engine.getCompletedCycles());
        assertEquals(0L, simulation.getVisibleTime());
    }

    @Test
    void turningTheLoopOffStopsAtTheEndEvenIfTheNextLoopIsPrepared() {
        PlaybackSimulation simulation = this.create(60, 60.0D, 30, 1.0D);
        simulation.engine.setLoop(true);
        simulation.engine.play();
        simulation.runUntil(() -> simulation.engine.getTime() > 950_000L, 2000);
        simulation.engine.setLoop(false);
        simulation.run(500);
        assertSame(VideoPlayerState.ENDED, simulation.engine.getState());
        assertEquals(simulation.media.getFrameTime(59), simulation.getVisibleTime());
        // Turning it on again must not show the prepared start of the next loop
        simulation.engine.setLoop(true);
        simulation.run(100);
        assertEquals(simulation.media.getFrameTime(59), simulation.getVisibleTime());
    }

    @Test
    void turningTheLoopOnWorksUntilTheEnd() {
        PlaybackSimulation simulation = this.create(180, 60.0D, 60, 1.0D);
        simulation.engine.play();
        simulation.run(2000);
        long time = simulation.engine.getTime();
        // The sound is over already, but the pictures aren't
        simulation.engine.setLoop(true);
        simulation.run(500);
        assertEquals(time + 500_000L, simulation.engine.getTime(), 30_000.0D);
        simulation.run(1000);
        assertEquals(1, simulation.loops);
        assertSoundFitsToClock(simulation);
    }

    // -------- Controls --------

    @Test
    void pauseKeepsTheExactPosition() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.engine.play();
        for (int i = 0; i < 5; i++) {
            simulation.run(700);
            simulation.engine.togglePause();
            assertSame(VideoPlayerState.PAUSED, simulation.engine.getState());
            long time = simulation.engine.getTime();
            simulation.run(600);
            assertEquals(time, simulation.engine.getTime());
            assertFalse(simulation.audio.isPlaying());
            int work = simulation.work;
            int shown = simulation.shown.size();
            simulation.run(1000);
            assertEquals(work, simulation.work);
            assertEquals(shown, simulation.shown.size());
            simulation.engine.togglePause();
        }
        simulation.run(500);
        assertHeardWithoutGap(simulation, 0L, 0);
        assertEquals(4_000_000L, simulation.engine.getTime(), 200_000.0D);
    }

    @ParameterizedTest(name = "playing: {0}, to {1}")
    @CsvSource({"false, 3456789", "true, 3456789", "false, 0", "true, 9990000", "false, 99000000", "true, 2000000", "false, 1983333"})
    void exactSeekShowsAndPlaysExactlyThatTime(boolean playing, long target) {
        PlaybackSimulation simulation = this.create(600, 60.0D, 120, 10.0D);
        if (playing) simulation.engine.play();
        simulation.run(1000);
        simulation.engine.seek(target, true);
        assertEquals(target, simulation.engine.getTime());
        simulation.shown.clear();
        simulation.runUntil(() -> !simulation.shown.isEmpty(), 1000);
        long clamped = Math.min(target, 10L * SECOND);
        assertEquals(simulation.media.getFrameTime(simulation.media.getFrameAt(clamped)), simulation.getVisibleTime());
        assertSame(playing ? VideoPlayerState.BUFFERING : VideoPlayerState.PAUSED, playing ? simulation.states.get(simulation.states.lastIndexOf(VideoPlayerState.BUFFERING)) : simulation.engine.getState());
        if (!playing) simulation.engine.play();
        int heard = simulation.audio.heardFrames;
        simulation.run(300);
        if (clamped < (9L * SECOND)) assertHeardWithoutGap(simulation, clamped, heard);
    }

    @ParameterizedTest(name = "audio: {0}, playing: {1}, to {2}")
    @CsvSource({"true, true, 2000000", "true, true, 1999990", "true, false, 2000000", "true, true, 9000000", "false, true, 2000000"})
    void videosAlsoEndAfterASeekToTheirEnd(boolean audio, boolean playing, long target) {
        PlaybackSimulation simulation = this.create(60, 30.0D, 30, audio ? 2.0D : 0.0D);
        if (playing) simulation.engine.play();
        simulation.run(500);
        simulation.engine.seek(target, true);
        simulation.run(300);
        if (!playing) {
            assertSame(VideoPlayerState.PAUSED, simulation.engine.getState());
            simulation.engine.play();
            simulation.run(300);
        }
        assertSame(VideoPlayerState.ENDED, simulation.engine.getState());
        assertEquals(1, simulation.ends);
        assertEquals(simulation.media.getFrameTime(59), simulation.getVisibleTime());
    }

    @Test
    void seeksReachTheRealEndWhenTheHeaderIsWrong() {
        PlaybackSimulation simulation = this.create(300, 30.0D, 30, 10.0D);
        simulation.media.headerDuration = 5L * SECOND;
        simulation.engine.play();
        simulation.run(11_000);
        assertEquals(10L * SECOND, simulation.engine.getDuration());
        simulation.engine.seek(8L * SECOND, true);
        simulation.run(200);
        assertEquals(8L * SECOND, simulation.engine.getTime());
        assertEquals(8L * SECOND, simulation.getVisibleTime());
    }

    @ParameterizedTest(name = "audio: {0} s, header: {1} s")
    @CsvSource({"0, 0", "2, 0", "5, 0", "2, 90", "5, 90"})
    void seeksBehindAnUnknownEndGoToTheEnd(double audioSeconds, long headerSeconds) {
        PlaybackSimulation simulation = this.create(60, 30.0D, 30, audioSeconds);
        simulation.media.headerDuration = headerSeconds * SECOND;
        simulation.engine.setLoop(true);
        simulation.engine.play();
        simulation.run(300);
        simulation.engine.seek(80L * SECOND, true);
        simulation.run(1);
        int heard = simulation.audio.heardFrames;
        simulation.runUntil(() -> simulation.loops > 0, 1000);
        assertEquals(1, simulation.engine.getCompletedCycles());
        assertEquals(Math.max(2.0D, audioSeconds) * SECOND, simulation.engine.getDuration(), 1.0D);
        simulation.run(1500);
        assertEquals(1_500_000L, simulation.engine.getTime(), 100_000.0D);
        assertEquals(simulation.engine.getTime(), simulation.getVisibleTime(), 40_000.0D);
        if (audioSeconds > 0.0D) assertHeardWithoutGap(simulation, 0L, heard);
    }

    @Test
    void fastSeekShowsKeyFramesWhileDragging() {
        PlaybackSimulation simulation = this.create(6000, 60.0D, 120, 100.0D);
        simulation.media.decodeNanos = 30_000_000L;
        simulation.run(100);
        simulation.shown.clear();
        // More seeks than the decoder can handle
        for (int i = 0; i < 200; i++) {
            simulation.engine.seek(i * 400_000L, false);
            simulation.run(8);
        }
        assertTrue(simulation.shown.size() > 25, "Only " + simulation.shown.size() + " pictures");
        for (Shown shown : simulation.shown) assertEquals(0L, shown.time() % (2L * SECOND));
        simulation.run(200);
        // Time 79.6 s belongs to the key frame at 78 s
        assertEquals(78L * SECOND, simulation.getVisibleTime());
        assertEquals(78L * SECOND, simulation.engine.getTime());
    }

    @Test
    void fastSeeksRightAfterExactOnesNeverGetStuck() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.media.decodeNanos = 30_000_000L;
        simulation.run(500);
        simulation.engine.seek(3_500_000L, false);
        simulation.run(5);
        // The picture of the first seek isn't there yet, and it never gets shown because of the second one
        simulation.engine.seek(5_500_000L, true);
        simulation.engine.seek(7_500_000L, false);
        simulation.run(500);
        assertEquals(7L * SECOND, simulation.engine.getTime());
        assertEquals(7L * SECOND, simulation.getVisibleTime());
    }

    @Test
    void fastSeeksToABrokenKeyFrameNeverGetStuck() {
        PlaybackSimulation simulation = this.create(120, 60.0D, 60, 2.0D);
        simulation.media.brokenFrames.add(60);
        simulation.engine.play();
        simulation.run(300);
        simulation.engine.seek(1_500_000L, false);
        simulation.run(500);
        assertSame(VideoPlayerState.PLAYING, simulation.engine.getState());
        assertEquals(1_450_000L, simulation.engine.getTime(), 100_000.0D);
        simulation.run(1000);
        assertSame(VideoPlayerState.ENDED, simulation.engine.getState());
    }

    @Test
    void onlyTheLastOfManyExactSeeksCounts() {
        PlaybackSimulation simulation = this.create(6000, 60.0D, 600, 100.0D);
        simulation.engine.play();
        simulation.run(500);
        simulation.shown.clear();
        for (int i = 1; i <= 50; i++) {
            simulation.engine.seek(i * SECOND, true);
            simulation.run(3);
        }
        simulation.runUntil(() -> !simulation.shown.isEmpty(), 3000);
        assertEquals(50L * SECOND, simulation.shown.get(0).time());
        simulation.engine.seekBy(-5L * SECOND);
        simulation.engine.seekBy(-5L * SECOND);
        simulation.engine.pause();
        simulation.run(2500);
        assertEquals(40L * SECOND, simulation.getVisibleTime(), 100_000.0D);
    }

    @Test
    void commandsWhileLoadingWork() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.media.loadedFrames = 0;
        simulation.engine.play();
        simulation.engine.pause();
        simulation.engine.seek(3L * SECOND, true);
        simulation.engine.setSpeed(2.0D);
        simulation.engine.play();
        simulation.run(300);
        assertSame(VideoPlayerState.LOADING, simulation.engine.getState());
        assertTrue(simulation.shown.isEmpty());
        simulation.media.loadedFrames = Integer.MAX_VALUE;
        simulation.run(1000);
        assertEquals(3L * SECOND, simulation.shown.get(0).time());
        assertSame(VideoPlayerState.PLAYING, simulation.engine.getState());
        assertEquals(4_900_000L, simulation.engine.getTime(), 100_000.0D);
        assertHeardWithoutGap(simulation, 3L * SECOND, 0);
    }

    @Test
    void stepsMoveOnePictureForward() {
        PlaybackSimulation simulation = this.create(120, 30.0D, 30, 4.0D);
        simulation.run(100);
        for (int i = 1; i <= 25; i++) {
            simulation.engine.stepForward();
            simulation.run(40);
            assertEquals(simulation.media.getFrameTime(i), simulation.getVisibleTime());
            assertEquals(simulation.media.getFrameTime(i), simulation.engine.getTime());
        }
        assertSame(VideoPlayerState.PAUSED, simulation.engine.getState());
        // The sound has to go on at the new position
        simulation.engine.play();
        simulation.run(500);
        assertHeardWithoutGap(simulation, simulation.media.getFrameTime(25), 0);
        simulation.engine.pause();
        simulation.run(50);
        for (int i = 0; i < 3; i++) simulation.engine.stepForward();
        simulation.run(50);
        int heard = simulation.audio.heardFrames;
        simulation.engine.play();
        long position = simulation.engine.getTime();
        simulation.run(300);
        assertHeardWithoutGap(simulation, position, heard);
        // Stops the playback too, and there is nothing after the last picture
        simulation.engine.seek(simulation.media.getFrameTime(118), true);
        for (int i = 0; i < 5; i++) simulation.engine.stepForward();
        simulation.run(100);
        assertEquals(simulation.media.getFrameTime(119), simulation.getVisibleTime());
        assertSame(VideoPlayerState.PAUSED, simulation.engine.getState());
    }

    // -------- Suspending --------

    @Test
    void suspendedVideosGoOnByThemselvesAtTheSamePlace() {
        PlaybackSimulation simulation = this.create(1200, 60.0D, 60, 20.0D);
        simulation.engine.play();
        for (int milliseconds : new int[]{500, 35_000}) {
            simulation.run(1000);
            simulation.engine.setSuspended(true);
            long time = simulation.engine.getTime();
            simulation.run(milliseconds);
            int heard = simulation.audio.heardFrames;
            assertSame(VideoPlayerState.PAUSED, simulation.engine.getState());
            assertTrue(simulation.engine.isPlayRequested());
            assertFalse(simulation.engine.isPaused());
            assertFalse(simulation.audio.isPlaying());
            assertEquals(time, simulation.engine.getTime());
            // After a long time, everything got freed and starts again
            boolean freed = simulation.media.openDecoders == 0;
            assertEquals(milliseconds > 30_000, freed);
            simulation.engine.setSuspended(false);
            simulation.run(1000);
            assertSame(VideoPlayerState.PLAYING, simulation.engine.getState());
            assertHeardWithoutGap(simulation, freed ? time : 0L, freed ? heard : 0);
        }
        assertEquals(4L * SECOND, simulation.engine.getTime(), 300_000.0D);
    }

    @Test
    void whatHappensWhileSuspendedCountsAfterwards() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.run(100);
        simulation.engine.setSuspended(true);
        simulation.engine.play();
        simulation.engine.seek(3L * SECOND, true);
        simulation.run(300);
        // The new position is on screen already
        assertTrue(simulation.engine.isPlayRequested());
        assertEquals(3L * SECOND, simulation.engine.getTime());
        assertEquals(3L * SECOND, simulation.getVisibleTime());
        simulation.engine.setSuspended(false);
        simulation.run(500);
        assertSame(VideoPlayerState.PLAYING, simulation.engine.getState());
        assertHeardWithoutGap(simulation, 3L * SECOND, 0);

        simulation.engine.setSuspended(true);
        simulation.engine.togglePause();
        assertTrue(simulation.engine.isPaused());
        simulation.engine.setSuspended(false);
        simulation.run(300);
        assertSame(VideoPlayerState.PAUSED, simulation.engine.getState());

        simulation.engine.play();
        simulation.run(300);
        simulation.engine.setSuspended(true);
        simulation.engine.stop();
        simulation.engine.setSuspended(false);
        simulation.run(300);
        assertSame(VideoPlayerState.READY, simulation.engine.getState());
        assertFalse(simulation.engine.isPlayRequested());
    }

    // -------- Slow computers and other problems --------

    @Test
    void largePicturesNeedAShorterQueue() {
        for (int expected : new int[]{PictureMemory.MIN_PICTURES, 9, PictureMemory.MAX_PICTURES}) {
            PictureMemory memory = new PictureMemory((PictureMemory.DECODER_FRAMES + expected) * FakeMedia.FRAME_BYTES);
            PlaybackSimulation simulation = new PlaybackSimulation(6000, 60.0D, 120, 100 * SAMPLE_RATE, new LoopMemory(0L), memory);
            this.simulations.add(simulation);
            simulation.engine.play();
            simulation.run(1000);
            assertEquals(expected, simulation.engine.pictures.size(), 1.0D);
            // Closing the decoder gives the memory back
            simulation.engine.close();
            simulation.run(5);
            assertEquals(expected, memory.reserve(FakeMedia.FRAME_BYTES));
        }
    }

    @Test
    void theQueueGetsLongerWhenAnotherVideoEnds() {
        PictureMemory memory = new PictureMemory((PictureMemory.DECODER_FRAMES + PictureMemory.MAX_PICTURES) * FakeMedia.FRAME_BYTES);
        List<PlaybackSimulation> videos = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            PlaybackSimulation simulation = new PlaybackSimulation(6000, 60.0D, 60, 0, new LoopMemory(0L), memory);
            this.simulations.add(simulation);
            videos.add(simulation);
            simulation.engine.play();
            simulation.run(500);
        }
        assertEquals(PictureMemory.MIN_PICTURES, videos.get(1).engine.pictures.size(), 1.0D);
        videos.get(0).engine.close();
        videos.get(0).run(5);
        videos.get(1).run(2000);
        assertEquals(PictureMemory.MAX_PICTURES, videos.get(1).engine.pictures.size(), 1.0D);
    }

    /** The first seconds of a game are much slower than the rest, so the first pictures can already be too late, and all others after them. */
    @Test
    void aSlowStartLowersTheQualityToo() {
        PlaybackSimulation simulation = this.create(6000, 60.0D, 6000, 100.0D);
        simulation.engine.play();
        simulation.runUntil(() -> simulation.engine.getTime() > 0L, 5000);
        simulation.media.decodeNanos = 400_000_000L;
        simulation.run(1600);
        assertNotSame(Degradation.NONE, simulation.media.degradation);
        simulation.media.decodeNanos = 2_000_000L;
        simulation.run(20_000);
        assertSame(Degradation.NONE, simulation.media.degradation);
        assertTrue((simulation.engine.getTime() - simulation.getVisibleTime()) < 100_000L);
    }

    /** The pictures that get decoded during a pause have no deadline, so they can't be too late. */
    @Test
    void pausedVideosGetAllPictures() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.engine.play();
        simulation.run(500);
        for (int i = 0; i < 30; i++) {
            simulation.engine.play();
            simulation.run(103);
            simulation.engine.pause();
            simulation.run(100);
            assertSame(Degradation.NONE, simulation.media.degradation);
        }
    }

    @Test
    void theDecoderOnlyTakesItsTimeWhileNobodyWaits() {
        PlaybackSimulation simulation = this.create(6000, 60.0D, 120, 100.0D);
        simulation.media.decodeNanos = 4_000_000L;
        simulation.engine.play();
        simulation.run(1000);
        assertTrue(simulation.media.paced);
        for (int i = 1; i <= 5; i++) {
            int shown = simulation.shown.size();
            simulation.engine.seek((i * 7L * SECOND) + 900_000L, true);
            simulation.run(2);
            while (simulation.shown.size() == shown) {
                assertFalse(simulation.media.paced);
                simulation.run(1);
            }
            simulation.run(500);
            assertTrue(simulation.media.paced);
        }
        // The video starts again while the sound already plays
        simulation.watched = false;
        simulation.run(10_000);
        int submitted = simulation.media.submittedPackets;
        int shown = simulation.shown.size();
        simulation.watched = true;
        while (simulation.shown.size() == shown) {
            if (simulation.media.submittedPackets > submitted) assertFalse(simulation.media.paced);
            simulation.run(1);
        }
        assertTrue((simulation.media.submittedPackets - submitted) > 1);
        simulation.run(500);
        assertTrue(simulation.media.paced);
        // Everything that gets decoded in a pause should be there before somebody goes on
        simulation.engine.pause();
        simulation.run(100);
        assertFalse(simulation.media.paced);
        simulation.engine.seek(50L * SECOND, true);
        simulation.run(100);
        assertFalse(simulation.media.paced);
        // Nothing plays anymore after the end
        simulation.engine.seek(99L * SECOND, true);
        simulation.engine.play();
        simulation.run(3000);
        assertFalse(simulation.media.paced);
    }

    @Test
    void slowDecodingLowersTheQualityButNeverStopsTheSound() {
        PlaybackSimulation simulation = this.create(6000, 60.0D, 120, 100.0D);
        simulation.engine.play();
        simulation.run(1000);
        // Fast enough without filters
        simulation.media.decodeNanos = 20_000_000L;
        simulation.run(6000);
        assertSame(Degradation.SKIP_FILTERS, simulation.media.degradation);
        assertTrue((simulation.engine.getTime() - simulation.getVisibleTime()) < 100_000L);
        // Only fast enough if half of the pictures get left out
        simulation.media.decodeNanos = 30_000_000L;
        simulation.run(10_000);
        assertSame(Degradation.SKIP_FRAMES, simulation.media.degradation);
        assertTrue((simulation.engine.getTime() - simulation.getVisibleTime()) < 100_000L);
        // Never fast enough, so it has to jump to key frames
        simulation.media.decodeNanos = 60_000_000L;
        int shown = simulation.shown.size();
        simulation.run(20_000);
        assertTrue((simulation.shown.size() - shown) > 100);
        for (Shown picture : simulation.shown.subList(shown, simulation.shown.size())) assertTrue((picture.position() - picture.time()) < 1_600_000L, picture.toString());
        // Goes back to full quality
        simulation.media.decodeNanos = 2_000_000L;
        simulation.run(20_000);
        assertSame(Degradation.NONE, simulation.media.degradation);
        assertHeardWithoutGap(simulation, 0L, 0);
        assertEquals(simulation.states.indexOf(VideoPlayerState.PLAYING), simulation.states.size() - 1);
    }

    @Test
    void picturesWaitUntilTheGpuIsReady() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.uploadInterval = 7;
        simulation.engine.play();
        simulation.run(3000);
        assertTrue(simulation.shown.size() > 20);
        for (Shown shown : simulation.shown) assertTrue(Math.abs(shown.position() - shown.time()) < 30_000L, shown.toString());
        // Also the last picture gets shown, even though nothing new comes after it
        simulation.engine.pause();
        simulation.engine.seek(5L * SECOND, true);
        simulation.run(300);
        assertEquals(5L * SECOND, simulation.getVisibleTime());
    }

    /**
     * If the CPU has to convert large pictures, the sink can always be behind. The player still has to know what is on the screen, for example for the subtitles.
     */
    @Test
    void slowSinksStillShowPictures() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.olderPictures = 2;
        simulation.engine.play();
        simulation.run(1000);
        // Every picture gets replaced by the next one before the sink is done with it
        int shown = simulation.shown.size();
        simulation.run(2000);
        assertEquals(shown, simulation.shown.size());
        assertTrue(Math.abs(simulation.engine.getPictureTime() - simulation.engine.getTime()) < 50_000L);
        // The latest one still follows, because there is no newer one anymore
        simulation.engine.pause();
        simulation.run(100);
        assertEquals(shown + 1, simulation.shown.size());
        assertEquals(simulation.getVisibleTime(), simulation.engine.getPictureTime());
    }

    /**
     * Copying a large picture can take longer than a whole frame of the game, so the game has to go on without it. A frame that waits anyway would show pictures here as soon as the other thread gives up.
     */
    @Test
    void framesDoNotWaitForAPictureThatGetsCopied() throws InterruptedException {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.engine.play();
        simulation.run(1000);
        int shown = simulation.shown.size();
        CountDownLatch copying = new CountDownLatch(1);
        CountDownLatch copied = new CountDownLatch(1);
        Thread worker = new Thread(() -> {
            simulation.engine.pictureLock.lock();
            copying.countDown();
            try {
                copied.await(2L, TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
            } finally {
                simulation.engine.pictureLock.unlock();
            }
        });
        worker.start();
        copying.await();
        simulation.setWorkerBlocked(true);
        simulation.run(100);
        assertEquals(shown, simulation.shown.size());
        copied.countDown();
        worker.join();
        simulation.setWorkerBlocked(false);
        simulation.run(1000);
        assertTrue(simulation.shown.size() > (shown + 55), (simulation.shown.size() - shown) + " pictures");
        Shown last = simulation.shown.get(simulation.shown.size() - 1);
        assertTrue(Math.abs(last.position() - last.time()) < 30_000L, last.toString());
    }

    @Test
    void soundGoesOnWhenTheWorkerIsBusy() {
        PlaybackSimulation simulation = this.create(1200, 60.0D, 60, 20.0D);
        simulation.engine.play();
        simulation.run(3000);
        simulation.setWorkerBlocked(true);
        simulation.run(900);
        assertSame(VideoPlayerState.PLAYING, simulation.engine.getState());
        simulation.setWorkerBlocked(false);
        assertTrue(simulation.runUntil(() -> (simulation.engine.getTime() - simulation.getVisibleTime()) < 50_000L, 1000) < 250.0D);
        // Now the audio runs out too, so everything has to wait and then go on without a gap
        simulation.setWorkerBlocked(true);
        simulation.run(2000);
        assertSame(VideoPlayerState.BUFFERING, simulation.engine.getState());
        simulation.setWorkerBlocked(false);
        simulation.run(1000);
        assertSame(VideoPlayerState.PLAYING, simulation.engine.getState());
        assertHeardWithoutGap(simulation, 0L, 0);
    }

    @Test
    void everythingIsInSyncAgainAfterTheWholeGameWasFrozen() {
        for (double audioSeconds : new double[]{20.0D, 0.0D}) {
            PlaybackSimulation simulation = this.create(1200, 60.0D, 60, audioSeconds);
            simulation.engine.play();
            simulation.run(3000);
            simulation.freeze(3000);
            assertTrue(simulation.runUntil(() -> Math.abs(simulation.engine.getTime() - simulation.getVisibleTime()) < 40_000L, 1000) < 300.0D);
            int shown = simulation.shown.size();
            simulation.run(1000);
            // The picture must not be far ahead of the sound, because it would stand still until the sound is there too
            assertTrue((simulation.shown.size() - shown) > 45, (simulation.shown.size() - shown) + " pictures");
            assertSame(VideoPlayerState.PLAYING, simulation.engine.getState());
            if (audioSeconds > 0.0D) assertHeardWithoutGap(simulation, 0L, 0);
        }
    }

    @Test
    void invisibleVideosOnlyPlayTheSound() {
        for (double audioSeconds : new double[]{60.0D, 0.0D}) {
            PlaybackSimulation simulation = this.create(3600, 60.0D, 60, audioSeconds);
            simulation.engine.play();
            simulation.run(2000);
            simulation.watched = false;
            // Short breaks don't matter at all
            simulation.run(1500);
            simulation.watched = true;
            simulation.run(20);
            assertTrue((simulation.engine.getTime() - simulation.getVisibleTime()) < 40_000L);
            simulation.watched = false;
            simulation.run(2500);
            assertEquals(0, simulation.media.openDecoders);
            int submitted = simulation.media.submittedPackets;
            simulation.run(10_000);
            assertEquals(submitted, simulation.media.submittedPackets);
            assertSame(VideoPlayerState.PLAYING, simulation.engine.getState());
            simulation.watched = true;
            assertTrue(simulation.runUntil(() -> (simulation.engine.getTime() - simulation.getVisibleTime()) < 40_000L, 1000) < 300.0D);
            if (audioSeconds > 0.0D) assertHeardWithoutGap(simulation, 0L, 0);
        }
    }

    /**
     * Like while a world gets loaded. Decoding everything since the last key frame again would need more than a second here.
     */
    @ParameterizedTest(name = "frozen for {0} ms")
    @ValueSource(ints = {500, 1900, 2100, 5000, 9500})
    void videosAreInTimeRightAfterTheGameWasFrozen(int freeze) {
        PlaybackSimulation simulation = this.create(3600, 60.0D, 3600, 60.0D);
        simulation.media.decodeNanos = 2_000_000L;
        simulation.engine.play();
        simulation.run(3000);
        simulation.rendersPerSecond = 0.0D;
        simulation.run(freeze);
        assertEquals(1, simulation.media.openDecoders);
        simulation.rendersPerSecond = 60.0D;
        simulation.run(20);
        assertTrue((simulation.engine.getTime() - simulation.getVisibleTime()) < 40_000L, "The picture is from " + simulation.getVisibleTime() + ", not from " + simulation.engine.getTime());
        assertHeardWithoutGap(simulation, 0L, 0);
    }

    @Test
    void frozenGamesDoNotDecodeForever() {
        PlaybackSimulation simulation = this.create(3600, 60.0D, 60, 60.0D);
        simulation.engine.play();
        simulation.run(2000);
        simulation.rendersPerSecond = 0.0D;
        simulation.run((PlaybackEngine.MAX_FREEZE_NANOS / 1.0E6D) + 100.0D);
        assertEquals(0, simulation.media.openDecoders);
        simulation.run(5000);
        assertEquals(0, simulation.media.openDecoders);
        simulation.rendersPerSecond = 60.0D;
        assertTrue(simulation.runUntil(() -> (simulation.engine.getTime() - simulation.getVisibleTime()) < 40_000L, 1000) < 300.0D);
        assertHeardWithoutGap(simulation, 0L, 0);
    }

    /**
     * The time while the game is frozen doesn't tell if somebody still watches afterwards, only the frames do.
     */
    @Test
    void onlyFramesWithoutTheVideoCountAsNotWatched() {
        PlaybackSimulation simulation = this.create(3600, 60.0D, 60, 60.0D);
        simulation.engine.play();
        simulation.run(2000);
        simulation.rendersPerSecond = 0.0D;
        simulation.run(4000);
        // The first frames afterwards show something else
        simulation.rendersPerSecond = 60.0D;
        simulation.watched = false;
        simulation.run(1500);
        assertEquals(1, simulation.media.openDecoders);
        simulation.watched = true;
        simulation.run(20);
        assertTrue((simulation.engine.getTime() - simulation.getVisibleTime()) < 40_000L);
        simulation.watched = false;
        simulation.run(2500);
        assertEquals(0, simulation.media.openDecoders);
        // Nobody watched before, so a freeze is no reason to start again
        simulation.rendersPerSecond = 0.0D;
        simulation.run(1000);
        assertEquals(0, simulation.media.openDecoders);
    }

    @Test
    void invisibleVideosLoopAndEndToo() {
        // The last sound is a bit shorter than the pictures, so some of these never get shown
        for (double audioSeconds : new double[]{3.0D, 0.0D, 2.95D}) {
            PlaybackSimulation simulation = this.create(180, 60.0D, 60, audioSeconds);
            simulation.watched = false;
            simulation.engine.setLoop(true);
            simulation.engine.play();
            simulation.run(10_000);
            assertEquals(3, simulation.loops);
            simulation.engine.setLoop(false);
            simulation.run(3000);
            assertEquals(1, simulation.ends);
            // Shows the last picture as soon as somebody looks at it
            simulation.watched = true;
            simulation.run(300);
            assertEquals(simulation.media.getFrameTime((audioSeconds == 2.95D) ? 176 : 179), simulation.getVisibleTime());
            assertSame(VideoPlayerState.ENDED, simulation.engine.getState());
        }
    }

    @Test
    void idleVideosFreeTheirMemoryAndGoOnAtTheSamePlace() {
        PlaybackSimulation simulation = this.create(1200, 60.0D, 120, 20.0D);
        simulation.engine.play();
        simulation.run(3000);
        simulation.engine.pause();
        simulation.run(20_000);
        assertEquals(1, simulation.media.openDecoders);
        simulation.run(11_000);
        assertEquals(0, simulation.media.openDecoders);
        assertFalse(simulation.audio.isCreated());
        long visible = simulation.getVisibleTime();
        long time = simulation.engine.getTime();
        simulation.engine.play();
        simulation.shown.clear();
        int heard = simulation.audio.heardFrames;
        simulation.run(1000);
        assertEquals(visible, simulation.shown.get(0).time());
        assertHeardWithoutGap(simulation, time, heard);

        // Steps also work without anything being there
        simulation.engine.pause();
        simulation.run(40);
        long before = simulation.getVisibleTime();
        simulation.run(31_000);
        simulation.engine.stepForward();
        simulation.run(500);
        assertEquals(before + 16_667L, simulation.getVisibleTime(), 1.0D);
    }

    /**
     * Frames that no other frame needs get left out on a computer that is much too slow. Every second one here, but not the one that somebody wants to see.
     */
    @Test
    void jumpsDuringAPauseShowTheRightPictureOnSlowComputersToo() {
        PlaybackSimulation simulation = this.create(6000, 60.0D, 60, 100.0D);
        simulation.media.decodeNanos = 60_000_000L;
        simulation.engine.play();
        simulation.runUntil(() -> simulation.media.degradation == Degradation.SKIP_FRAMES, 10_000);
        simulation.engine.pause();
        for (int frame : new int[]{601, 1202, 5999}) {
            simulation.engine.seek(simulation.media.getFrameTime(frame), true);
            simulation.run(5000);
            assertEquals(simulation.media.getFrameTime(frame), simulation.getVisibleTime());
        }
    }

    /**
     * The sound ends 50 milliseconds before the pictures, so the last ones never get shown. The end gets found while the video goes there, or it's known already.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void jumpsToTheEndShowTheLastVisiblePicture(boolean knownEnd) {
        PlaybackSimulation simulation = this.create(180, 60.0D, 60, 2.95D);
        simulation.engine.play();
        simulation.run(knownEnd ? 2500 : 300);
        assertEquals(knownEnd, simulation.engine.length >= 0L);
        simulation.engine.seek(1_000_000L, true);
        simulation.run(300);
        simulation.engine.seek(100L * SECOND, true);
        simulation.run(500);
        assertSame(VideoPlayerState.ENDED, simulation.engine.getState());
        assertEquals(simulation.media.getFrameTime(176), simulation.getVisibleTime());
    }

    /**
     * There is no picture for the current position, and there never will be one.
     */
    @Test
    void waitingForABrokenPictureCostsNothing() throws InterruptedException {
        PlaybackSimulation simulation = this.create(120, 60.0D, 30, 0.0D);
        for (int i = 90; i < 120; i++) simulation.media.brokenFrames.add(i);
        simulation.run(500);
        simulation.engine.seek(1_700_000L, true);
        simulation.run(500);
        assertTrue(simulation.engine.getWorker().work() > SECOND);
        simulation.run(31_000);
        assertEquals(0, simulation.media.openDecoders);
        assertEquals(PlaybackWorker.WAIT_FOR_CHANGE, simulation.engine.getWorker().work());
        simulation.engine.seek(0L, true);
        simulation.run(500);
        assertEquals(0L, simulation.getVisibleTime());
    }

    @Test
    void playsWithoutSoundAsLongAsThereIsNoAudioDevice() {
        PlaybackSimulation simulation = this.create(1800, 60.0D, 60, 30.0D);
        simulation.audio.available = false;
        simulation.engine.play();
        simulation.run(3000);
        assertEquals(3L * SECOND, simulation.engine.getTime(), 100_000.0D);
        assertEquals(0, simulation.audio.heardFrames);
        simulation.audio.available = true;
        simulation.run(3000);
        assertEquals(6L * SECOND, simulation.engine.getTime(), 100_000.0D);
        assertSoundFitsToClock(simulation);
        // The game loads its sound engine again
        simulation.audio.lose();
        simulation.run(1000);
        assertSoundFitsToClock(simulation);
        simulation.audio.available = false;
        simulation.run(1000);
        simulation.engine.pause();
        simulation.run(100);
        simulation.audio.available = true;
        simulation.engine.play();
        simulation.run(1000);
        assertSoundFitsToClock(simulation);
        assertTrue(simulation.states.stream().filter(state -> state == VideoPlayerState.BUFFERING).count() <= 1);
    }

    @Test
    void aBrokenAudioOutputGetsFreedRightAwayAndTheVideoGoesOn() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.audio.failing = true;
        simulation.engine.play();
        simulation.runUntil(() -> simulation.audio.failures > 0, 1000);
        assertFalse(simulation.audio.isCreated());
        simulation.run(2000);
        assertEquals(1, simulation.audio.failures);
        assertSame(VideoPlayerState.PLAYING, simulation.engine.getState());
        assertEquals(simulation.engine.getTime(), simulation.getVisibleTime(), 40_000.0D);
    }

    @ParameterizedTest(name = "audio: {0}")
    @ValueSource(booleans = {true, false})
    void webVideosWaitForTheDownload(boolean audio) {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, audio ? 10.0D : 0.0D);
        simulation.media.loadedFrames = 120;
        simulation.engine.play();
        simulation.run(4000);
        assertSame(VideoPlayerState.BUFFERING, simulation.engine.getState());
        assertEquals(2L * SECOND, simulation.engine.getTime(), 200_000.0D);
        simulation.media.loadedFrames = 600;
        simulation.run(2000);
        assertSame(VideoPlayerState.PLAYING, simulation.engine.getState());
        // Nothing got left out
        for (int i = 1; i < simulation.shown.size(); i++) assertTrue((simulation.shown.get(i).time() - simulation.shown.get(i - 1).time()) < 60_000L);
        if (audio) assertHeardWithoutGap(simulation, 0L, 0);
    }

    /**
     * While a real reader waits for the download, the worker thread can't do anything else, so there are no new pictures even though there is still some sound left.
     */
    @ParameterizedTest(name = "audio: {0}")
    @ValueSource(booleans = {true, false})
    void pictureAndSoundStopTogetherWhenTheDownloadIsTooSlow(boolean audio) {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, audio ? 10.0D : 0.0D);
        simulation.media.loadedFrames = 120;
        simulation.engine.play();
        for (int loaded = 300; loaded <= 600; loaded += 150) {
            simulation.runUntil(() -> simulation.media.waiting, 3000);
            simulation.setWorkerBlocked(true);
            simulation.runUntil(() -> simulation.engine.getState() == VideoPlayerState.BUFFERING, 1000);
            simulation.run(1500);
            assertSame(VideoPlayerState.BUFFERING, simulation.engine.getState());
            assertFalse(simulation.audio.isPlaying());
            assertEquals(simulation.engine.getTime(), simulation.getVisibleTime(), 40_000.0D);
            simulation.media.loadedFrames = loaded;
            simulation.setWorkerBlocked(false);
            simulation.runUntil(() -> simulation.engine.getState() == VideoPlayerState.PLAYING, 400);
        }
        simulation.runUntil(() -> simulation.ends == 1, 10_000);
        // Nothing got left out, neither pictures nor sound
        for (int i = 1; i < simulation.shown.size(); i++) assertTrue((simulation.shown.get(i).time() - simulation.shown.get(i - 1).time()) < 40_000L, "Before " + simulation.shown.get(i));
        if (audio) assertHeardWithoutGap(simulation, 0L, 0);
    }

    // -------- Broken videos --------

    @Test
    void brokenPartsGetSkippedUntilTheNextKeyFrame() {
        PlaybackSimulation simulation = this.create(600, 60.0D, 60, 10.0D);
        simulation.media.brokenFrames.add(90);
        simulation.media.framesWithOlderProblem.add(120);
        simulation.media.framesWithOlderProblem.add(150);
        simulation.engine.play();
        simulation.run(4000);
        assertTrue(simulation.shown.stream().noneMatch(shown -> (shown.time() >= simulation.media.getFrameTime(90)) && (shown.time() < simulation.media.getFrameTime(120))));
        for (int frame = 120; frame < 180; frame++) {
            long time = simulation.media.getFrameTime(frame);
            assertTrue(simulation.shown.stream().anyMatch(shown -> shown.time() == time), "Frame " + frame + " is missing");
        }
        assertSame(VideoPlayerState.PLAYING, simulation.engine.getState());
        assertHeardWithoutGap(simulation, 0L, 0);
    }

    @Test
    void videosThatCanNotGetPlayedFail() {
        PlaybackSimulation broken = this.create(60, 60.0D, 30, 1.0D);
        for (int i = 0; i < 60; i++) broken.media.brokenFrames.add(i);
        PlaybackSimulation unsupported = this.create(60, 60.0D, 30, 1.0D);
        unsupported.media.decodeProblem = new VideoFormatException(Problem.RESOLUTION, 9000, 9000);
        PlaybackSimulation missing = this.create(60, 60.0D, 30, 1.0D);
        missing.media.openProblem = new IOException("test");
        PlaybackSimulation empty = this.create(0, 60.0D, 30, 1.0D);
        for (PlaybackSimulation simulation : List.of(broken, unsupported, missing, empty)) {
            assertNull(simulation.engine.getError());
            simulation.engine.play();
            simulation.run(500);
            assertSame(VideoPlayerState.FAILED, simulation.engine.getState());
            assertTrue(simulation.media.closed);
            // Nothing does anything anymore
            simulation.engine.play();
            simulation.engine.seek(0L, true);
            simulation.engine.stop();
            simulation.engine.stepForward();
            simulation.run(100);
            assertEquals(List.of(VideoPlayerState.FAILED), simulation.states);
            assertEquals(1, simulation.failures);
        }
        assertSame(missing.media.openProblem, missing.engine.getError());
        assertSame(unsupported.media.decodeProblem, unsupported.engine.getError());
        assertSame(Problem.BROKEN_DATA, ((VideoFormatException) broken.engine.getError()).getProblem());
        assertSame(Problem.BROKEN_DATA, ((VideoFormatException) empty.engine.getError()).getProblem());
    }

    /**
     * Random commands at random times, also closing in the middle of everything. {@link #closeEverything()} checks that nothing is left.
     */
    @Test
    void randomCommandsNeverBreakAnything() {
        Random random = new Random(42L);
        for (int round = 0; round < 60; round++) {
            PlaybackSimulation simulation = this.create(1 + random.nextInt(400), 60.0D, 1 + random.nextInt(90), random.nextBoolean() ? 0.0D : (random.nextDouble() * 7.0D));
            simulation.workerSleeps = true;
            simulation.media.decodeNanos = 1_000_000L + random.nextInt(40_000_000);
            if (random.nextInt(4) == 0) simulation.media.brokenFrames.add(1 + random.nextInt(100));
            simulation.media.chapters = List.of(Chapter.of(0.0D, "a"), Chapter.of(0.505D, "b"), Chapter.of(random.nextDouble(7.0D), "c"));
            int commands = random.nextInt(60);
            for (int i = 0; i < commands; i++) {
                switch (random.nextInt(19)) {
                    case 0, 1, 2 -> simulation.engine.play();
                    case 3 -> simulation.engine.pause();
                    case 4 -> simulation.engine.stop();
                    case 5 -> simulation.engine.seek(random.nextLong(8L * SECOND), true);
                    case 6 -> simulation.engine.seek(random.nextLong(8L * SECOND), false);
                    case 7 -> simulation.engine.stepForward();
                    case 8 -> simulation.engine.setLoop(random.nextBoolean());
                    case 9 -> simulation.engine.setSpeed(0.25D + (random.nextDouble() * 1.75D));
                    case 10 -> simulation.audio.available = random.nextInt(3) > 0;
                    case 11 -> {
                        simulation.rendersPerSecond = random.nextInt(3) * 40.0D;
                        simulation.watched = random.nextInt(3) > 0;
                    }
                    case 12 -> simulation.engine.setSuspended(random.nextBoolean());
                    case 13, 14 -> {
                        int track = random.nextInt(4);
                        if ((track == 3) || (simulation.media.audioFrames > 0)) simulation.engine.selectAudio((track == 3) ? null : FakeMedia.AUDIO_TRACKS.get(track));
                    }
                    case 15 -> simulation.engine.seekToNextChapter();
                    case 16 -> simulation.engine.seekToPreviousChapter();
                    case 17 -> simulation.engine.setPreservingPitch(random.nextBoolean());
                    default -> simulation.freeze(random.nextInt(3000));
                }
                simulation.run(random.nextInt(5) * random.nextInt(100));
            }
            if (random.nextBoolean()) continue;
            // Whatever happened, it has to work normally afterwards
            simulation.media.decodeNanos = 1_000_000L;
            simulation.rendersPerSecond = 60.0D;
            simulation.watched = true;
            simulation.audio.available = true;
            simulation.engine.setSpeed(1.0D);
            simulation.engine.setLoop(false);
            simulation.engine.setSuspended(false);
            simulation.engine.stop();
            simulation.engine.play();
            int ends = simulation.ends;
            simulation.runUntil(() -> simulation.ends > ends, 9000);
            assertSame(VideoPlayerState.ENDED, simulation.engine.getState());
            simulation.run(100);
            if (simulation.media.brokenFrames.isEmpty()) assertEquals(simulation.media.getFrameTime(simulation.media.frames - 1), simulation.getVisibleTime(), 100_000.0D);
        }
    }

    /**
     * Checks that every sample of the file got played exactly once, one after the other.
     *
     * @param startTime Time in the file of the first sample.
     * @param startIndex Which of the heard samples is the first one to check.
     */
    private static void assertHeardWithoutGap(@NotNull PlaybackSimulation simulation, long startTime, int startIndex) {
        long firstFrame = Math.round((startTime * (double) SAMPLE_RATE) / SECOND);
        assertTrue(simulation.audio.heardFrames > (startIndex + 1000), "There was no sound");
        // Samples are shorter than the times of packets are exact, so everything can be one sample too early or too late
        if (simulation.audio.heard[startIndex] == FakeMedia.getSample(firstFrame + 1L)) firstFrame++;
        else if ((firstFrame > 0L) && (simulation.audio.heard[startIndex] == FakeMedia.getSample(firstFrame - 1L))) firstFrame--;
        for (int i = startIndex; i < simulation.audio.heardFrames; i++) {
            long frame = firstFrame + (i - startIndex);
            if (simulation.audio.heard[i] != FakeMedia.getSample(frame)) assertEquals(FakeMedia.getSample(frame), simulation.audio.heard[i], "Sample " + (i - startIndex));
        }
    }

    /**
     * Like {@link #assertSoundFitsToClock(PlaybackSimulation)}, but for sound that keeps its pitch. It consists of pieces that fade into each other, and a mix of two numbers isn't a position. So this looks at
     * several samples of the last 25 milliseconds.
     */
    private static void assertStretchedSoundFitsToClock(@NotNull PlaybackSimulation simulation, double speed) {
        assertTrue(simulation.audio.isPlaying(), "There is no sound");
        double expected = (simulation.engine.getTime() * (double) SAMPLE_RATE) / SECOND;
        double number = expected % 30_011.0D;
        // Where the numbers start again, the mixed ones are completely wrong
        if ((number < 6000.0D) || (number > 27_000.0D)) return;
        double[] differences = new double[9];
        for (int i = 0; i < differences.length; i++) differences[i] = (simulation.audio.heard[simulation.audio.heardFrames - 1 - (i * 150)] - 1) - (number - (i * 150 * speed));
        Arrays.sort(differences);
        assertEquals(0.0D, differences[differences.length / 2], SAMPLE_RATE / 25.0D);
    }

    private static void assertSoundFitsToClock(@NotNull PlaybackSimulation simulation) {
        long heardFrame = simulation.audio.getCurrentSample() - 1;
        assertTrue(heardFrame >= 0L, "There is no sound");
        long expectedFrame = ((simulation.engine.getTime() * SAMPLE_RATE) / SECOND) % 30_011L;
        assertEquals(expectedFrame, heardFrame, SAMPLE_RATE / 30.0D);
    }

}
