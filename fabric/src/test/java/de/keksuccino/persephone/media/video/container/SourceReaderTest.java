package de.keksuccino.persephone.media.video.container;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.util.Arrays;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class SourceReaderTest {

    private static final int SIZE = 3_000_000;

    /**
     * Sources give data in pieces of any size, and asking for more than there is can wait for a download.
     */
    @Test
    void putsPiecesTogetherWithoutAskingForMore() throws IOException {
        byte[] data = createData();
        for (boolean knownSize : new boolean[]{true, false}) {
            PieceSource source = new PieceSource(data, knownSize);
            SourceReader reader = new SourceReader(source);
            source.downloaded = 100;
            byte[] target = new byte[60];
            assertEquals(50, reader.read(50, target, 5, 50));
            assertArrayEquals(Arrays.copyOfRange(data, 50, 100), Arrays.copyOfRange(target, 5, 55));
            assertEquals(0, reader.read(100, target, 0, 0));
            assertArrayEquals(Arrays.copyOfRange(data, 1, 100), reader.readBytes(1, 99));
            assertEquals(100, reader.getAvailableEnd(30));
            assertEquals(knownSize ? SIZE : Long.MAX_VALUE, reader.getEnd());
        }
    }

    @Test
    void theEndIsWhereTheSourceOrTheLimitEnds() throws IOException {
        byte[] data = createData();
        for (boolean knownSize : new boolean[]{true, false}) {
            PieceSource source = new PieceSource(data, knownSize);
            source.downloaded = SIZE;
            source.pieceSize = 100_000;
            SourceReader reader = new SourceReader(source);
            assertArrayEquals(Arrays.copyOfRange(data, 10, SIZE), reader.readBytes(10, SIZE - 10));
            // Only as much memory as there is data gets used for sizes that can't be true
            assertNull(reader.readBytes(10, SIZE - 9));
            assertNull(reader.readBytes(SIZE - 1, Integer.MAX_VALUE - 8));
            assertEquals(3, reader.read(SIZE - 3, new byte[10], 0, 10));
            assertEquals(0, Math.max(0, reader.read(SIZE + 5, new byte[10], 0, 10)));
            reader.setLimit(1000);
            assertEquals(1000, reader.getEnd());
            assertNull(reader.readBytes(990, 11));
            assertEquals(10, reader.readBytes(990, 10).length);
        }
    }

    private static byte[] createData() {
        byte[] data = new byte[SIZE];
        for (int i = 0; i < SIZE; i++) data[i] = (byte) (i * 31 + (i >> 8));
        return data;
    }

    private static final class PieceSource implements ByteSource {

        private final byte[] data;
        private final boolean knownSize;
        private int downloaded;
        private int pieceSize = 7;

        private PieceSource(byte[] data, boolean knownSize) {
            this.data = data;
            this.knownSize = knownSize;
        }

        @Override
        public int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
            if (position >= this.data.length) return -1;
            if (position >= this.downloaded) throw new IOException("This would wait forever");
            int count = (int) Math.min(Math.min(this.pieceSize, length), this.downloaded - position);
            System.arraycopy(this.data, (int) position, target, offset, count);
            return count;
        }

        @Override
        public long size() {
            return this.knownSize ? this.data.length : -1L;
        }

        @Override
        public long available(long position) {
            return Math.max(0L, this.downloaded - position);
        }

        @Override
        public void close() {
        }

    }

}
