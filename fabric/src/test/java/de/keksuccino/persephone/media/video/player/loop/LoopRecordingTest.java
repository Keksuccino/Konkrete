package de.keksuccino.persephone.media.video.player.loop;

import de.keksuccino.persephone.media.video.av1.Av1Decoder;
import de.keksuccino.persephone.media.video.av1.Av1Sample;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.decoder.VideoSample;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import de.keksuccino.persephone.media.video.decoder.grain.FilmGrainParams;
import de.keksuccino.persephone.media.video.vp8.Vp8Decoder;
import de.keksuccino.persephone.media.video.vp8.Vp8Sample;
import de.keksuccino.persephone.media.video.vp9.Vp9Decoder;
import de.keksuccino.persephone.media.video.vp9.Vp9Sample;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Records small videos and makes their pictures again.
 */
class LoopRecordingTest {

    private static final long INTERVAL = 40_000L;

    private final LoopMemory memory = new LoopMemory(32L << 20);
    private final FramePool<VideoFrame> pool = new FramePool<>(CountedFrame::new, 64);
    private int usedFrames;
    private final List<DecodedPicture> pictures = new ArrayList<>();

    /** Nothing may keep a frame of the decoder or a part of the memory at the end. */
    @AfterEach
    void everythingIsFree() {
        assertEquals(0L, this.memory.getUsed());
        assertEquals(this.pictures.size(), this.usedFrames);
        for (DecodedPicture picture : this.pictures) picture.release();
        assertEquals(0, this.usedFrames);
    }

    @ParameterizedTest
    @CsvSource({"8, 3, 1, 1, 200, 120", "8, 3, 1, 1, 33, 17", "8, 3, 0, 0, 1, 1", "8, 1, 1, 1, 100, 50", "10, 3, 1, 1, 200, 120", "10, 3, 1, 0, 51, 35", "12, 3, 0, 0, 77, 9", "12, 3, 0, 1, 35, 51"})
    void makesExactlyTheSamePictures(int bitDepth, int planes, int shiftX, int shiftY, int width, int height) {
        this.createVideo(new PixelFormat(bitDepth, planes, shiftX, shiftY), width, height, 12);
        LoopRecording recording = this.record(12);
        assertEquals(12, recording.getPictureCount());
        LoopReplay replay = new LoopReplay(recording);
        for (int i = 0; i < 30; i++) {
            assertTrue(replay.goTo(i % 12));
            this.check(replay, i % 12);
        }
        // Jumps in both directions, with one step per call
        Random random = new Random(3L);
        int current = 29 % 12;
        for (int i = 0; i < 30; i++) {
            int target = random.nextInt(12);
            int steps = (target >= current) ? (target - current) : (target + 1);
            for (int step = 1; step < steps; step++) assertFalse(replay.goTo(target));
            assertTrue(replay.goTo(target));
            this.check(replay, target);
            current = target;
        }
        replay.close();
        // The recording stays, and another replay can use it
        LoopReplay second = new LoopReplay(recording);
        assertTrue(second.goTo(0));
        this.check(second, 0);
        second.close();
        recording.free();
        recording.free();
    }

    /**
     * Every loop of a real video needs the checksum that the decoder has to have too.
     */
    @Test
    void playsRealVideosWithoutTheirDecoder() throws Exception {
        this.checkRealVideo(new Av1Decoder(), Av1Sample.SCREEN);
        this.checkRealVideo(new Vp9Decoder(), Vp9Sample.INTER);
        this.checkRealVideo(new Vp8Decoder(), Vp8Sample.INTER);
    }

    private void checkRealVideo(@NotNull VideoDecoder decoder, @NotNull VideoSample sample) throws Exception {
        LoopRecorder recorder = new LoopRecorder(this.memory, 0L, 0L);
        try (decoder) {
            for (byte[] packet : sample.packets()) decoder.submit(packet, 0, packet.length, 0L);
            long time = 0L;
            for (DecodedPicture picture = decoder.await(10_000L); picture != null; picture = decoder.await(10_000L)) {
                assertTrue(record(recorder, picture, time));
                picture.release();
                time += INTERVAL;
            }
        }
        LoopRecording recording = recorder.finish();
        assertNotNull(recording);
        assertEquals(sample.pictures(), recording.getPictureCount());
        LoopReplay replay = new LoopReplay(recording);
        for (int loop = 0; loop < 3; loop++) {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            for (int i = 0; i < sample.pictures(); i++) {
                assertTrue(replay.goTo(i));
                DecodedPicture picture = replay.createPicture(0L);
                for (int plane = 0; plane < picture.frame.format.numPlanes(); plane++) digest.update(picture.copyPlane(plane));
                picture.release();
            }
            assertEquals(sample.md5(), HexFormat.of().formatHex(digest.digest()));
        }
        replay.close();
        recording.free();
    }

    @Test
    void returnedPicturesNeverChange() {
        this.createVideo(PixelFormat.YUV_420_8, 64, 64, 6);
        LoopRecording recording = this.record(6);
        LoopReplay replay = new LoopReplay(recording);
        List<DecodedPicture> shown = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            replay.goTo(i);
            shown.add(replay.createPicture(i));
        }
        replay.goTo(0);
        replay.close();
        recording.free();
        for (int i = 0; i < 6; i++) {
            assertEquals(i, shown.get(i).timestamp);
            assertSamePixels(this.pictures.get(i), shown.get(i), i);
            shown.get(i).release();
        }
    }

    @Test
    void findsPicturesByTime() {
        this.createVideo(PixelFormat.YUV_420_8, 16, 16, 5);
        LoopRecording recording = this.record(5);
        assertEquals(0, recording.findPicture(-1L));
        for (int i = 0; i < 5; i++) {
            assertEquals(i * INTERVAL, recording.getTime(i));
            assertEquals(i, recording.findPicture(i * INTERVAL));
            assertEquals(i, recording.findPicture(((i + 1) * INTERVAL) - 1L));
        }
        assertEquals(4, recording.findPicture(Long.MAX_VALUE));
        recording.free();
    }

    @Test
    void refusesVideosThatChange() {
        this.createVideo(PixelFormat.YUV_420_8, 64, 64, 1);
        this.createVideo(PixelFormat.YUV_420_8, 64, 48, 1);
        this.createVideo(new PixelFormat(10, 3, 1, 1), 64, 64, 1);
        for (int other = 1; other < 3; other++) {
            LoopRecorder recorder = new LoopRecorder(this.memory, 0L, 0L);
            assertTrue(record(recorder, this.pictures.get(0), 0L));
            assertFalse(record(recorder, this.pictures.get(other), INTERVAL));
            assertFalse(record(recorder, this.pictures.get(0), 2L * INTERVAL));
            assertNull(recorder.finish());
        }
        // Times that go back would make it impossible to find a picture
        LoopRecorder recorder = new LoopRecorder(this.memory, 0L, 0L);
        assertTrue(record(recorder, this.pictures.get(0), INTERVAL));
        assertFalse(record(recorder, this.pictures.get(0), INTERVAL));
        assertNull(recorder.finish());
    }

    @Test
    void stopsWithoutMemory() {
        this.createVideo(PixelFormat.YUV_420_8, 640, 480, 2);
        LoopMemory small = new LoopMemory(1L << 20);
        LoopRecorder recorder = new LoopRecorder(small, 0L, 0L);
        int added = 0;
        while (record(recorder, this.pictures.get(added % 2), added * INTERVAL)) added++;
        assertTrue(added > 0);
        assertEquals(0L, small.getUsed());
        assertNull(recorder.finish());
        assertFalse(recorder.isWorthAnotherTry());
        assertFalse(record(new LoopRecorder(new LoopMemory(0L), 0L, 0L), this.pictures.get(0), 0L));
    }

    /** The memory is enough for one of the videos, but not for both. */
    @ParameterizedTest
    @ValueSource(longs = {0L, 1000L * INTERVAL})
    void onlyVideosThatFitAloneAreWorthAnotherTry(long duration) {
        this.createVideo(PixelFormat.YUV_420_8, 640, 480, 2);
        LoopMemory memory = new LoopMemory(8L << 20);
        LoopRecorder other = new LoopRecorder(memory, 0L, 0L);
        for (int i = 0; memory.getAvailable() > (1L << 20); i++) assertTrue(record(other, this.pictures.get(i % 2), i * INTERVAL));
        LoopRecorder recorder = new LoopRecorder(memory, 0L, (duration == 0L) ? 0L : (8L * INTERVAL));
        for (int i = 0; record(recorder, this.pictures.get(i % 2), i * INTERVAL); i++) assertTrue(i < 8);
        assertTrue(recorder.isWorthAnotherTry());
        other.cancel();
        // This one is far too long, no matter what the others do
        recorder = new LoopRecorder(memory, 0L, duration);
        for (int i = 0; record(recorder, this.pictures.get(i % 2), i * INTERVAL); i++) assertTrue(i < 100);
        assertFalse(recorder.isWorthAnotherTry());
        assertEquals(0L, memory.getUsed());
    }

    /** Every row of blocks has to fit into a single array. */
    @Test
    void refusesVideosThatAreTooWide() {
        this.createVideo(new PixelFormat(10, 1, 1, 1), 20_000, 8, 1);
        LoopRecorder recorder = new LoopRecorder(this.memory, 0L, 0L);
        assertFalse(record(recorder, this.pictures.get(0), 0L));
        assertFalse(recorder.isWorthAnotherTry());
    }

    /**
     * Long videos would only fill the memory for nothing. A short one with the same pictures fits.
     */
    @Test
    void noticesEarlyThatAVideoIsTooLong() {
        this.createVideo(PixelFormat.YUV_420_8, 320, 240, 2);
        LoopMemory memory = new LoopMemory(16L << 20);
        LoopRecorder recorder = new LoopRecorder(memory, 0L, 600_000_000L);
        long time = 0L;
        long used = 0L;
        for (int i = 0; record(recorder, this.pictures.get(i % 2), time); i++, time += INTERVAL) used = memory.getUsed();
        // The memory is enough for 200 of the 15000 pictures
        assertTrue(time <= (5L * INTERVAL), "after " + time);
        assertTrue(used < (2L << 20), "used " + used);
        assertEquals(0L, memory.getUsed());
        recorder = new LoopRecorder(memory, 0L, 80L * INTERVAL);
        for (int i = 0; i < 80; i++) assertTrue(record(recorder, this.pictures.get(i % 2), i * INTERVAL));
        LoopRecording recording = recorder.finish();
        assertNotNull(recording);
        recording.free();
        assertEquals(0L, memory.getUsed());
    }

    /**
     * Only the first quarter of the video moves. The estimate is four times too large then, but the video fits.
     */
    @Test
    void doesNotGiveUpBecauseOfAWildStart() {
        this.createVideo(PixelFormat.YUV_420_8, 320, 240, 2);
        LoopRecorder recorder = new LoopRecorder(this.memory, 0L, 0L);
        for (int i = 0; i < 40; i++) record(recorder, this.pictures.get((i < 10) ? (i % 2) : 0), i * INTERVAL);
        LoopMemory exact = new LoopMemory(this.memory.getUsed());
        recorder.cancel();
        recorder = new LoopRecorder(exact, 0L, 40L * INTERVAL);
        for (int i = 0; i < 40; i++) assertTrue(record(recorder, this.pictures.get((i < 10) ? (i % 2) : 0), i * INTERVAL), "picture " + i);
        recorder.cancel();
    }

    @Test
    void cancellingFreesEverything() {
        this.createVideo(PixelFormat.YUV_420_8, 64, 64, 2);
        LoopRecorder recorder = new LoopRecorder(this.memory, 0L, 0L);
        recorder.cancel();
        recorder.cancel();
        assertNull(recorder.finish());
        recorder = new LoopRecorder(this.memory, 0L, 0L);
        record(recorder, this.pictures.get(0), 0L);
        record(recorder, this.pictures.get(1), INTERVAL);
        assertTrue(this.memory.getUsed() > 0L);
        recorder.cancel();
        assertEquals(0L, this.memory.getUsed());
        assertFalse(record(recorder, this.pictures.get(0), 2L * INTERVAL));
        assertNull(recorder.finish());
    }

    /** Pictures only get recorded when somebody has time for it. Until then, their frames must not get used for something else. */
    @Test
    void keepsPicturesUntilTheyAreRecorded() {
        LoopRecorder recorder = new LoopRecorder(this.memory, 7L * INTERVAL, 4L * INTERVAL);
        this.addAndRelease(recorder, 7L * INTERVAL);
        assertEquals(4, recorder.getWaitingPictures());
        assertEquals(4, this.usedFrames);
        assertEquals(0L, this.memory.getUsed());
        for (int i = 0; i < 3; i++) assertTrue(recorder.record());
        // The one that isn't recorded yet, and the last recorded one, because the next one gets compared to it
        assertEquals(2, this.usedFrames);
        LoopRecording recording = recorder.finish();
        assertEquals(0, this.usedFrames);
        assertNotNull(recording);
        // The time in the file doesn't depend on the loop that got recorded
        for (int i = 0; i < 4; i++) assertEquals(i * INTERVAL, recording.getTime(i));
        recording.free();
        recorder = new LoopRecorder(this.memory, 0L, 0L);
        this.addAndRelease(recorder, 0L);
        recorder.record();
        recorder.cancel();
        assertEquals(0, this.usedFrames);
        assertFalse(recorder.record());
    }

    private void addAndRelease(@NotNull LoopRecorder recorder, long start) {
        this.createVideo(PixelFormat.YUV_420_8, 64, 64, 4);
        for (int i = 0; i < 4; i++) {
            add(recorder, this.pictures.get(i), start + (i * INTERVAL));
            this.pictures.get(i).release();
        }
        this.pictures.clear();
    }

    @NotNull
    private LoopRecording record(int count) {
        LoopRecorder recorder = new LoopRecorder(this.memory, 0L, count * INTERVAL);
        for (int i = 0; i < count; i++) assertTrue(record(recorder, this.pictures.get(i), i * INTERVAL));
        LoopRecording recording = recorder.finish();
        assertNotNull(recording);
        return recording;
    }

    private static boolean record(@NotNull LoopRecorder recorder, @NotNull DecodedPicture picture, long timestamp) {
        add(recorder, picture, timestamp);
        return recorder.record();
    }

    private static void add(@NotNull LoopRecorder recorder, @NotNull DecodedPicture picture, long timestamp) {
        recorder.add(new DecodedPicture(picture.frame, picture.width, picture.height, timestamp, picture.colors, picture.grain));
    }

    /**
     * Pictures where some areas stay the same, some move, some get brighter, and some have a completely new content. Everything next to the picture is garbage, like in the frames of a decoder.
     */
    private void createVideo(@NotNull PixelFormat format, int width, int height, int count) {
        Random random = new Random(width);
        DecodedPicture previous = null;
        for (int i = 0; i < count; i++) {
            DecodedPicture picture = new DecodedPicture(this.pool.acquire(width, height, format), width, height, i, VideoColors.UNKNOWN, ((i % 3) != 0) ? createGrain(i) : null);
            for (int plane = 0; plane < format.numPlanes(); plane++) {
                random.nextBytes(picture.frame.planes[plane]);
                for (int y = 0; y < format.planeHeight(plane, height); y++) {
                    for (int x = 0; x < format.planeWidth(plane, width); x++) {
                        int value = random.nextInt(format.maxValue() + 1);
                        if (previous != null) {
                            int old = previous.frame.getPixel(plane, x, y);
                            switch (((x >> 3) + (3 * (y >> 3)) + (i / 3)) % 5) {
                                case 0, 1 -> value = old;
                                case 2 -> value = Math.min(format.maxValue(), old + 3);
                                case 3 -> value = Math.max(0, old - random.nextInt(9));
                                default -> {
                                }
                            }
                        }
                        setPixel(picture.frame, plane, x, y, value);
                    }
                }
            }
            this.pictures.add(picture);
            previous = picture;
        }
    }

    private static FilmGrainParams createGrain(int seed) {
        FilmGrainParams grain = new FilmGrainParams();
        grain.applyGrain = true;
        grain.grainSeed = seed;
        return grain;
    }

    private static void setPixel(VideoFrame frame, int plane, int x, int y, int value) {
        int shift = frame.format.pixelShift();
        int index = VideoFrame.ORIGIN + (y * frame.strides[plane]) + (x << shift);
        frame.planes[plane][index] = (byte) value;
        if (shift != 0) frame.planes[plane][index + 1] = (byte) (value >> 8);
    }

    private void check(LoopReplay replay, int index) {
        DecodedPicture picture = replay.createPicture(123L + index);
        assertEquals(123L + index, picture.timestamp);
        assertSamePixels(this.pictures.get(index), picture, index);
        picture.release();
    }

    private static void assertSamePixels(DecodedPicture expected, DecodedPicture actual, int index) {
        assertEquals(expected.width, actual.width);
        assertEquals(expected.height, actual.height);
        assertEquals(expected.colors, actual.colors);
        assertSame(expected.grain, actual.grain);
        PixelFormat format = expected.frame.format;
        assertEquals(format, actual.frame.format);
        for (int plane = 0; plane < format.numPlanes(); plane++) {
            for (int y = 0; y < format.planeHeight(plane, expected.height); y++) {
                for (int x = 0; x < format.planeWidth(plane, expected.width); x++) {
                    if (expected.frame.getPixel(plane, x, y) != actual.frame.getPixel(plane, x, y)) fail("Picture " + index + ", plane " + plane + ", pixel " + x + ", " + y);
                }
            }
        }
    }

    private final class CountedFrame extends VideoFrame {

        private CountedFrame(FramePool<?> pool, int alignedWidth, int alignedHeight, PixelFormat format) {
            super(pool, alignedWidth, alignedHeight, format);
        }

        @Override
        protected void start() {
            super.start();
            LoopRecordingTest.this.usedFrames++;
        }

        @Override
        protected void end() {
            super.end();
            LoopRecordingTest.this.usedFrames--;
        }

    }

}
