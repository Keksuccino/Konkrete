package de.keksuccino.persephone.media.subtitle.pgs;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.ArrayByteSource;
import de.keksuccino.persephone.media.video.container.ByteSource;
import org.junit.jupiter.api.Test;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SupFileTest {

    private static final PgsWriter FIRST = PgsWriter.rectangle(1000, PgsWriter.EPOCH_START, 100, 900, 300, 50, PgsWriter.WHITE);
    private static final PgsWriter SECOND = PgsWriter.clear(3500);
    private static final PgsWriter THIRD = PgsWriter.rectangle(40_000_000, PgsWriter.ACQUISITION_POINT, 100, 900, 200, 50, PgsWriter.BLACK);

    @Test
    void findsAllDisplaySets() throws IOException {
        check(join(FIRST.toFile(), SECOND.toFile(), THIRD.toFile()), FIRST, SECOND, THIRD);
        Timeline timeline = read(join(FIRST.toFile(), SECOND.toFile(), THIRD.toFile()));
        assertEquals(1_000_000_000L, timeline.get(0).time);
        assertEquals(3_500_000_000L, timeline.get(1).time);
        // Larger than a signed number of 32 bits
        assertEquals(40_000_000_000_000L, timeline.get(2).time);
        assertEquals(Composition.EPOCH_START, timeline.get(0).state);
        assertEquals(Composition.NORMAL, timeline.get(1).state);
        assertEquals(Composition.ACQUISITION_POINT, timeline.get(2).state);
    }

    @Test
    void sortsThemByTime() throws IOException {
        check(join(SECOND.toFile(), FIRST.toFile()), FIRST, SECOND);
    }

    @Test
    void worksWithoutEndSegments() throws IOException {
        byte[] first = FIRST.toFile();
        byte[] file = join(Arrays.copyOf(first, first.length - 13), SECOND.toFile());
        Timeline timeline = read(file);
        assertEquals(2, timeline.size());
        assertArrayEquals(Arrays.copyOf(FIRST.toPacket(), FIRST.toPacket().length - 3), timeline.get(0).getData());
        assertArrayEquals(SECOND.toPacket(), timeline.get(1).getData());
    }

    @Test
    void skipsOtherDataBetweenSegments() throws IOException {
        byte[] garbage = new byte[300_000];
        new Random(3).nextBytes(garbage);
        // Looks like the start of a segment
        garbage[500] = 'P';
        garbage[501] = 'G';
        byte[] first = FIRST.toFile();
        int head = 13 + 19;
        check(join(garbage, Arrays.copyOf(first, head), garbage, Arrays.copyOfRange(first, head, first.length), garbage, SECOND.toFile(), garbage), FIRST, SECOND);
    }

    @Test
    void wrongSizesOnlyDamageTheirSegment() throws IOException {
        byte[] first = FIRST.toFile();
        // The size of the palette, which is behind the composition
        int size = 13 + 19 + 11;
        assertEquals(7, first[size + 1]);
        first[size] = (byte) 0xF0;
        Timeline timeline = read(join(first, SECOND.toFile(), THIRD.toFile()));
        assertEquals(3, timeline.size());
        // Everything but the palette with its head and the 7 bytes of its content
        assertEquals(FIRST.toPacket().length - 3 - 7, timeline.get(0).getData().length);
        assertArrayEquals(THIRD.toPacket(), timeline.get(2).getData());
    }

    @Test
    void usesWhatIsLeftOfFilesThatAreCutOff() throws IOException {
        byte[] file = join(SECOND.toFile(), FIRST.toFile());
        int second = SECOND.toFile().length;
        for (int length = second; length < file.length; length++) {
            Timeline timeline = read(Arrays.copyOf(file, length));
            assertEquals((length >= second + 13) ? 2 : 1, timeline.size());
            assertArrayEquals(SECOND.toPacket(), timeline.get(timeline.size() - 1).getData());
        }
    }

    @Test
    void refusesOtherFiles() {
        assertThrows(VideoFormatException.class, () -> read(new byte[0]));
        assertThrows(VideoFormatException.class, () -> read(new byte[1000]));
        assertThrows(VideoFormatException.class, () -> read(new PgsWriter(0).end().toFile()));
        // Doesn't go through all of a large one
        ByteSource source = new ByteSource() {

            @Override
            public int read(long position, byte[] target, int offset, int length) {
                assertTrue(position < 100_000_000L);
                return length;
            }

            @Override
            public long size() {
                return 100_000_000_000L;
            }

            @Override
            public void close() {
            }

        };
        assertThrows(VideoFormatException.class, () -> new SupFile(source).readTimeline());
    }

    private static void check(byte[] file, PgsWriter... expected) throws IOException {
        Timeline timeline = read(file);
        assertEquals(expected.length, timeline.size());
        for (int i = 0; i < expected.length; i++) assertArrayEquals(expected[i].toPacket(), timeline.get(i).getData());
    }

    private static Timeline read(byte[] file) throws IOException {
        return new SupFile(new ArrayByteSource(file)).readTimeline();
    }

    private static byte[] join(byte[]... parts) {
        ByteArrayOutputStream file = new ByteArrayOutputStream();
        for (byte[] part : parts) file.writeBytes(part);
        return file.toByteArray();
    }

}
