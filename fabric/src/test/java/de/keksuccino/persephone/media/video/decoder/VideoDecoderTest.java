package de.keksuccino.persephone.media.video.decoder;

import de.keksuccino.persephone.media.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.function.LongFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests that every {@link VideoDecoder} has to pass. They test the whole decoder with small videos: all steps of decoding depend on each other, so a mistake anywhere changes the MD5 of a
 * video.
 */
@Timeout(60)
public abstract class VideoDecoderTest {

    protected static final long WAIT_MILLIS = 20000L;
    private static final int HASH_LENGTH = 8;

    private final List<VideoSample> samples;
    private final VideoSample keyFrames;
    private final int secondKeyFrame;
    private final VideoSample unusedFrames;
    private final int usedFrames;

    /**
     * @param samples At least two.
     * @param keyFrames A video with a second key frame. Every packet has a picture.
     * @param secondKeyFrame Index of the packet with the second key frame, at least 5.
     * @param unusedFrames A video with frames that no other frame uses as a reference.
     * @param usedFrames How many pictures of it are left without them.
     */
    protected VideoDecoderTest(@NotNull List<VideoSample> samples, @NotNull VideoSample keyFrames, int secondKeyFrame, @NotNull VideoSample unusedFrames, int usedFrames) {
        this.samples = samples;
        this.keyFrames = keyFrames;
        this.secondKeyFrame = secondKeyFrame;
        this.unusedFrames = unusedFrames;
        this.usedFrames = usedFrames;
    }

    @NotNull
    protected abstract VideoDecoder createDecoder();

    /**
     * @param maxPendingBytes How much memory the pictures that didn't get returned yet can use.
     */
    @NotNull
    protected abstract VideoDecoder createDecoder(long maxPendingBytes);

    /**
     * Creates a decoder that knows everything about the video that video files have outside of the packets.
     */
    @NotNull
    protected VideoDecoder createDecoder(@NotNull VideoSample sample) throws VideoFormatException {
        return this.createDecoder();
    }

    /**
     * Changes a frame of the video with two key frames, so that it can't get decoded anymore. If the codec has such a case, the headers stay valid and only a worker thread can find the problem.
     */
    protected abstract void breakFrame(byte @NotNull [] packet);

    @Test
    void pixelsMatchReferenceDecoder() throws Exception {
        for (VideoSample sample : this.samples) {
            try (VideoDecoder decoder = this.createDecoder()) {
                assertEquals(expected(sample), decode(decoder, sample.packets()));
            }
        }
    }

    @Test
    void severalVideosDecodeAtTheSameTime() {
        List<CompletableFuture<Result>> results = new ArrayList<>();
        for (VideoSample sample : this.samples) {
            results.add(CompletableFuture.supplyAsync(() -> {
                try (VideoDecoder decoder = this.createDecoder()) {
                    return decode(decoder, sample.packets());
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            }));
        }
        for (int i = 0; i < results.size(); i++) {
            assertEquals(expected(this.samples.get(i)), results.get(i).join());
        }
    }

    @Test
    void picturesKeepTimestampsAndOrder() throws Exception {
        try (VideoDecoder decoder = this.createDecoder()) {
            List<byte[]> packets = this.keyFrames.packets();
            for (int i = 0; i < packets.size(); i++) decoder.submit(packets.get(i), 0, packets.get(i).length, i * 1000L);
            assertEquals(packets.size(), decoder.getPendingPictures());
            for (int i = 0; i < packets.size(); i++) {
                DecodedPicture picture = decoder.await(WAIT_MILLIS);
                assertEquals(i * 1000L, picture.timestamp);
                picture.release();
            }
            assertNull(decoder.await(WAIT_MILLIS));
        }
    }

    @Test
    void packetsCanBeAPartOfAnArray() throws Exception {
        List<byte[]> packets = this.keyFrames.packets();
        MessageDigest digest = MessageDigest.getInstance("MD5");
        try (VideoDecoder decoder = this.createDecoder()) {
            for (byte[] packet : packets) {
                byte[] data = new byte[packet.length + 30];
                new Random(packet.length).nextBytes(data);
                System.arraycopy(packet, 0, data, 17, packet.length);
                decoder.submit(data, 17, packet.length, 0L);
            }
            for (DecodedPicture picture = decoder.await(WAIT_MILLIS); picture != null; picture = decoder.await(WAIT_MILLIS)) {
                addPixels(digest, picture);
                picture.release();
            }
        }
        assertEquals(this.keyFrames.md5(), HexFormat.of().formatHex(digest.digest()));
    }

    @Test
    void decodingStartsAgainAfterReset() throws Exception {
        VideoSample next = this.samples.get(1);
        List<byte[]> packets = this.samples.get(0).packets();
        try (VideoDecoder decoder = this.createDecoder()) {
            for (int count = 1; count < 6; count++) {
                submit(decoder, packets.subList(0, count));
                decoder.reset();
                assertEquals(0, decoder.getPendingPictures());
                assertEquals(expected(next), decode(decoder, next.packets()));
                decoder.reset();
            }
        }
    }

    /** Videos that got cut in the middle start with frames that miss their references. When they loop, the ones from the end of the round before must not get used instead. */
    @Test
    void nothingBeforeARestartGetsUsedAfterIt() throws Exception {
        List<byte[]> packets = this.keyFrames.packets();
        List<byte[]> cut = packets.subList(1, packets.size());
        try (VideoDecoder decoder = this.createDecoder()) {
            submit(decoder, packets.subList(0, 1));
            decoder.restart();
            // The picture that isn't finished yet stays
            assertEquals(1, decoder.getPendingPictures());
            decoder.await(WAIT_MILLIS).release();
            Result first = decode(decoder, cut);
            assertEquals(packets.size() - this.secondKeyFrame, first.pictures());
            decoder.restart();
            assertEquals(first, decode(decoder, cut));
        }
    }

    @Test
    void aFewBytesCanNotFillTheMemoryWithPictures() throws Exception {
        byte[] keyFrame = this.keyFrames.packets().get(0);
        // Enough for a few pictures
        try (VideoDecoder decoder = this.createDecoder(200_000L)) {
            assertThrows(VideoFormatException.class, () -> {
                for (int i = 0; i < 100; i++) decoder.submit(keyFrame, 0, keyFrame.length, 0L);
            });
            int pictures = decoder.getPendingPictures();
            assertTrue((pictures > 1) && (pictures < 20));
            for (int i = 0; i < pictures; i++) decoder.await(WAIT_MILLIS).release();
            // There is room again
            decoder.submit(keyFrame, 0, keyFrame.length, 7L);
            DecodedPicture picture = decoder.await(WAIT_MILLIS);
            assertEquals(7L, picture.timestamp);
            picture.release();
        }
    }

    @Test
    void framesWithoutTheirReferencesGetDropped() throws Exception {
        VideoSample sample = this.samples.get(0);
        List<byte[]> packets = sample.packets();
        try (VideoDecoder decoder = this.createDecoder(sample)) {
            submit(decoder, packets.subList(1, packets.size()));
            assertNull(decoder.await(WAIT_MILLIS));
            assertEquals(expected(sample), decode(decoder, packets));
        }
    }

    @Test
    void brokenDataNeverBreaksTheDecoder() throws Exception {
        Random random = new Random(5);
        try (VideoDecoder decoder = this.createDecoder()) {
            for (int i = 0; i < 150; i++) {
                for (byte[] packet : this.samples.get(i % this.samples.size()).packets()) {
                    if (random.nextInt(3) == 0) {
                        for (int j = random.nextInt(4); j >= 0; j--) packet[random.nextInt(packet.length)] = (byte) random.nextInt();
                    }
                    int size = (random.nextInt(10) == 0) ? random.nextInt(packet.length) : packet.length;
                    try {
                        decoder.submit(packet, 0, size, 0L);
                    } catch (VideoFormatException ignored) {
                        // Expected, the decoder has to go on with the next key frame
                    }
                    for (DecodedPicture picture = decoder.poll(); picture != null; picture = decoder.poll()) picture.release();
                }
            }
            decoder.reset();
            for (VideoSample sample : this.samples) {
                assertEquals(expected(sample), decode(decoder, sample.packets()));
            }
        }
    }

    /**
     * If a worker thread finds the problem, the decoder tells about it with one of the next packets.
     *
     * @param wait If every packet gets decoded before the next one comes.
     * @param keyFrameNext If the next key frame comes right after the broken frame, so it's the packet that tells about the problem.
     */
    @ParameterizedTest(name = "wait: {0}, key frame next: {1}")
    @CsvSource({"true, false", "false, false", "true, true", "false, true"})
    void onlyFramesThatNeedABrokenOneGetLost(boolean wait, boolean keyFrameNext) throws Exception {
        int broken = 3;
        List<byte[]> packets = this.keyFrames.packets();
        String[] exact = new String[packets.size()];
        try (VideoDecoder decoder = this.createDecoder()) {
            for (int i = 0; i < packets.size(); i++) decoder.submit(packets.get(i), 0, packets.get(i).length, i);
            collectHashes(decoder, exact);
        }
        this.breakFrame(packets.get(broken));
        String[] hashes = new String[packets.size()];
        int problems = 0;
        try (VideoDecoder decoder = this.createDecoder()) {
            for (int i = 0; i < packets.size(); i++) {
                if (keyFrameNext && (i > broken) && (i < this.secondKeyFrame)) continue;
                try {
                    decoder.submit(packets.get(i), 0, packets.get(i).length, i);
                } catch (VideoFormatException ex) {
                    problems++;
                }
                if (wait) collectHashes(decoder, hashes);
            }
            collectHashes(decoder, hashes);
        }
        if (wait) assertEquals(1, problems);
        for (int i = 0; i < hashes.length; i++) {
            if (i == broken) {
                assertNull(hashes[i]);
            } else if ((i < broken) || (i >= this.secondKeyFrame) || (hashes[i] != null)) {
                assertEquals(exact[i], hashes[i], "Picture " + i);
            }
        }
    }

    @Test
    void degradationOnlyChangesPicturesThatAreNotMarkedAsExact() throws Exception {
        List<byte[]> packets = this.unusedFrames.packets();
        assertTrue(countExact(this.decode(packets, Degradation.SKIP_FILTERS)) < packets.size());
        assertEquals(this.usedFrames, this.decode(packets, Degradation.SKIP_FRAMES).size());
        assertEquals(this.usedFrames, countExact(this.decode(packets, Degradation.NOT_SHOWN)));
        for (VideoSample sample : this.samples) assertTrue(this.marksPicturesCorrectly(sample.packets()));
    }

    @Test
    void picturesAreExactAgainFromTheNextKeyFrameOn() throws Exception {
        List<byte[]> packets = this.keyFrames.packets();
        Map<Long, Picture> expected = this.decode(packets, Degradation.NONE);
        try (VideoDecoder decoder = this.createDecoder()) {
            decoder.setDegradation(Degradation.SKIP_FRAMES);
            for (int i = 0; i < packets.size(); i++) {
                if (i == this.secondKeyFrame) decoder.setDegradation(Degradation.NONE);
                decoder.submit(packets.get(i), 0, packets.get(i).length, i);
            }
            int exactPictures = 0;
            for (DecodedPicture picture = decoder.await(WAIT_MILLIS); picture != null; picture = decoder.await(WAIT_MILLIS)) {
                if (picture.timestamp >= this.secondKeyFrame) {
                    assertEquals(expected.get(picture.timestamp), new Picture(hash(picture), picture.frame.exact));
                    exactPictures++;
                }
                picture.release();
            }
            assertEquals(packets.size() - this.secondKeyFrame, exactPictures);
        }
    }

    /** The pace decides how many threads work, which must never change what they do. */
    @ParameterizedTest
    @ValueSource(longs = {-1_000_000_000_000L, 0L, 5_000_000L, 1_000_000_000_000L})
    void picturesDoNotDependOnThePace(long timeLeft) throws Exception {
        for (VideoSample sample : this.samples) {
            try (VideoDecoder decoder = this.createDecoder()) {
                decoder.setPace(0L, 1.0D, -timeLeft);
                assertEquals(expected(sample), decode(decoder, sample.packets()));
                decoder.clearPace();
            }
        }
    }

    @Test
    void closingWhileDecodingEndsEverything() throws Exception {
        List<byte[]> packets = this.samples.get(0).packets();
        for (int count = 1; count <= 8; count++) {
            VideoDecoder decoder = this.createDecoder();
            submit(decoder, packets.subList(0, count));
            DecodedPicture picture = decoder.await(WAIT_MILLIS);
            decoder.close();
            decoder.close();
            picture.release();
            assertNull(decoder.await(WAIT_MILLIS));
            decoder.submit(packets.get(0), 0, packets.get(0).length, 0L);
            assertNull(decoder.poll());
        }
    }

    // For codecs with random videos

    /**
     * Compares lots of random videos with another decoder. Also starts in the middle of them, and checks that leaving out frames or filters only changes pictures that tell it.
     *
     * @param videos Creates the packets of a video, with the seed as parameter.
     * @param hashes The first 8 digits of the MD5 of every video, one seed after the other. Dashes for videos that aren't valid.
     */
    protected final void assertRandomVideos(@NotNull LongFunction<List<byte[]>> videos, long firstSeed, @NotNull String hashes) throws Exception {
        List<Long> wrong = new ArrayList<>();
        List<Long> wronglyMarked = new ArrayList<>();
        try (VideoDecoder decoder = this.createDecoder()) {
            for (int i = 0; i < hashes.length(); i += HASH_LENGTH) {
                String hash = hashes.substring(i, i + HASH_LENGTH);
                if (hash.startsWith("-")) continue;
                long seed = firstSeed + (i / HASH_LENGTH);
                List<byte[]> packets = videos.apply(seed);
                try {
                    // Frames that need something from before the start get dropped. The video is right from its next key frame on, and the first one is a key frame.
                    decode(decoder, packets.subList(1, packets.size()));
                    if (!decode(decoder, packets).md5().startsWith(hash)) wrong.add(seed);
                    if (!this.marksPicturesCorrectly(packets)) wronglyMarked.add(seed);
                } catch (VideoFormatException ex) {
                    wrong.add(seed);
                }
                decoder.reset();
            }
        }
        assertEquals(List.of(), wrong, "Seeds of wrong videos");
        assertEquals(List.of(), wronglyMarked, "Seeds of videos that go wrong when something gets left out");
    }

    // Helpers

    /**
     * Checks that the decoder refuses a video.
     *
     * @param detail The first detail of the exception.
     */
    protected final void assertProblem(@NotNull VideoFormatException.Problem problem, @NotNull Object detail, byte @NotNull [] data) {
        try (VideoDecoder decoder = this.createDecoder()) {
            VideoFormatException exception = assertThrows(VideoFormatException.class, () -> decoder.submit(data, 0, data.length, 0L));
            assertSame(problem, exception.getProblem());
            assertEquals(detail, exception.getDetails()[0]);
        }
    }

    protected static void submit(@NotNull VideoDecoder decoder, @NotNull List<byte[]> packets) throws VideoFormatException {
        for (byte[] packet : packets) decoder.submit(packet, 0, packet.length, 0L);
    }

    @NotNull
    public static Result expected(@NotNull VideoSample sample) {
        return new Result(sample.md5(), sample.pictures());
    }

    @NotNull
    public static Result decode(@NotNull VideoDecoder decoder, @NotNull List<byte[]> packets) throws VideoFormatException, InterruptedException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("MD5");
        int pictures = 0;
        submit(decoder, packets);
        for (DecodedPicture picture = decoder.await(WAIT_MILLIS); picture != null; picture = decoder.await(WAIT_MILLIS)) {
            addPixels(digest, picture);
            picture.release();
            pictures++;
        }
        // Tells about problems of the last packets
        decoder.submit(new byte[0], 0, 0, 0L);
        return new Result(HexFormat.of().formatHex(digest.digest()), pictures);
    }

    /**
     * If all pictures that are marked as exact really are, no matter what the decoder leaves out. Without filters, also checks that no frame gets worse that others use, see {@link #keepsReferencesExact()}.
     */
    private boolean marksPicturesCorrectly(List<byte[]> packets) throws Exception {
        Map<Long, Picture> expected = this.decode(packets, Degradation.NONE);
        Map<Long, Picture> used = this.decode(packets, Degradation.NOT_SHOWN);
        Map<Long, Picture> unfiltered = this.decode(packets, Degradation.SKIP_FILTERS);
        if (countExact(expected) != expected.size()) return false;
        if (!expected.entrySet().containsAll(used.entrySet()) || !unfiltered.keySet().equals(expected.keySet())) return false;
        if (this.keepsReferencesExact() && !unfiltered.entrySet().containsAll(used.entrySet())) return false;
        return areExactOnesRight(expected, unfiltered) && areExactOnesRight(expected, this.decode(packets, Degradation.SKIP_FRAMES));
    }

    private static boolean areExactOnesRight(Map<Long, Picture> expected, Map<Long, Picture> pictures) {
        return pictures.entrySet().stream().allMatch(entry -> !entry.getValue().exact() || entry.getValue().equals(expected.get(entry.getKey())));
    }

    private static long countExact(Map<Long, Picture> pictures) {
        return pictures.values().stream().filter(Picture::exact).count();
    }

    /**
     * If the codec never leaves out filters in frames that others use as reference.
     */
    protected boolean keepsReferencesExact() {
        return true;
    }

    /**
     * @return The pictures by the index of their packet.
     */
    private Map<Long, Picture> decode(List<byte[]> packets, Degradation degradation) throws Exception {
        Map<Long, Picture> pictures = new HashMap<>();
        try (VideoDecoder decoder = this.createDecoder()) {
            decoder.setDegradation(degradation);
            for (int i = 0; i < packets.size(); i++) decoder.submit(packets.get(i), 0, packets.get(i).length, i);
            for (DecodedPicture picture = decoder.await(WAIT_MILLIS); picture != null; picture = decoder.await(WAIT_MILLIS)) {
                pictures.put(picture.timestamp, new Picture(hash(picture), picture.frame.exact));
                picture.release();
            }
        }
        return pictures;
    }

    /**
     * Waits for all pictures and puts the hashes of their pixels at the index that is their timestamp.
     */
    private static void collectHashes(VideoDecoder decoder, String[] hashes) throws Exception {
        for (DecodedPicture picture = decoder.await(WAIT_MILLIS); picture != null; picture = decoder.await(WAIT_MILLIS)) {
            hashes[(int) picture.timestamp] = hash(picture);
            picture.release();
        }
    }

    private static String hash(DecodedPicture picture) throws NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("MD5");
        addPixels(digest, picture);
        return HexFormat.of().formatHex(digest.digest());
    }

    private static void addPixels(MessageDigest digest, DecodedPicture picture) {
        for (int plane = 0; plane < picture.frame.numPlanes; plane++) digest.update(picture.copyPlane(plane));
    }

    public record Result(String md5, int pictures) {
    }

    private record Picture(String hash, boolean exact) {
    }

}
