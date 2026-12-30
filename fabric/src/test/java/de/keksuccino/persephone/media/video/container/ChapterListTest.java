package de.keksuccino.persephone.media.video.container;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChapterListTest {

    private static final long SECOND = 1_000_000_000L;
    private static final double OPEN = -1.0;

    /**
     * @param end In seconds, or {@link #OPEN}.
     */
    private static Chapter chapter(int level, double start, double end, String name) {
        List<Chapter.Name> names = (name == null) ? List.of() : List.of(new Chapter.Name(name, null));
        return new Chapter(0, level, Math.round(start * SECOND), (end == OPEN) ? Chapter.UNKNOWN_END : Math.round(end * SECOND), ChapterType.CONTENT, names);
    }

    private static List<String> arrange(double duration, Chapter... chapters) {
        List<Chapter> result = new ChapterList().update(List.of(chapters), Math.round(duration * SECOND));
        for (int i = 0; i < result.size(); i++) assertEquals(i + 1, result.get(i).number());
        return result.stream().map(ChapterListTest::describe).toList();
    }

    private static String describe(Chapter chapter) {
        String name = chapter.names().isEmpty() ? "" : " " + chapter.names().get(0).text();
        return ">".repeat(chapter.level()) + chapter.startSeconds() + "-" + chapter.endSeconds() + name;
    }

    @Test
    void chaptersWithoutAnEndGoOnUntilTheNextOne() {
        assertEquals(List.of("0.0-10.0 a", "10.0-20.0 b", "20.0-60.0"), arrange(60, chapter(0, 0, OPEN, "a"), chapter(0, 10, OPEN, "b"), chapter(0, 20, OPEN, null)));
        assertEquals(List.of("5.0-Infinity a"), arrange(0, chapter(0, 5, OPEN, "a")));
        // An end that isn't behind the start is no end
        assertEquals(List.of("0.0-10.0 a", "10.0-60.0 b"), arrange(60, chapter(0, 0, 0, "a"), chapter(0, 10, 5, "b")));
    }

    @Test
    void onlyRealGapsStay() {
        assertEquals(List.of("0.0-10.0 a", "15.0-20.0 b", "20.0-60.0 c"), arrange(60, chapter(0, 0, 10, "a"), chapter(0, 15, 19.9, "b"), chapter(0, 20, 59.96, "c")));
    }

    @Test
    void sortsAndCutsWhatOverlaps() {
        assertEquals(List.of("0.0-10.0 a", "10.0-30.0 b", "30.0-40.0 c"), arrange(60, chapter(0, 30, 40, "c"), chapter(0, 0, 60, "a"), chapter(0, 10, 45, "b")));
    }

    @Test
    void ofSeveralWithTheSameStartOneStaysWithEverythingTheyKnow() {
        assertEquals(List.of("0.0-10.0 a", "10.0-20.0 b"), arrange(60, chapter(0, 0, OPEN, null), chapter(0, 10, 20, null), chapter(0, 0, OPEN, "a"), chapter(0, 10, OPEN, "b"), chapter(0, 10, OPEN, "c")));
    }

    @Test
    void onlyKeepsWhatIsInsideOfTheVideo() {
        // Times below 0 are in front of the start. The last one that started there still runs
        assertEquals(List.of("0.0-10.0 b", "10.0-60.0 c"), arrange(60, chapter(0, -20, OPEN, "a"), chapter(0, -5, OPEN, "b"), chapter(0, 10, OPEN, "c"), chapter(0, 60, OPEN, "d"), chapter(0, 1.0E9, OPEN, "e")));
        assertEquals(List.of("10.0-60.0 b"), arrange(60, chapter(0, -20, -5, "a"), chapter(0, 10, OPEN, "b")));
        assertEquals(List.of(), arrange(60, chapter(0, 70, 80, "a")));
    }

    @Test
    void chaptersInsideOfOthersNeverLeaveThem() {
        assertEquals(List.of("0.0-30.0 a", ">0.0-10.0 a1", ">10.0-30.0 a2", ">>12.0-20.0 deep", "30.0-60.0 b", ">40.0-50.0 b1"), arrange(60,
                chapter(0, 0, OPEN, "a"), chapter(1, 10, OPEN, "a2"), chapter(5, 12, 20, "deep"), chapter(1, 0, OPEN, "a1"), chapter(0, 30, OPEN, "b"), chapter(1, 40, 50, "b1")));
        // The end of the outer one can't be right if something inside starts later
        assertEquals(List.of("0.0-60.0 a", ">20.0-60.0 a1"), arrange(60, chapter(0, 0, 10, "a"), chapter(1, 20, OPEN, "a1")));
        // Without a chapter around it, there is no higher level
        assertEquals(List.of("0.0-60.0 a"), arrange(60, chapter(3, 0, OPEN, "a")));
    }

    @Test
    void innerChaptersHaveTheTypeOfTheOuterOne() {
        Chapter credits = new Chapter(0, 0, 0, Chapter.UNKNOWN_END, ChapterType.END_CREDITS, List.of());
        List<Chapter> chapters = new ChapterList().update(List.of(credits, chapter(1, 5, OPEN, "song"), chapter(0, 10, OPEN, "scene")), 0);
        assertEquals(List.of(ChapterType.END_CREDITS, ChapterType.END_CREDITS, ChapterType.CONTENT), chapters.stream().map(Chapter::type).toList());
    }

    @Test
    void namesAreOneLineOfText() {
        assertEquals(List.of("0.0-10.0 a b", "10.0-60.0"), arrange(60, chapter(0, 0, OPEN, " a\r\n\0b\t"), chapter(0, 10, OPEN, " \n ")));
        assertTrue(arrange(60, chapter(0, 0, OPEN, "x\uD83D\uDE00".repeat(100_000))).get(0).length() < 2000);
    }

    @Test
    void givesTheSameListAgainUntilSomethingChanges() {
        ChapterList list = new ChapterList();
        List<Chapter> source = List.of(chapter(0, 0, OPEN, "a"), chapter(0, 10, OPEN, "b"));
        List<Chapter> chapters = list.update(source, 60 * SECOND);
        assertSame(chapters, list.update(new ArrayList<>(source), 60 * SECOND));
        assertSame(chapters, list.update(chapters, 60 * SECOND));
        assertEquals(5 * SECOND, list.update(source, 5 * SECOND).get(0).endNanos());
    }

    /**
     * Checks everything that {@link Chapter} promises about the chapters of a list.
     */
    @Test
    void theResultIsAlwaysValid() {
        Random random = new Random(7);
        for (int round = 0; round < 300; round++) {
            List<Chapter> chapters = new ArrayList<>();
            // Small numbers, so many times are equal. Some rounds have way too many chapters
            int count = (round % 50 == 0) ? 20_000 : random.nextInt(30);
            for (int i = 0; i < count; i++) chapters.add(chapter(random.nextInt(12) - 1, random.nextInt(60) - 10, random.nextBoolean() ? OPEN : random.nextInt(70), null));
            if (random.nextInt(5) == 0) chapters.add(new Chapter(0, 0, Long.MAX_VALUE, Long.MIN_VALUE, ChapterType.CONTENT, List.of()));
            long duration = random.nextInt(3) * 20 * SECOND;
            List<Chapter> result = new ChapterList().update(chapters, duration);
            assertTrue(result.size() <= ChapterList.MAX_CHAPTERS);
            long[] ends = new long[ChapterList.MAX_LEVELS + 1];
            ends[0] = (duration > 0) ? duration : Chapter.UNKNOWN_END;
            long[] free = new long[ChapterList.MAX_LEVELS + 1];
            int lastLevel = -1;
            for (Chapter chapter : result) {
                int level = chapter.level();
                assertTrue(level <= lastLevel + 1 && level < ChapterList.MAX_LEVELS);
                assertTrue(chapter.startNanos() >= free[level] && chapter.startNanos() < chapter.endNanos() && chapter.endNanos() <= ends[level]);
                free[level] = chapter.endNanos();
                free[level + 1] = chapter.startNanos();
                ends[level + 1] = chapter.endNanos();
                lastLevel = level;
            }
        }
    }

}
