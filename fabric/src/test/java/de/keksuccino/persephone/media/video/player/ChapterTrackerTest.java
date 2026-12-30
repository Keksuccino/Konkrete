package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.container.Chapter;
import de.keksuccino.persephone.media.video.container.ChapterType;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChapterTrackerTest {

    private static final long SECOND = 1_000_000L;

    @NotNull
    private static Chapter chapter(int level, double start, double end, @NotNull String name) {
        return new Chapter(0, level, Math.round(start * 1.0E9D), Math.round(end * 1.0E9D), ChapterType.CONTENT, List.of(new Chapter.Name(name, null)));
    }

    /**
     * An act from 10 to 60 seconds with scenes from 10 to 20 and from 30 to 40, and a last part from 70 on.
     */
    @NotNull
    private static ChapterTracker createTracker() {
        ChapterTracker tracker = new ChapterTracker();
        tracker.setDuration(100L * SECOND);
        tracker.setFileChapters(List.of(chapter(0, 10, 60, "act"), chapter(1, 10, 20, "scene 1"), chapter(1, 30, 40, "scene 2"), chapter(0, 70, 100, "end")));
        return tracker;
    }

    @NotNull
    private static String getCurrent(@NotNull ChapterTracker tracker, double seconds) {
        tracker.update(Math.round(seconds * SECOND));
        return (tracker.getCurrent() != null) ? tracker.getCurrent().names().get(0).text() : "none";
    }

    @Test
    void findsTheInnermostChapterInAnyOrder() {
        ChapterTracker tracker = createTracker();
        double[] times = {0, 9.999999, 10, 19.999999, 20, 29, 30, 40, 59.999999, 60, 69, 70, 99.9};
        String[] names = {"none", "none", "scene 1", "scene 1", "act", "act", "scene 2", "act", "act", "none", "none", "end", "end"};
        for (int i = 0; i < times.length; i++) {
            for (int j = 0; j < times.length; j++) {
                assertEquals(names[i], getCurrent(tracker, times[i]));
                assertEquals(names[j], getCurrent(tracker, times[j]));
            }
        }
    }

    @Test
    void onlyTellsRealChanges() {
        ChapterTracker tracker = createTracker();
        assertFalse(tracker.update(0L));
        assertTrue(tracker.update(10L * SECOND));
        assertFalse(tracker.update(11L * SECOND));
        assertFalse(tracker.update(10L * SECOND));
        assertTrue(tracker.update(80L * SECOND));
        // The end of the last chapter moves together with the end of the video
        tracker.setDuration(99L * SECOND);
        assertFalse(tracker.update(80L * SECOND));
        assertEquals(99_000_000_000L, tracker.getCurrent().endNanos());
        tracker.setOwnChapters(List.of(chapter(0, 80, 85, "own")));
        assertTrue(tracker.update(80L * SECOND));
        tracker.setOwnChapters(List.of());
        assertTrue(tracker.isActive());
        assertTrue(tracker.update(80L * SECOND));
        assertNull(tracker.getCurrent());
        assertFalse(tracker.isActive());
        tracker.setOwnChapters(null);
        assertTrue(tracker.update(80L * SECOND));
        assertEquals(4, tracker.getAll().size());
    }

    @Test
    void goesForwardAndBack() {
        ChapterTracker tracker = createTracker();
        assertEquals(10L * SECOND, tracker.findNext(0L));
        assertEquals(30L * SECOND, tracker.findNext(10L * SECOND));
        assertEquals(70L * SECOND, tracker.findNext(69_999_999L));
        assertEquals(ChapterTracker.NOT_FOUND, tracker.findNext(70L * SECOND));

        assertEquals(70L * SECOND, tracker.findPrevious((70L * SECOND) + ChapterTracker.RESTART_TIME + 1L));
        assertEquals(30L * SECOND, tracker.findPrevious((70L * SECOND) + ChapterTracker.RESTART_TIME));
        // Without a chapter at this time, it's the last one that started
        assertEquals(30L * SECOND, tracker.findPrevious(65L * SECOND));
        assertEquals(10L * SECOND, tracker.findPrevious(30L * SECOND));
        // Two chapters start there
        assertEquals(0L, tracker.findPrevious(10L * SECOND));
        assertEquals(0L, tracker.findPrevious(5L * SECOND));
    }

    /**
     * The player has microseconds, so the time of a jump is a bit lower than the start of the chapter.
     */
    @Test
    void aJumpNeverEndsInTheChapterBefore() {
        ChapterTracker tracker = new ChapterTracker();
        List<Chapter> chapters = List.of(chapter(0, 0, 50, "a"), new Chapter(0, 0, 85_930_333_999L, Chapter.UNKNOWN_END, ChapterType.CONTENT, List.of(new Chapter.Name("b", null))));
        tracker.setFileChapters(chapters);
        long time = tracker.findNext(0L);
        assertEquals(85_930_333L, time);
        assertTrue(tracker.update(time));
        assertSame(tracker.getAll().get(1), tracker.getCurrent());
        assertEquals(ChapterTracker.NOT_FOUND, tracker.findNext(time));
        assertEquals(0L, tracker.findPrevious(time));
    }

}
