package de.keksuccino.persephone.media.video.vp9.recon;

import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.Random;
import java.util.zip.CRC32;
import static org.junit.jupiter.api.Assertions.assertEquals;

class InverseTransformTest {

    private static final int STRIDE = 48;
    private static final int ORIGIN = (4 * STRIDE) + 8;
    private static final int ROUNDS = 3000;

    private final InverseTransform transform = new InverseTransform();

    /** The expected values are checksums of all pixels after the reference decoder added the same blocks. */
    @Test
    void pixelsMatchReferenceDecoder() {
        assertEquals("6ade7f58 1180bea1 2d8976b2 45d815f", this.checksums(Vp9Constants.TX_4X4, 4, false));
        assertEquals("f9af5226 2fdc661d a1c0d783 5cbbf7e3", this.checksums(Vp9Constants.TX_8X8, 4, false));
        assertEquals("396a949f aba79724 7820f5e 2278e058", this.checksums(Vp9Constants.TX_16X16, 4, false));
        assertEquals("1c168f2e", this.checksums(Vp9Constants.TX_32X32, 1, false));
        assertEquals("1e76cab9", this.checksums(Vp9Constants.TX_4X4, 1, true));
    }

    @NotNull
    private String checksums(int txSize, int types, boolean lossless) {
        StringBuilder checksums = new StringBuilder();
        for (int txType = 0; txType < types; txType++) {
            Random random = new Random((txSize * 4) + txType);
            CRC32 checksum = new CRC32();
            byte[] pixels = new byte[STRIDE * 40];
            random.nextBytes(pixels);
            for (int round = 0; round < ROUNDS; round++) {
                int[] block = createBlock(random, txSize);
                this.transform.add(block, 0, block.length, txSize, txType, lossless, pixels, ORIGIN, STRIDE);
                checksum.update(pixels);
            }
            checksums.append(checksums.isEmpty() ? "" : " ").append(Long.toHexString(checksum.getValue()));
        }
        return checksums.toString();
    }

    /**
     * Creates the coefficients of a block in the format of the command stream. The area with coefficients has a random size, so all short versions of the transforms get used. The coefficients
     * are small enough to never overflow, but large enough to need clipping.
     */
    private static int @NotNull [] createBlock(@NotNull Random random, int txSize) {
        int sizeLog2 = txSize + 2;
        int rows = 1 << random.nextInt(sizeLog2 + 1);
        int columns = 1 << random.nextInt(sizeLog2 + 1);
        int limit = 1 << (4 + random.nextInt(7));
        int[] block = new int[1 + random.nextInt(Math.min(16, rows * columns))];
        // Every coefficient has its own position
        int step = (rows * columns) / block.length;
        for (int i = 0; i < block.length; i++) {
            int position = (i * step) + random.nextInt(step);
            int value = 1 + random.nextInt(limit);
            block[i] = ((((position / columns) << sizeLog2) + (position % columns)) << 16) | ((random.nextBoolean() ? value : -value) & 0xFFFF);
        }
        return block;
    }

}
