package de.keksuccino.persephone.media.subtitle.pgs;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import de.keksuccino.persephone.media.subtitle.SubtitleImage;
import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.ByteSource;
import org.junit.jupiter.api.Test;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PgsRendererTest {

    private static final SubtitleCanvas CANVAS = new SubtitleCanvas(1920, 1080, 1920, 1080);

    @Test
    void showsEachDisplaySetUntilTheNextOne() {
        PgsRenderer renderer = createRenderer(PgsWriter.rectangle(1000, PgsWriter.EPOCH_START, 100, 900, 30, 20, PgsWriter.WHITE), PgsWriter.clear(3000), PgsWriter.rectangle(5000, PgsWriter.EPOCH_START, 500, 80, 10, 5, PgsWriter.BLACK));
        assertEquals("", draw(renderer, 999));
        assertEquals("100,900 30x20 ffffffff", draw(renderer, 1000));
        assertEquals("100,900 30x20 ffffffff", draw(renderer, 2999));
        assertEquals("", draw(renderer, 3000));
        assertEquals("500,80 10x5 ff000000", draw(renderer, 100_000));
        // Back in time
        assertEquals("100,900 30x20 ffffffff", draw(renderer, 1500));
        assertEquals(1000 * 1_000_000L, renderer.getUnchangedUntil(5));
        assertEquals(3000 * 1_000_000L, renderer.getUnchangedUntil(1000 * 1_000_000L));
        assertEquals(Long.MAX_VALUE, renderer.getUnchangedUntil(5000 * 1_000_000L));
    }

    @Test
    void usesImagesAndColorsOfTheWholeEpoch() {
        PgsWriter start = new PgsWriter(1000).composition(1920, 1080, PgsWriter.EPOCH_START, 0, PgsWriter.image(0, 10, 10)).palette(0, 1, PgsWriter.WHITE, PgsWriter.BLACK).object(0, 4, 4, PgsWriter.rows(4, 4, 1)).object(1, 6, 6, PgsWriter.rows(6, 6, 2)).end();
        PgsWriter move = new PgsWriter(2000).composition(1920, 1080, PgsWriter.NORMAL, 0, PgsWriter.image(0, 20, 10), PgsWriter.image(1, 500, 600)).end();
        // Only the color 2 gets replaced
        PgsWriter color = new PgsWriter(3000).composition(1920, 1080, PgsWriter.NORMAL, 0, PgsWriter.image(0, 20, 10), PgsWriter.image(1, 500, 600)).palette(0, 2, PgsWriter.WHITE).end();
        PgsWriter image = new PgsWriter(4000).composition(1920, 1080, PgsWriter.NORMAL, 0, PgsWriter.image(0, 20, 10)).object(0, 8, 8, PgsWriter.rows(8, 8, 1)).end();
        PgsWriter palette = new PgsWriter(5000).composition(1920, 1080, PgsWriter.NORMAL, 3, PgsWriter.image(0, 20, 10)).palette(3, 1, PgsWriter.BLACK).end();
        // Nothing of the epoch before exists in the next one
        PgsWriter next = new PgsWriter(6000).composition(1920, 1080, PgsWriter.EPOCH_START, 0, PgsWriter.image(0, 20, 10), PgsWriter.image(2, 40, 40)).palette(0, 2, PgsWriter.WHITE).object(2, 5, 5, PgsWriter.rows(5, 5, 2)).end();
        String[] expected = {"10,10 4x4 ffffffff", "20,10 4x4 ffffffff 500,600 6x6 ff000000", "20,10 4x4 ffffffff 500,600 6x6 ffffffff", "20,10 8x8 ffffffff", "20,10 8x8 ff000000", "40,40 5x5 ffffffff"};
        PgsRenderer renderer = createRenderer(start, move, color, image, palette, next);
        for (int i = 0; i < expected.length; i++) assertEquals(expected[i], draw(renderer, (i + 1) * 1000));
        for (int i = expected.length - 1; i >= 0; i--) assertEquals(expected[i], draw(renderer, (i + 1) * 1000));
    }

    @Test
    void decodingCanStartAtAcquisitionPoints() {
        PgsWriter start = new PgsWriter(1000).composition(1920, 1080, PgsWriter.EPOCH_START, 0, PgsWriter.image(0, 10, 10)).palette(0, 1, PgsWriter.WHITE).object(0, 4, 4, PgsWriter.rows(4, 4, 1)).end();
        PgsWriter repeated = PgsWriter.rectangle(2000, PgsWriter.ACQUISITION_POINT, 10, 10, 4, 4, PgsWriter.WHITE);
        PgsWriter move = new PgsWriter(3000).composition(1920, 1080, PgsWriter.NORMAL, 0, PgsWriter.image(0, 90, 10)).end();
        assertEquals("90,10 4x4 ffffffff", draw(createRenderer(repeated, move), 3000));
        // One that doesn't repeat everything only works together with the start of the epoch
        PgsWriter incomplete = new PgsWriter(2000).composition(1920, 1080, PgsWriter.ACQUISITION_POINT, 0, PgsWriter.image(0, 50, 10)).end();
        PgsRenderer renderer = createRenderer(incomplete, move);
        assertEquals("", draw(renderer, 3000));
        start.addTo(renderer);
        assertEquals("90,10 4x4 ffffffff", draw(renderer, 3000));
        assertEquals("50,10 4x4 ffffffff", draw(renderer, 2000));
    }

    /**
     * Display sets with EPOCH_CONTINUE are at the start of another part of the disc, where the epoch of the part before goes on.
     */
    @Test
    void epochsCanContinueInTheNextPartOfADisc() {
        PgsWriter start = PgsWriter.rectangle(1000, PgsWriter.EPOCH_START, 10, 10, 4, 4, PgsWriter.WHITE);
        PgsWriter incomplete = new PgsWriter(2000).composition(1920, 1080, PgsWriter.EPOCH_CONTINUE, 0, PgsWriter.image(0, 50, 10)).end();
        PgsRenderer renderer = createRenderer(start, incomplete);
        assertEquals("10,10 4x4 ffffffff", draw(renderer, 1000));
        assertEquals("50,10 4x4 ffffffff", draw(renderer, 2000));
        // Decoding can start there if it's complete
        PgsWriter complete = PgsWriter.rectangle(3000, PgsWriter.EPOCH_CONTINUE, 70, 10, 4, 4, PgsWriter.BLACK);
        assertEquals("70,10 4x4 ff000000", draw(createRenderer(complete), 3000));
    }

    @Test
    void orderAndRepetitionsOfPacketsDoNotMatter() {
        List<PgsWriter> packets = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            if (i % 5 == 0) {
                packets.add(PgsWriter.rectangle(i * 100, (i % 10 == 0) ? PgsWriter.EPOCH_START : PgsWriter.ACQUISITION_POINT, i * 20, 500, 10 + i, 10, PgsWriter.WHITE));
            } else {
                packets.add(new PgsWriter(i * 100).composition(1920, 1080, PgsWriter.NORMAL, 0, PgsWriter.image(0, i * 20, 500 + i)).palette(0, 1, 0x108080FF + (i << 28)).end());
            }
        }
        PgsRenderer renderer = createRenderer(packets.toArray(new PgsWriter[0]));
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < packets.size(); i++) expected.add(draw(renderer, i * 100));
        Random random = new Random(7);
        List<PgsWriter> shuffled = new ArrayList<>(packets);
        shuffled.addAll(packets.subList(10, 30));
        Collections.shuffle(shuffled, random);
        PgsRenderer other = new PgsRenderer();
        for (PgsWriter packet : shuffled) {
            packet.addTo(other);
            // What gets drawn too early must not have an effect on the later result
            draw(other, random.nextInt(4000));
        }
        for (int i = 0; i < 200; i++) {
            int index = random.nextInt(packets.size());
            assertEquals(expected.get(index), draw(other, index * 100 + 50));
        }
    }

    @Test
    void discardsOnlyWhatIsNotNeededAnymore() {
        PgsWriter first = PgsWriter.rectangle(1000, PgsWriter.EPOCH_START, 10, 10, 4, 4, PgsWriter.WHITE);
        PgsWriter firstMove = new PgsWriter(2000).composition(1920, 1080, PgsWriter.NORMAL, 0, PgsWriter.image(0, 20, 10)).end();
        PgsWriter repeated = PgsWriter.rectangle(3000, PgsWriter.ACQUISITION_POINT, 30, 10, 4, 4, PgsWriter.WHITE);
        PgsWriter secondMove = new PgsWriter(4000).composition(1920, 1080, PgsWriter.NORMAL, 0, PgsWriter.image(0, 40, 10)).end();
        PgsWriter color = new PgsWriter(9000).composition(1920, 1080, PgsWriter.NORMAL, 0, PgsWriter.image(0, 40, 10)).palette(0, 1, PgsWriter.BLACK).end();
        PgsWriter thirdMove = new PgsWriter(9500).composition(1920, 1080, PgsWriter.NORMAL, 0, PgsWriter.image(0, 50, 10)).end();
        PgsRenderer renderer = createRenderer(first, firstMove, repeated, secondMove, color, thirdMove);
        assertFalse(renderer.discardBefore(500 * 1_000_000L));
        assertFalse(renderer.discardBefore(2999 * 1_000_000L));
        List<SubtitleImage> images = renderer.render(8000 * 1_000_000L, CANVAS);
        // It's visible since a long time, and its image comes from the display set before that
        assertTrue(renderer.discardBefore(8000 * 1_000_000L));
        assertSame(images, renderer.render(8000 * 1_000_000L, CANVAS));
        // Also needs the display set that gets skipped here
        assertEquals("50,10 4x4 ff000000", draw(renderer, 9500));
        assertEquals("40,10 4x4 ffffffff", draw(renderer, 4000));
        assertEquals("30,10 4x4 ffffffff", draw(renderer, 3000));
        assertEquals("", draw(renderer, 2000));
        assertFalse(renderer.discardBefore(8000 * 1_000_000L));
        // Going back further
        first.addTo(renderer);
        firstMove.addTo(renderer);
        assertEquals("20,10 4x4 ffffffff", draw(renderer, 2000));
        assertEquals("50,10 4x4 ff000000", draw(renderer, 9500));
        // Everything that got drawn is gone
        assertEquals("10,10 4x4 ffffffff", draw(renderer, 1000));
        assertTrue(renderer.discardBefore(Long.MAX_VALUE));
        assertEquals("50,10 4x4 ff000000", draw(renderer, 9500));
    }

    @Test
    void joinsImagesOfSeveralSegments() {
        byte[] rows = PgsWriter.rows(500, 300, 1);
        PgsWriter packet = new PgsWriter(0).composition(1920, 1080, PgsWriter.EPOCH_START, 0, PgsWriter.image(7, 0, 0)).palette(0, 1, PgsWriter.WHITE).object(7, 500, 300, rows, 700).end();
        assertEquals("0,0 500x300 ffffffff", draw(createRenderer(packet), 0));
        // Files of some tools have every segment in a packet of its own
        PgsRenderer renderer = new PgsRenderer();
        byte[] data = packet.toPacket();
        SegmentReader segment = new SegmentReader(data, 0, data.length);
        while (segment.next()) renderer.add(data, segment.start - SegmentReader.HEAD_SIZE, segment.size() + SegmentReader.HEAD_SIZE, 0, 0);
        assertEquals("0,0 500x300 ffffffff", draw(renderer, 0));
    }

    @Test
    void cropsImages() {
        byte[] pixels = new byte[20 * 20];
        Arrays.fill(pixels, (byte) 1);
        for (int y = 5; y < 8; y++) Arrays.fill(pixels, y * 20 + 4, y * 20 + 10, (byte) 2);
        PgsWriter cropped = new PgsWriter(0).composition(1920, 1080, PgsWriter.EPOCH_START, 0, PgsWriter.croppedImage(0, 300, 200, 4, 5, 6, 3)).palette(0, 1, PgsWriter.WHITE, PgsWriter.BLACK).object(0, 20, 20, PgsWriter.rows(pixels, 20)).end();
        assertEquals("300,200 6x3 ff000000", draw(createRenderer(cropped), 0));
        PgsWriter outside = new PgsWriter(0).composition(1920, 1080, PgsWriter.EPOCH_START, 0, PgsWriter.croppedImage(0, 300, 200, 15, 12, 100, 100), PgsWriter.croppedImage(0, 600, 200, 20, 0, 5, 5)).palette(0, 1, PgsWriter.WHITE, PgsWriter.BLACK).object(0, 20, 20, PgsWriter.rows(pixels, 20)).end();
        assertEquals("300,200 5x8 ffffffff", draw(createRenderer(outside), 0));
    }

    @Test
    void canShowOnlyForcedImages() {
        PgsRenderer renderer = createRenderer(new PgsWriter(0).composition(1920, 1080, PgsWriter.EPOCH_START, 0, PgsWriter.image(0, 100, 900), PgsWriter.forcedImage(0, 300, 100)).palette(0, 1, PgsWriter.WHITE).object(0, 8, 8, PgsWriter.rows(8, 8, 1)).end());
        assertEquals("100,900 8x8 ffffffff 300,100 8x8 ffffffff", draw(renderer, 0));
        renderer.setOnlyForced(true);
        assertEquals("300,100 8x8 ffffffff", draw(renderer, 0));
        renderer.setOnlyForced(false);
        assertEquals("100,900 8x8 ffffffff 300,100 8x8 ffffffff", draw(renderer, 0));
    }

    @Test
    void whatStaysTheSameIsTheSameObject() {
        PgsWriter first = new PgsWriter(0).composition(1920, 1080, PgsWriter.EPOCH_START, 0, PgsWriter.image(0, 100, 100), PgsWriter.image(1, 100, 900)).palette(0, 1, PgsWriter.WHITE, PgsWriter.WHITE).object(0, 9, 9, PgsWriter.rows(9, 9, 1)).object(1, 9, 9, PgsWriter.rows(9, 9, 2)).end();
        PgsWriter repeated = new PgsWriter(1000).composition(1920, 1080, PgsWriter.ACQUISITION_POINT, 0, PgsWriter.image(0, 100, 100), PgsWriter.image(1, 100, 900)).palette(0, 1, PgsWriter.WHITE, PgsWriter.WHITE).object(0, 9, 9, PgsWriter.rows(9, 9, 1)).object(1, 9, 9, PgsWriter.rows(9, 9, 2)).end();
        PgsWriter otherColor = new PgsWriter(2000).composition(1920, 1080, PgsWriter.NORMAL, 0, PgsWriter.image(0, 100, 100), PgsWriter.image(1, 100, 900)).palette(0, 2, PgsWriter.BLACK).end();
        PgsRenderer renderer = createRenderer(first, repeated, otherColor);
        List<SubtitleImage> images = renderer.render(0, CANVAS);
        assertSame(images, renderer.render(500, CANVAS));
        assertSame(images, renderer.render(1000 * 1_000_000L, CANVAS));
        List<SubtitleImage> changed = renderer.render(2000 * 1_000_000L, CANVAS);
        assertSame(images.get(0), changed.get(0));
        assertNotSame(images.get(1), changed.get(1));
        // Another size changes everything
        assertNotSame(images.get(0), renderer.render(2000 * 1_000_000L, new SubtitleCanvas(1280, 720, 1920, 1080)).get(0));
    }

    @Test
    void imagesStayValidUntilTheCallAfterTheNextOne() {
        List<PgsWriter> packets = new ArrayList<>();
        for (int i = 0; i < 20; i++) packets.add(PgsWriter.rectangle(i, PgsWriter.EPOCH_START, 100, 100, 200, 100, ((16 + i * 10) << 24) | 0x8080FF));
        PgsRenderer renderer = createRenderer(packets.toArray(new PgsWriter[0]));
        int[] last = null;
        int[] lastCopy = null;
        List<int[]> memory = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            int[] pixels = renderer.render(i * 1_000_000L, CANVAS).get(0).pixels();
            if (last != null) assertArrayEquals(lastCopy, last);
            last = pixels;
            lastCopy = pixels.clone();
            if (memory.stream().noneMatch(array -> array == pixels)) memory.add(pixels);
        }
        assertEquals(2, memory.size());
    }

    @Test
    void usesDurationsWhenNothingElseEndsTheImage() {
        PgsRenderer renderer = new PgsRenderer();
        byte[] first = PgsWriter.rectangle(0, PgsWriter.EPOCH_START, 100, 100, 5, 5, PgsWriter.WHITE).toPacket();
        byte[] second = PgsWriter.rectangle(0, PgsWriter.EPOCH_START, 100, 100, 5, 5, PgsWriter.BLACK).toPacket();
        byte[] third = PgsWriter.rectangle(0, PgsWriter.EPOCH_START, 200, 100, 5, 5, PgsWriter.BLACK).toPacket();
        renderer.add(first, 0, first.length, 1000 * 1_000_000L, 500 * 1_000_000L);
        renderer.add(second, 0, second.length, 2000 * 1_000_000L, 980 * 1_000_000L);
        renderer.add(third, 0, third.length, 3000 * 1_000_000L, Long.MAX_VALUE);
        assertEquals("100,100 5x5 ffffffff", draw(renderer, 1499));
        assertEquals("", draw(renderer, 1500));
        assertEquals(1500 * 1_000_000L, renderer.getUnchangedUntil(1000 * 1_000_000L));
        assertEquals(2000 * 1_000_000L, renderer.getUnchangedUntil(1500 * 1_000_000L));
        // No flickering in a pause that only comes from inexact times
        assertEquals("100,100 5x5 ff000000", draw(renderer, 2990));
        assertEquals("200,100 5x5 ff000000", draw(renderer, 9000));
    }

    @Test
    void brokenDisplaySetsShowWhatIsPossible() {
        // An image and the palette are missing
        assertEquals("50,50 3x3 ffffffff", draw(createRenderer(new PgsWriter(0).composition(1920, 1080, PgsWriter.EPOCH_START, 0, PgsWriter.image(5, 10, 10), PgsWriter.image(0, 50, 50)).palette(0, 1, PgsWriter.WHITE).object(0, 3, 3, PgsWriter.rows(3, 3, 1)).end()), 0));
        assertEquals("", draw(createRenderer(new PgsWriter(0).composition(1920, 1080, PgsWriter.EPOCH_START, 4, PgsWriter.image(0, 50, 50)).palette(0, 1, PgsWriter.WHITE).object(0, 3, 3, PgsWriter.rows(3, 3, 1)).end()), 0));
        // Over the edges of the frame, and completely outside of it
        assertEquals("1910,1070 10x10 ffffffff", draw(createRenderer(PgsWriter.rectangle(0, PgsWriter.EPOCH_START, 1910, 1070, 50, 50, PgsWriter.WHITE)), 0));
        assertEquals("", draw(createRenderer(PgsWriter.rectangle(0, PgsWriter.EPOCH_START, 5000, 1070, 50, 50, PgsWriter.WHITE)), 0));
        // Cut off at every position
        byte[] packet = PgsWriter.rectangle(0, PgsWriter.EPOCH_START, 100, 100, 30, 20, PgsWriter.WHITE).toPacket();
        for (int size = 0; size < packet.length; size++) {
            PgsRenderer renderer = new PgsRenderer();
            renderer.add(packet, 0, size, 0, 0);
            draw(renderer, 0);
        }
    }

    @Test
    void wrongFrameSizesGetReplacedWithTheOneOfTheVideo() {
        int[] text = PgsWriter.image(0, 300, 900);
        // No size, one that is too small for the text, and one that is right
        for (int[] size : new int[][] {{0, 0}, {1280, 720}, {1920, 1080}}) {
            PgsRenderer renderer = createRenderer(new PgsWriter(0).composition(size[0], size[1], PgsWriter.EPOCH_START, 0, text).palette(0, 1, PgsWriter.WHITE).object(0, 90, 60, PgsWriter.rows(90, 60, 1)).end());
            assertEquals("300,900 90x60 ffffffff", draw(renderer, 0));
            // The size of the video counts, not the one that it has on the screen
            SubtitleImage image = renderer.render(0, new SubtitleCanvas(960, 540, 1920, 1080)).get(0);
            assertEquals(150 + 45 / 2, image.x() + image.width() / 2, 1);
            assertEquals(450 + 30 / 2, image.y() + image.height() / 2, 1);
        }
        // Outside of the video too, so nothing else moves because of it
        PgsRenderer renderer = createRenderer(new PgsWriter(0).composition(1280, 720, PgsWriter.EPOCH_START, 0, PgsWriter.image(0, 0, 0), PgsWriter.image(0, 2000, 900)).palette(0, 1, PgsWriter.WHITE).object(0, 90, 60, PgsWriter.rows(90, 60, 1)).end());
        assertEquals("0,0 90x60 ffffffff", describe(renderer.render(0, new SubtitleCanvas(1280, 720, 1920, 1080))));
        assertEquals("", draw(createRenderer(new PgsWriter(0).composition(0, 0, PgsWriter.EPOCH_START, 0, PgsWriter.image(0, 2000, 900)).palette(0, 1, PgsWriter.WHITE).object(0, 90, 60, PgsWriter.rows(90, 60, 1)).end()), 0));
    }

    @Test
    void readsCompleteFiles() throws IOException {
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        file.writeBytes(PgsWriter.rectangle(1000, PgsWriter.EPOCH_START, 100, 900, 30, 20, PgsWriter.WHITE).toFile());
        file.writeBytes(new PgsWriter(2000).composition(1920, 1080, PgsWriter.NORMAL, 0, PgsWriter.image(0, 100, 100)).end().toFile());
        file.writeBytes(PgsWriter.clear(3000).toFile());
        file.writeBytes(PgsWriter.rectangle(4000, PgsWriter.EPOCH_START, 100, 900, 30, 20, PgsWriter.BLACK).toFile());
        PgsRenderer renderer = PgsRenderer.open(new ArrayByteSource(file.toByteArray()));
        // Only packets get discarded
        assertFalse(renderer.discardBefore(Long.MAX_VALUE));
        assertEquals("100,100 30x20 ffffffff", draw(renderer, 2500));
        assertEquals("100,900 30x20 ffffffff", draw(renderer, 1500));
        assertEquals("", draw(renderer, 3500));
        List<SubtitleImage> images = renderer.render(1500 * 1_000_000L, CANVAS);
        renderer.close();
        assertEquals("", draw(renderer, 1500));
        assertEquals("100,900 30x20 ffffffff", describe(images));
    }

    /**
     * Sources can come from other mods, so closing them can fail in every way.
     */
    @Test
    void tellsWhatIsWrongWithTheFileIfClosingFailsToo() {
        IllegalStateException closeProblem = new IllegalStateException("closing");
        VideoFormatException problem = assertThrows(VideoFormatException.class, () -> PgsRenderer.open(new EmptySource(closeProblem)));
        assertArrayEquals(new Throwable[] {closeProblem}, problem.getSuppressed());
    }

    private static PgsRenderer createRenderer(PgsWriter... packets) {
        PgsRenderer renderer = new PgsRenderer();
        for (PgsWriter packet : packets) packet.addTo(renderer);
        return renderer;
    }

    private static String draw(PgsRenderer renderer, long millis) {
        return describe(renderer.render(millis * 1_000_000L, CANVAS));
    }

    /**
     * Position, size and color of every image. All images here only have one color.
     */
    private static String describe(List<SubtitleImage> images) {
        List<String> parts = new ArrayList<>();
        for (SubtitleImage image : images) {
            int color = image.pixels()[0];
            for (int i = 0; i < image.width() * image.height(); i++) assertEquals(color, image.pixels()[i]);
            parts.add(image.x() + "," + image.y() + " " + image.width() + "x" + image.height() + " " + Integer.toHexString(color));
        }
        return String.join(" ", parts);
    }

    private record EmptySource(RuntimeException closeProblem) implements ByteSource {

        @Override
        public int read(long position, byte[] target, int offset, int length) {
            return -1;
        }

        @Override
        public long size() {
            return 0L;
        }

        @Override
        public void close() {
            throw this.closeProblem;
        }

    }

}
