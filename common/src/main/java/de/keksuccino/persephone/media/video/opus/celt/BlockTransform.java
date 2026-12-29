package de.keksuccino.persephone.media.video.opus.celt;

import org.jetbrains.annotations.NotNull;

/**
 * Changes the time and frequency resolution of a band with Hadamard transforms (RFC 6716, section 4.3.4.5), and the order of the bins of several blocks.
 */
final class BlockTransform {

    private static final float HALF_ROOT = (float) Math.sqrt(0.5D);
    private static final int MAX_BLOCK_BITS = 4;
    /** For 2, 4, 8 and 16 blocks (as logarithm to the base of 2), where every result of the Hadamard transform belongs when they are sorted by time. */
    private static final byte[][] TIME_ORDERS = new byte[MAX_BLOCK_BITS + 1][];

    static {
        for (int bits = 1; bits <= MAX_BLOCK_BITS; bits++) {
            byte[] order = new byte[1 << bits];
            for (int i = 0; i < order.length; i++) {
                // The number of sign changes in a row of a Hadamard matrix (its sequency) is the reversed row number, read as a Gray code
                int sequency = Integer.reverse(i) >>> (32 - bits);
                sequency ^= sequency >> 1;
                sequency ^= sequency >> 2;
                order[i] = (byte) (order.length - 1 - sequency);
            }
            TIME_ORDERS[bits] = order;
        }
    }

    private BlockTransform() {
    }

    /**
     * One level of the Hadamard transform: replaces the values of every pair with their scaled sum and difference. It's its own inverse.
     *
     * @param distance Between the two values of a pair.
     */
    static void transform(float @NotNull [] vector, int start, int size, int distance) {
        // The inner loop goes over the pairs, because there are normally more of them than values between the two values of a pair
        for (int offset = start; offset < (start + distance); offset++) {
            for (int i = offset; i < (start + size); i += 2 * distance) {
                float first = HALF_ROOT * vector[i];
                float second = HALF_ROOT * vector[i + distance];
                vector[i] = first + second;
                vector[i + distance] = first - second;
            }
        }
    }

    /**
     * Sorts interleaved bins by their block.
     *
     * @param sorted The blocks are results of a Hadamard transform and get sorted by time too.
     * @param work Scratch memory for all values.
     */
    static void separate(float @NotNull [] vector, int start, int size, int blocks, boolean sorted, float @NotNull [] work) {
        int blockSize = size / blocks;
        byte[] order = TIME_ORDERS[Integer.numberOfTrailingZeros(blocks)];
        for (int block = 0; block < blocks; block++) {
            int target = (sorted ? order[block] : block) * blockSize;
            int source = start + block;
            for (int i = 0; i < blockSize; i++) work[target + i] = vector[source + (i * blocks)];
        }
        System.arraycopy(work, 0, vector, start, size);
    }

    /**
     * Undoes {@link #separate(float[], int, int, int, boolean, float[])}.
     */
    static void interleave(float @NotNull [] vector, int start, int size, int blocks, boolean sorted, float @NotNull [] work) {
        int blockSize = size / blocks;
        byte[] order = TIME_ORDERS[Integer.numberOfTrailingZeros(blocks)];
        for (int block = 0; block < blocks; block++) {
            int source = start + ((sorted ? order[block] : block) * blockSize);
            for (int i = 0; i < blockSize; i++) work[block + (i * blocks)] = vector[source + i];
        }
        System.arraycopy(work, 0, vector, start, size);
    }

    /**
     * Changes a bit mask of up to 8 blocks when every two blocks become one.
     */
    static int joinMask(int mask) {
        int pairs = (mask | (mask >> 1)) & 0x55;
        pairs = (pairs | (pairs >> 1)) & 0x33;
        return (pairs | (pairs >> 2)) & 0x0F;
    }

    /**
     * Changes a bit mask of up to 4 blocks when every block becomes two.
     */
    static int splitMask(int mask) {
        int bits = (mask | (mask << 2)) & 0x33;
        bits = (bits | (bits << 1)) & 0x55;
        return bits | (bits << 1);
    }

}
