package de.keksuccino.persephone.media.video.vpx;

import org.jetbrains.annotations.NotNull;
import java.util.Random;

/**
 * Random data for arithmetic decoders. Every sequence of bytes is valid: random bytes give symbols with exactly the probabilities that the decoder expects, so they reach everything that
 * a format has. Runs of zeros give the first symbol of every tree, which is the largest block and the end of coefficients most of the time, and runs of ones give the last one.
 */
public final class RandomData {

    /** Zeros only start to give nothing but first symbols once the rest of the random data is used up. That takes a while, because every other symbol leaves a new remainder. */
    private static final int REMAINDER = 200;

    private RandomData() {
    }

    /**
     * @param size The number of random bytes.
     * @param zeros How many bytes the first symbols of all trees need for the rest of the frame. It's an error to read more data than there is, so the data ends with this many zeros.
     */
    public static byte @NotNull [] create(@NotNull Random random, int size, int zeros) {
        byte[] data = new byte[size + REMAINDER + zeros];
        // Some data has no runs at all, other data has lots of them
        int runs = random.nextInt(4) * random.nextInt(8);
        for (int i = 0; i < size; ) {
            boolean run = random.nextInt(256) < runs;
            int end = Math.min(i + 1 + random.nextInt(run ? 40 : 16), size);
            byte value = (byte) ((random.nextInt(8) == 0) ? 0xFF : 0);
            while (i < end) data[i++] = run ? value : (byte) random.nextInt();
        }
        // BoolValue has to be smaller than BoolRange, which is 255 at the start
        if (data[0] == (byte) 0xFF) data[0] = 0;
        return data;
    }

}
