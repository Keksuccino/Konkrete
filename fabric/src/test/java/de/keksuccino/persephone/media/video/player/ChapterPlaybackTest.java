package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.ChapterType;
import de.keksuccino.persephone.media.video.player.PlaybackSimulation.Shown;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Plays simulated videos with chapters on fake time, see {@link PlaybackSimulation}.
 */
class ChapterPlaybackTest {

    private static final long SECOND = 1_000_000L;

    /**
     * A video with 60 pictures per second and a key frame every 2 seconds.
     */
    @NotNull
    private static PlaybackSimulation create(int seconds, boolean audio, @NotNull Chapter... chapters) {
        PlaybackSimulation simulation = new PlaybackSimulation(seconds * 60, 60.0D, 120, audio ? (seconds * FakeMedia.SAMPLE_RATE) : 0);
        simulation.media.chapters = List.of(chapters);
        return simulation;
    }

    /**
     * @param end In seconds, or 0 if the file doesn't tell it.
     */
    @NotNull
    private static Chapter chapter(double start, double end, @NotNull String name) {
        return new Chapter(0, 0, Math.round(start * 1.0E9D), (end > 0.0D) ? Math.round(end * 1.0E9D) : Chapter.UNKNOWN_END, ChapterType.CONTENT, List.of(new Chapter.Name(name, null)));
    }

    @NotNull
    private static String getName(@Nullable Chapter chapter) {
        return (chapter != null) ? chapter.names().get(0).text() : "none";
    }

    /**
     * What the listener heard about since the last call.
     */
    @NotNull
    private static List<String> pollChanges(@NotNull PlaybackSimulation simulation) {
        List<String> names = simulation.chapterChanges.stream().map(ChapterPlaybackTest::getName).toList();
        simulation.chapterChanges.clear();
        return names;
    }

    /**
     * @param start When the chapter starts. The pictures appear at 5.000, 5.0167, 5.0333 and so on.
     * @param firstPicture Number of the first picture that belongs to it.
     */
    @ParameterizedTest
    @CsvSource({
            "5.0, 300, true, true", "5.0, 300, false, true",
            // In the middle of a picture
            "5.008, 301, true, true", "5.008, 301, false, true", "5.008, 301, true, false",
            // The times are rounded differently
            "5.018, 301, true, true", "5.016, 301, false, false",
            // Right behind a key frame, and in front of the last picture
            "6.003, 361, true, true", "9.97, 599, false, true",
            // There is no picture behind it
            "9.99, 599, false, false"
    })
    void jumpsNeverLeadBackIntoTheChapterBefore(double start, int firstPicture, boolean playing, boolean audio) {
        PlaybackSimulation simulation = create(10, audio, chapter(0.0D, 0.0D, "a"), chapter(start, 0.0D, "b"));
        if (playing) simulation.engine.play();
        simulation.run(300);
        assertTrue(simulation.engine.seekToNextChapter());
        assertEquals(Math.round(start * SECOND), simulation.engine.getTime());
        assertEquals("b", getName(simulation.engine.getChapter()));
        simulation.shown.clear();
        // The sound card first has to notice that everything it still has is outdated
        simulation.run(1);
        int heard = simulation.audio.heardFrames;
        simulation.run(300);
        assertEquals(simulation.media.getFrameTime(firstPicture), simulation.shown.get(0).time());
        if (!playing) {
            assertEquals(1, simulation.shown.size());
            assertEquals(Math.round(start * SECOND), simulation.engine.getTime());
            // By then, the decoders are gone and have to start again at the same position
            simulation.freeze(PlaybackEngine.IDLE_NANOS / 1.0E6D);
            simulation.run(100);
            assertEquals(0, simulation.media.openDecoders);
            simulation.engine.play();
            simulation.run(300);
        }
        for (Shown shown : simulation.shown) assertTrue(shown.time() >= simulation.media.getFrameTime(firstPicture), "Showed " + shown);
        if (audio) {
            long firstSample = Math.round(start * FakeMedia.SAMPLE_RATE);
            assertTrue(simulation.audio.heardFrames > heard);
            assertEquals(FakeMedia.getSample(firstSample), simulation.audio.heard[heard], 1.0D);
        }
        simulation.engine.close();
        simulation.run(5);
        assertFalse(simulation.media.hasLeakedPictures());
    }

    /**
     * The next picture would be there almost half a second too early.
     */
    @Test
    void picturesThatStayForLongBelongToBothChapters() {
        PlaybackSimulation simulation = new PlaybackSimulation(20, 2.0D, 4, 0);
        simulation.media.chapters = List.of(chapter(0.0D, 0.0D, "a"), chapter(5.05D, 0.0D, "b"));
        simulation.run(100);
        simulation.engine.seekToNextChapter();
        simulation.run(300);
        assertEquals(5L * SECOND, simulation.getVisibleTime());
    }

    @Test
    void normalSeeksAndLoopsStillShowEveryPicture() {
        PlaybackSimulation simulation = create(2, false, chapter(0.0D, 0.0D, "a"), chapter(1.508D, 0.0D, "b"));
        simulation.engine.setLoop(true);
        simulation.engine.play();
        simulation.run(100);
        simulation.engine.seekToNextChapter();
        simulation.runUntil(() -> simulation.loops == 1, 2000);
        simulation.shown.clear();
        simulation.run(1900);
        assertEquals(0L, simulation.shown.stream().mapToLong(Shown::time).min().orElseThrow());
        assertEquals(114.0D, simulation.shown.size(), 3.0D);
        // The picture that is visible at this time, not the first one of the chapter
        simulation.engine.seek(1_508_000L, true);
        simulation.shown.clear();
        simulation.run(200);
        assertEquals(simulation.media.getFrameTime(90), simulation.shown.get(0).time());
    }

    @ParameterizedTest
    @CsvSource({"true", "false"})
    void theListenerHearsAboutEveryChange(boolean audio) {
        PlaybackSimulation simulation = create(4, audio, chapter(0.0D, 1.0D, "a"), chapter(2.5D, 0.0D, "b"), chapter(3.0D, 0.0D, "c"));
        simulation.engine.setLoop(true);
        simulation.run(100);
        assertEquals(List.of("a"), pollChanges(simulation));
        simulation.engine.play();
        // Nobody has to look at the video for that
        simulation.rendersPerSecond = 0.0D;
        simulation.runUntil(() -> simulation.loops == 1, 5000);
        simulation.run(200);
        assertEquals(List.of("none", "b", "c", "a"), pollChanges(simulation));
        simulation.engine.seek(2_600_000L, true);
        assertEquals("b", getName(simulation.engine.getChapter()));
        simulation.run(100);
        assertEquals(List.of("b"), pollChanges(simulation));
        // The key frame is in the gap in front of it, so that's where the video goes on
        simulation.engine.pause();
        simulation.engine.seek(2_700_000L, false);
        simulation.run(300);
        assertEquals(2L * SECOND, simulation.engine.getTime());
        assertNull(simulation.engine.getChapter());
        assertEquals(List.of("none"), pollChanges(simulation));
        simulation.engine.setLoop(false);
        simulation.engine.play();
        simulation.runUntil(() -> simulation.ends == 1, 5000);
        assertEquals("c", getName(simulation.engine.getChapter()));
        assertEquals(List.of("b", "c"), pollChanges(simulation));
    }

    @Test
    void buttonsGoFromChapterToChapter() {
        PlaybackSimulation simulation = create(20, false, chapter(2.0D, 0.0D, "a"), chapter(8.0D, 12.0D, "b"), chapter(15.0D, 0.0D, "c"));
        PlaybackEngine engine = simulation.engine;
        assertFalse(engine.seekToNextChapter());
        simulation.run(100);
        assertNull(engine.getChapter());
        // Fast clicks count one after the other, without waiting for any picture
        assertTrue(engine.seekToNextChapter() && engine.seekToNextChapter() && engine.seekToNextChapter());
        assertEquals(15L * SECOND, engine.getTime());
        assertFalse(engine.seekToNextChapter());
        assertEquals(15L * SECOND, engine.getTime());
        assertTrue(engine.seekToPreviousChapter());
        assertEquals(8L * SECOND, engine.getTime());
        engine.seek(11_500_000L, true);
        assertTrue(engine.seekToPreviousChapter());
        assertEquals(8L * SECOND, engine.getTime());
        assertTrue(engine.skipChapter());
        assertEquals(12L * SECOND, engine.getTime());
        assertFalse(engine.skipChapter());
        assertTrue(engine.seekToPreviousChapter() && engine.seekToPreviousChapter() && engine.seekToPreviousChapter() && engine.seekToPreviousChapter());
        assertEquals(0L, engine.getTime());
        engine.seek(16L * SECOND, true);
        engine.setLoop(true);
        assertTrue(engine.seekToNextChapter());
        assertEquals(0L, engine.getTime());
        assertEquals(0, engine.getCompletedCycles());
    }

    @ParameterizedTest
    @CsvSource({"true, true", "true, false", "false, true"})
    void skippingTheLastChapterEndsTheVideo(boolean knownDuration, boolean loop) {
        PlaybackSimulation simulation = create(3, false, chapter(0.0D, 0.0D, "a"), chapter(1.0D, 0.0D, "b"));
        if (!knownDuration) simulation.media.headerDuration = 0L;
        simulation.engine.setLoop(loop);
        simulation.engine.play();
        simulation.engine.seek(1_100_000L, true);
        simulation.run(20);
        assertTrue(simulation.engine.skipChapter());
        simulation.runUntil(() -> (loop ? simulation.loops : simulation.ends) == 1, 1000);
        simulation.shown.clear();
        simulation.run(500);
        // The next loop starts with its first picture
        if (loop) assertTrue(simulation.shown.get(0).time() < 50_000L, "Showed " + simulation.shown.get(0));
        assertEquals(loop ? "a" : "b", getName(simulation.engine.getChapter()));
        // Playing it once told the end, no matter what the file says
        assertEquals(3.0D, simulation.engine.getChapters().get(1).endSeconds(), 1.0E-4D);
        // The skip has nothing to do with what gets shown much later
        simulation.engine.pause();
        simulation.engine.play();
        simulation.run(200);
        simulation.engine.pause();
        simulation.run(100);
        long visible = simulation.getVisibleTime();
        simulation.freeze(PlaybackEngine.IDLE_NANOS / 1.0E6D);
        simulation.run(100);
        simulation.shown.clear();
        simulation.engine.play();
        simulation.run(100);
        assertEquals(visible, simulation.shown.get(0).time(), 1_000.0D);
    }

    @Test
    void jumpsBeforeTheVideoIsLoadedNeverStopItFromLoading() {
        PlaybackSimulation simulation = create(10, true, chapter(0.0D, 0.0D, "a"), chapter(5.0D, 0.0D, "b"));
        simulation.engine.seek(6L * SECOND, true);
        simulation.engine.play();
        simulation.run(300);
        assertEquals(0, simulation.failures);
        assertEquals("b", getName(simulation.engine.getChapter()));
        assertTrue(simulation.engine.isRunning());
    }

    @Test
    void chaptersCanGetDownloadedLater() {
        PlaybackSimulation simulation = create(60, false);
        simulation.media.missingChapters = true;
        simulation.run(1200);
        List<Chapter> none = simulation.engine.getChapters();
        assertTrue(none.isEmpty());
        assertFalse(simulation.engine.seekToPreviousChapter());
        // Even a player that nobody uses has to look for them once in a while
        simulation.freeze(PlaybackEngine.IDLE_NANOS / 1.0E6D);
        simulation.run(100);
        assertEquals(0, simulation.media.openDecoders);
        assertTrue(getWait(simulation) <= SECOND * 1000L);
        simulation.media.chapters = List.of(chapter(0.0D, 0.0D, "a"), chapter(10.0D, 0.0D, "b"));
        simulation.media.missingChapters = false;
        // Also while the video waits for its start
        simulation.run(1200);
        assertEquals(2, simulation.engine.getChapters().size());
        assertEquals(List.of("a"), pollChanges(simulation));
        assertSame(simulation.engine.getChapters(), simulation.engine.getChapters());
        assertEquals(PlaybackWorker.WAIT_FOR_CHANGE, getWait(simulation));
        simulation.media.chapters = List.of();
        simulation.run(1200);
        assertEquals(2, simulation.engine.getChapters().size());
    }

    /**
     * How many nanoseconds the worker thread sleeps if nobody wakes it up.
     */
    private static long getWait(@NotNull PlaybackSimulation simulation) {
        try {
            return simulation.engine.getWorker().work();
        } catch (InterruptedException ex) {
            throw new AssertionError(ex);
        }
    }

    @Test
    void developersCanSetChapters() {
        PlaybackSimulation simulation = create(5, false, chapter(0.0D, 0.0D, "file"));
        simulation.engine.setChapters(List.of(Chapter.of(3.0D, "b"), Chapter.of(1.0D, "a"), Chapter.of(9.0D, "behind the end")));
        assertTrue(simulation.engine.seekToNextChapter());
        simulation.run(500);
        assertEquals(1L * SECOND, simulation.engine.getPictureTime());
        List<Chapter> chapters = simulation.engine.getChapters();
        assertEquals(List.of("a", "b"), chapters.stream().map(ChapterPlaybackTest::getName).toList());
        assertEquals(List.of(1, 2), chapters.stream().map(Chapter::number).toList());
        assertEquals(5.0D, chapters.get(1).endSeconds());
        assertEquals(List.of("a"), pollChanges(simulation));
        simulation.engine.setChapters(List.of());
        simulation.run(100);
        assertEquals(List.of("none"), pollChanges(simulation));
        simulation.engine.setChapters(null);
        simulation.run(100);
        assertEquals(List.of("file"), pollChanges(simulation));
        simulation.engine.close();
        simulation.engine.setChapters(List.of());
        assertFalse(simulation.engine.seekToNextChapter());
        assertEquals(1, simulation.engine.getChapters().size());
    }

}
