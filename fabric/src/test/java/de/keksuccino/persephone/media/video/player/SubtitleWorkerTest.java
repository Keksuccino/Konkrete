package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import de.keksuccino.persephone.media.video.player.SubtitleSimulation.Line;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.nio.IntBuffer;
import java.nio.channels.ClosedChannelException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Plays simulated videos with subtitles. In every single frame, {@link SubtitleSimulation} compares all pixels of the subtitles with the ones that belong to the picture on screen.
 */
class SubtitleWorkerTest {

    private static final long SECOND = 1_000_000L;

    private final List<PlaybackSimulation> simulations = new ArrayList<>();

    @NotNull
    private PlaybackSimulation create(double seconds, double framesPerSecond, @NotNull SubtitleSimulation subtitles) {
        PlaybackSimulation simulation = new PlaybackSimulation((int) (seconds * framesPerSecond), framesPerSecond, 24, (int) (seconds * FakeMedia.SAMPLE_RATE));
        this.simulations.add(simulation);
        simulation.showSubtitles(subtitles);
        return simulation;
    }

    @AfterEach
    void closeEverything() {
        for (PlaybackSimulation simulation : this.simulations) {
            simulation.engine.close();
            simulation.subtitleWorker.close();
            simulation.run(5);
            assertTrue(simulation.subtitlesFinished);
            assertEquals(0, simulation.subtitles.openReaders);
        }
    }

    @NotNull
    private static SubtitleSimulation createLines() {
        return new SubtitleSimulation(
                new Line(1, 500_000L, 1_500_000L, 2, 15, 20, 3, false),
                new Line(2, 1_400_000L, 2_010_000L, 5, 10, 10, 3, false),
                new Line(3, 2_500_000L, 3_300_000L, 0, 2, 8, 6, true),
                new Line(4, 2_600_000L, 3_200_000L, 2, 12, 20, 6, false),
                new Line(5, 4_000_000L, 5_000_000L, 0, 0, 40, 20, false));
    }

    @ParameterizedTest
    @CsvSource({"24, 60, 1", "23.976, 144, 1", "60, 60, 1", "24, 24, 1", "60, 30, 1", "60, 45, 1", "60, 24, 1", "60, 20, 1", "60, 13, 1", "50, 40, 1", "30, 20, 1", "24, 10, 1", "60, 30, 2", "5, 60, 1", "0.5, 60, 1", "24, 60, 2", "30, 60, 0.25"})
    void everyFrameHasTheSubtitlesOfItsPicture(double videoFps, double gameFps, double speed) {
        SubtitleSimulation subtitles = createLines();
        PlaybackSimulation simulation = this.create(6.0D, videoFps, subtitles);
        simulation.rendersPerSecond = gameFps;
        simulation.engine.setSpeed(speed);
        // The engine has to know the frame rate of the game first
        simulation.run(3000);
        simulation.engine.play();
        simulation.run(6200.0D / speed);
        assertEquals(VideoPlayerState.ENDED, simulation.engine.getState());
        assertTrue(simulation.subtitleProblems.isEmpty());
        assertEquals(1, subtitles.seeks);
        // Only the very first picture
        assertEquals(1, simulation.surprises);
    }

    @Test
    void aSlowGameOnlyGetsSubtitlesForPicturesThatItCanShow() {
        SubtitleSimulation subtitles = new SubtitleSimulation(new Line(1, 0L, 6_000_000L, 0, 0, 5, 5, true));
        // This takes nearly as long as a picture is visible
        subtitles.drawingNanos = 15_000_000L;
        PlaybackSimulation simulation = this.create(6.0D, 60.0D, subtitles);
        simulation.rendersPerSecond = 15.0D;
        simulation.run(3000);
        simulation.engine.play();
        simulation.run(6200);
        assertTrue(subtitles.draws < (6 * 15 * 2.5D), subtitles.draws + " draws");
    }

    @Test
    void nothingHappensWhileTheSubtitlesStayTheSame() {
        SubtitleSimulation subtitles = createLines();
        PlaybackSimulation simulation = this.create(6.0D, 24.0D, subtitles);
        simulation.engine.play();
        simulation.runUntil(() -> simulation.getVisibleTime() >= 4_100_000L, 5000.0D);
        int draws = subtitles.draws;
        int uploads = subtitles.uploads;
        simulation.runUntil(() -> simulation.getVisibleTime() >= 4_800_000L, 1000.0D);
        assertEquals(draws, subtitles.draws);
        assertEquals(uploads, subtitles.uploads);
        // The moving line has 20 positions, and everything else changes 8 times. The first update only empties the texture
        assertTrue(uploads <= 30, uploads + " uploads");
        assertTrue(subtitles.uploadedPixels < (30 * 200), subtitles.uploadedPixels + " pixels");
    }

    @Test
    void loopsGoOnWithoutReadingAnythingAgain() {
        SubtitleSimulation subtitles = createLines();
        PlaybackSimulation simulation = this.create(6.0D, 24.0D, subtitles);
        simulation.engine.setLoop(true);
        simulation.engine.play();
        simulation.run(6500);
        int reads = subtitles.reads;
        simulation.run(13_000);
        assertEquals(3, simulation.loops);
        assertEquals(1, subtitles.seeks);
        assertEquals(reads, subtitles.reads);
    }

    @Test
    void subtitlesFollowSeeksInBothDirections() {
        Line[] lines = new Line[60];
        for (int i = 0; i < lines.length; i++) lines[i] = new Line(i + 1, i * 2L * SECOND, ((i * 2L) + 3L) * SECOND, i % 10, (i % 2) * 10, 10, 5, (i % 4) == 0);
        SubtitleSimulation subtitles = new SubtitleSimulation(lines);
        PlaybackSimulation simulation = this.create(120.0D, 24.0D, subtitles);
        simulation.engine.play();
        simulation.run(1000);
        // Everything around the current position is there already, and far jumps don't read what's in between
        for (long target : new long[]{3L, 0L, 90L, 91L, 30L, 100L, 5L}) {
            int reads = subtitles.reads;
            simulation.engine.seek(target * SECOND, true);
            simulation.run(1500);
            assertTrue((subtitles.reads - reads) <= 10, (subtitles.reads - reads) + " reads");
            assertEquals((target + 1.0D) * SECOND, simulation.subtitleMoment.position(), 600_000.0D);
        }
        simulation.engine.pause();
        simulation.engine.seek(61L * SECOND, true);
        simulation.run(500);
        assertEquals(61L * SECOND, simulation.subtitleMoment.position(), 50_000.0D);
    }

    @Test
    void linesThatGetDownloadedTooLateAppearAsSoonAsTheyAreThere() {
        SubtitleSimulation subtitles = new SubtitleSimulation(new Line(1, SECOND, 4L * SECOND, 0, 0, 10, 10, false), new Line(2, 5L * SECOND, 6L * SECOND, 0, 0, 10, 10, false));
        subtitles.downloaded = 0L;
        PlaybackSimulation simulation = this.create(8.0D, 24.0D, subtitles);
        simulation.engine.play();
        simulation.run(900);
        subtitles.downloaded = SECOND;
        // From here on, every frame has to be right again
        simulation.run(3000);
        subtitles.downloaded = 8L * SECOND;
        simulation.run(3000);
        assertTrue(subtitles.uploads >= 4);
    }

    @Test
    void aFullSinkOnlyDelaysTheSubtitles() {
        SubtitleSimulation subtitles = createLines();
        subtitles.memory = 1;
        subtitles.inTime = false;
        PlaybackSimulation simulation = this.create(6.0D, 24.0D, subtitles);
        simulation.engine.play();
        for (int i = 0; i < 20; i++) {
            simulation.engine.seek((i * 700_000L) % (5L * SECOND), true);
            simulation.engine.play();
            simulation.run(200);
            simulation.engine.pause();
            simulation.run(100);
            subtitles.check(simulation.subtitleMoment.position());
        }
        assertTrue(simulation.subtitleProblems.isEmpty());
    }

    @Test
    void subtitlesThatTakeTooLongLeaveOutMomentsButAreRightWhenTheVideoStops() {
        SubtitleSimulation subtitles = createLines();
        subtitles.drawingNanos = 60_000_000L;
        subtitles.inTime = false;
        PlaybackSimulation simulation = this.create(6.0D, 24.0D, subtitles);
        for (int i = 0; i < 30; i++) {
            simulation.engine.seek((i * 370_000L) % (6L * SECOND), true);
            if ((i % 3) > 0) simulation.engine.play();
            simulation.run(20 + (i * 13));
            subtitles.canvas = SubtitleSimulation.createCanvas(i % 3);
            simulation.run((i % 7) * 40);
            simulation.engine.pause();
            simulation.run(400);
            subtitles.check(simulation.subtitleMoment.position());
        }
    }

    @Test
    void newSubtitlesReplaceTheOldOnes() {
        SubtitleSimulation subtitles = createLines();
        PlaybackSimulation simulation = this.create(6.0D, 24.0D, subtitles);
        simulation.engine.play();
        simulation.run(1200);
        assertEquals(1, subtitles.openings);
        simulation.subtitleWorker.show(subtitles::open, 0L, false);
        // The same lines again, so there must not be a single frame without them
        simulation.run(1000);
        assertEquals(2, subtitles.openings);
        assertEquals(1, subtitles.openReaders);
    }

    @Test
    void subtitlesThatNobodySeesGetFreedAndComeBack() {
        SubtitleSimulation subtitles = createLines();
        PlaybackSimulation simulation = this.create(6.0D, 24.0D, subtitles);
        simulation.engine.setLoop(true);
        simulation.engine.play();
        simulation.run(1000);
        simulation.rendersPerSecond = 0.0D;
        simulation.run(40_000);
        assertEquals(0, subtitles.openReaders);
        simulation.rendersPerSecond = 60.0D;
        simulation.run(6000);
        assertEquals(1, subtitles.openReaders);
        assertEquals(2, subtitles.openings);
    }

    @Test
    void otherSubtitlesRemoveTheOldOnesBeforeTheyAreReady() {
        SubtitleSimulation subtitles = createLines();
        subtitles.inTime = false;
        PlaybackSimulation simulation = this.create(6.0D, 24.0D, subtitles);
        simulation.engine.play();
        simulation.run(900);
        subtitles.check(simulation.subtitleMoment.position());
        // Opening these ones waits for a download
        subtitles.downloaded = -1L;
        simulation.subtitleWorker.show(subtitles::open, 0L, true);
        simulation.run(50);
        subtitles.check(0L);
        subtitles.downloaded = Long.MAX_VALUE;
        simulation.run(50);
        subtitles.check(simulation.subtitleMoment.position());
    }

    @Test
    void subtitlesOfAPausedVideoComeBackRightAway() {
        SubtitleSimulation subtitles = createLines();
        subtitles.inTime = false;
        PlaybackSimulation simulation = this.create(6.0D, 24.0D, subtitles);
        simulation.engine.play();
        simulation.run(1200);
        // The player frees its other pictures after a while, so from then on every request is the same
        simulation.engine.pause();
        simulation.run(35_000);
        simulation.rendersPerSecond = 0.0D;
        simulation.run(40_000);
        assertEquals(0, subtitles.openReaders);
        simulation.rendersPerSecond = 60.0D;
        simulation.run(100);
        subtitles.check(simulation.subtitleMoment.position());
        assertEquals(1, subtitles.openReaders);
    }

    @Test
    void subtitlesThatGetTurnedOffDisappearAndCostNothing() {
        SubtitleSimulation subtitles = createLines();
        subtitles.inTime = false;
        PlaybackSimulation simulation = this.create(6.0D, 24.0D, subtitles);
        simulation.engine.play();
        simulation.run(1200);
        simulation.subtitleWorker.show(null, 0L, false);
        simulation.run(50);
        subtitles.check(0L);
        assertEquals(0, subtitles.openReaders);
        int draws = subtitles.draws;
        simulation.run(2000);
        assertEquals(draws, subtitles.draws);
        // They come back at the position of the video, and not at the one where they got turned off
        int seeks = subtitles.seeks;
        simulation.subtitleWorker.show(subtitles.opener, 0L, false);
        simulation.run(100);
        subtitles.check(simulation.subtitleMoment.position());
        assertEquals(seeks + 1, subtitles.seeks);
    }

    @Test
    void theOffsetMovesTheLinesWithoutOpeningThemAgain() {
        SubtitleSimulation subtitles = createLines();
        PlaybackSimulation simulation = this.create(6.0D, 24.0D, subtitles);
        simulation.engine.play();
        for (long offset : new long[]{700_000L, 2_000_000L, -500_000L, 0L}) {
            simulation.run(600);
            subtitles.inTime = false;
            subtitles.offset = offset;
            simulation.subtitleWorker.show(subtitles.opener, offset, false);
            simulation.run(100);
            // From here on, every frame has to be right again
            subtitles.inTime = true;
        }
        simulation.engine.pause();
        simulation.run(600);
        assertEquals(1, subtitles.openings);
        assertTrue(simulation.subtitleProblems.isEmpty());
    }

    /**
     * Opening the subtitles, reading the next packets and going to another position all have to wait for the download without an error. The subtitles are 3 seconds ahead of the video here, like with
     * a negative delay, so they need parts of the file that the video doesn't need yet.
     */
    @Test
    void subtitlesWaitForTheDownloadOfEverythingTheyNeed() {
        SubtitleSimulation subtitles = createLines();
        subtitles.inTime = false;
        subtitles.offset = 3_000_000L;
        subtitles.downloaded = -1L;
        PlaybackSimulation simulation = this.create(6.0D, 24.0D, subtitles);
        simulation.engine.play();
        simulation.run(500);
        assertEquals(0, subtitles.openings);
        subtitles.downloaded = 2_000_000L;
        simulation.run(500);
        assertEquals(1, subtitles.openings);
        assertEquals(0, subtitles.seeks);
        simulation.engine.pause();
        // A line ends right after this picture
        simulation.engine.seek(1_970_000L, true);
        simulation.run(500);
        subtitles.downloaded = 6_000_000L;
        simulation.run(100);
        assertEquals(1_958_333.0D, simulation.subtitleMoment.position(), 10.0D);
        subtitles.check(simulation.subtitleMoment.position() + subtitles.offset);
        assertEquals(1, subtitles.openings);
        assertTrue(simulation.subtitleProblems.isEmpty());
    }

    /**
     * If the file of the video gets closed or can't get read anymore, the known lines stay visible and the subtitles don't report a problem. The video itself notices it a bit later and reports it.
     */
    @Test
    void knownLinesStayWhenTheRestCanNotGetRead() {
        SubtitleSimulation subtitles = new SubtitleSimulation(new Line(1, 4L * SECOND, 8L * SECOND, 0, 0, 10, 10, true), new Line(2, 15L * SECOND, 16L * SECOND, 0, 0, 10, 10, false), new Line(3, 18L * SECOND, 19L * SECOND, 0, 0, 10, 10, false));
        PlaybackSimulation simulation = this.create(20.0D, 24.0D, subtitles);
        simulation.engine.play();
        simulation.run(4500);
        subtitles.readingProblem = new ClosedChannelException();
        int reads = subtitles.reads;
        simulation.run(12_500);
        assertEquals(reads + 1, subtitles.reads);
        assertTrue(simulation.subtitleProblems.isEmpty());
        assertEquals(1, subtitles.openReaders);
    }

    @Test
    void brokenSubtitlesDisappearAndTheVideoGoesOn() {
        SubtitleSimulation subtitles = createLines();
        PlaybackSimulation simulation = this.create(6.0D, 24.0D, subtitles);
        simulation.engine.play();
        simulation.run(1000);
        subtitles.drawingProblem = new IllegalStateException("test");
        simulation.run(1000);
        assertEquals(List.of(subtitles.drawingProblem), simulation.subtitleProblems);
        assertEquals(0, subtitles.openReaders);
        assertEquals(VideoPlayerState.PLAYING, simulation.engine.getState());
        int draws = subtitles.draws;
        simulation.run(1000);
        assertEquals(draws, subtitles.draws);
    }

    @Test
    void randomCommandsNeverShowWrongSubtitles() {
        Random random = new Random(7L);
        for (int round = 0; round < 30; round++) {
            SubtitleSimulation subtitles = createLines();
            subtitles.packets = random.nextInt(4) > 0;
            PlaybackSimulation simulation = this.create(6.0D, (random.nextInt(3) == 0) ? 7.0D : 24.0D, subtitles);
            simulation.engine.play();
            for (int i = 0; i < 40; i++) {
                switch (random.nextInt(10)) {
                    case 0, 1 -> simulation.engine.play();
                    case 2 -> simulation.engine.pause();
                    case 3 -> simulation.engine.seek(random.nextLong(6L * SECOND), true);
                    case 4 -> simulation.engine.seek(random.nextLong(6L * SECOND), false);
                    case 5 -> simulation.engine.setLoop(random.nextBoolean());
                    case 6 -> simulation.engine.setSpeed(0.25D + (random.nextDouble() * 1.75D));
                    case 7 -> simulation.engine.stepForward();
                    case 8 -> subtitles.canvas = SubtitleSimulation.createCanvas(random.nextInt(3));
                    default -> simulation.engine.stop();
                }
                simulation.run(random.nextInt(5) * random.nextInt(100));
            }
            assertTrue(simulation.subtitleProblems.isEmpty());
        }
    }

    @Test
    void theReaderNeverJumpsBetweenTheEndAndTheStartOfALoop() {
        SubtitleSimulation subtitles = new SubtitleSimulation(new Line(1, 0L, 2L * SECOND, 0, 0, 10, 10, false), new Line(2, SECOND, 2L * SECOND, 0, 10, 10, 10, true), new Line(3, 79L * SECOND, 80L * SECOND, 0, 0, 10, 10, true));
        PlaybackSimulation simulation = this.create(80.0D, 24.0D, subtitles);
        simulation.engine.setLoop(true);
        simulation.engine.seek(77L * SECOND, true);
        simulation.engine.play();
        simulation.run(6000);
        assertEquals(1, simulation.loops);
        assertEquals(2, subtitles.seeks);
    }

    @Test
    void longVideosDoNotKeepAllPackets() {
        Line[] lines = new Line[120];
        for (int i = 0; i < lines.length; i++) lines[i] = new Line(i + 1, i * 7L * SECOND, ((i * 7L) + 9L) * SECOND, i % 10, (i % 2) * 10, 10, 5, false);
        SubtitleSimulation subtitles = new SubtitleSimulation(lines);
        PlaybackSimulation simulation = this.create(840.0D, 5.0D, subtitles);
        simulation.engine.setLoop(true);
        simulation.engine.play();
        simulation.run(800_000);
        // Many at once and not one by one
        assertTrue((subtitles.discards > 1) && (subtitles.discards < 10), subtitles.discards + " times");
        assertTrue(subtitles.keptLines < 40, subtitles.keptLines + " lines");
        assertEquals(1, subtitles.seeks);
        // Short jumps back don't have to read anything
        int reads = subtitles.reads;
        simulation.engine.seek(700L * SECOND, true);
        simulation.run(2000);
        assertEquals(1, subtitles.seeks);
        assertEquals(reads, subtitles.reads);
        // What is missing gets read again, also in the next loop
        simulation.engine.seek(20L * SECOND, true);
        simulation.run(3000);
        assertEquals(2, subtitles.seeks);
        simulation.engine.seek(820L * SECOND, true);
        simulation.run(30_000);
        assertEquals(1, simulation.loops);
        assertEquals(4, subtitles.seeks);
    }

    // -------- Updates --------

    /**
     * After a seek, the old picture stays until the first new one is there. Subtitles that are ready before that must not get lost, no matter how little memory is left.
     */
    @Test
    void subtitlesOfTheNextSeekWaitForItsPictureEvenIfTheMemoryIsFull() {
        SubtitleQueue<Integer> queue = new SubtitleQueue<>();
        SubtitleUpdate update = new SubtitleUpdate(SubtitleSimulation.createCanvas(0), false, List.of(new SubtitleUpdate.Region(0, 0, 1, 1)), List.of());
        queue.add(new SubtitleMoment(1, 500L, 500L), update, 0);
        queue.add(new SubtitleMoment(2, 0L, 0L), update, 1);
        queue.add(new SubtitleMoment(3, 100L, 100L), update, 2);
        queue.add(new SubtitleMoment(3, 200L, 200L), update, 3);
        assertEquals(List.of(), takeDue(queue, new SubtitleMoment(1, 400L, 400L), true));
        assertEquals(List.of(0, 1, 2), takeDue(queue, new SubtitleMoment(3, 100L, 100L), false));
        // What waits for a moment before the last seek only takes away memory
        assertEquals(List.of(), takeDue(queue, new SubtitleMoment(4, 100L, 100L), false));
        assertEquals(List.of(3), takeDue(queue, new SubtitleMoment(4, 100L, 100L), true));
    }

    @NotNull
    private static List<Integer> takeDue(@NotNull SubtitleQueue<Integer> queue, @NotNull SubtitleMoment current, boolean full) {
        return queue.takeDue(current, full, memory -> {}).stream().map(SubtitleQueue.Entry::memory).toList();
    }

    /**
     * Applies random changes and checks that only the regions of the updates are different.
     */
    @Test
    void updatesContainExactlyWhatChanges() {
        Random random = new Random(3L);
        SubtitleCanvas canvas = SubtitleSimulation.createCanvas(0);
        List<SubtitleImage> images = List.of();
        int[] texture = new int[canvas.width() * canvas.height()];
        for (int round = 0; round < 3000; round++) {
            List<SubtitleImage> newImages = new ArrayList<>();
            for (SubtitleImage image : images) if (random.nextBoolean()) newImages.add(image);
            for (int i = random.nextInt(4); i > 0; i--) {
                int width = 1 + random.nextInt(12);
                int height = 1 + random.nextInt(8);
                int[] pixels = new int[(width * height) + random.nextInt(3)];
                for (int j = 0; j < pixels.length; j++) pixels[j] = 1 + random.nextInt(1000);
                SubtitleImage image = new SubtitleImage(random.nextInt(canvas.width() - width + 1), random.nextInt(canvas.height() - height + 1), width, height, pixels);
                if (newImages.stream().noneMatch(other -> SubtitleUpdate.Region.of(other).overlaps(SubtitleUpdate.Region.of(image)))) newImages.add(image);
            }
            boolean complete = random.nextInt(20) == 0;
            SubtitleUpdate update = SubtitleUpdate.create(canvas, complete, images, newImages);
            if (complete) texture = new int[texture.length];
            int[] pixels = new int[update.getSize()];
            update.write(newImages, IntBuffer.wrap(pixels));
            int position = 0;
            for (int i = 0; i < update.regions().size(); i++) {
                SubtitleUpdate.Region region = update.regions().get(i);
                for (int j = 0; j < i; j++) assertFalse(region.overlaps(update.regions().get(j)));
                for (int y = 0; y < region.height(); y++, position += region.width()) System.arraycopy(pixels, position, texture, ((region.y() + y) * canvas.width()) + region.x(), region.width());
            }
            int[] expected = new int[texture.length];
            for (SubtitleImage image : newImages) {
                for (int y = 0; y < image.height(); y++) System.arraycopy(image.pixels(), y * image.width(), expected, ((image.y() + y) * canvas.width()) + image.x(), image.width());
            }
            assertArrayEquals(expected, texture);
            if (!complete && newImages.equals(images)) assertTrue(update.isEmpty());
            images = newImages;
        }
    }

}
