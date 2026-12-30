package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.util.ByteAccess;
import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Reads the mantissas of a block, and turns them into the values of the spectrum together with their exponents (section 6.3 of the specification).<br><br>
 *
 * There are 16 quantizers (table 6.17), and each of them divides the range from -1 to 1 into a number of levels:
 * <ul>
 *     <li>0 has no bits at all.</li>
 *     <li>1 to 5 have 3 to 15 levels. That's always an odd number, so there is one for 0 in the middle. The numbers in the frame start with 0 for the lowest level.</li>
 *     <li>1, 2 and 4 put several mantissas into one group, because a single one would waste a part of its bits. The group is where its first mantissa is, and the others get taken from it when it's
 *     their turn. <b>Groups go on over the end of a channel</b>, so one that starts in a channel can end in the next one. They never go on in the next block.</li>
 *     <li>6 to 15 are normal signed numbers with 5 to 16 bits.</li>
 * </ul>
 */
final class MantissaReader {

    /** The number of levels of every quantizer. */
    private static final int[] LEVELS = { 1, 3, 5, 7, 11, 15, 32, 64, 128, 256, 512, 1024, 2048, 4096, 16384, 65536 };
    /** A bit for every quantizer that has mantissas without groups: 3 and 5 to 15. */
    private static final int SINGLE_QUANTIZERS = 0xFFE8;
    /** 64 minus the number of bits of these quantizers. A shift by it moves the first bits of a long to its end. */
    private static final byte[] SHIFTS = new byte[16];
    /** 1 for quantizers with an odd number of levels, otherwise 0. */
    private static final byte[] ODD = new byte[16];
    /** The factors for all quantizers and exponents: a level is 2 divided by the number of levels, and the exponent halves it that many times. */
    private static final float[] SCALES = new float[16 << 5];
    /** The numbers of the levels, counted from the middle one, for all groups. Every group has 4 places, which are also used by the pairs. Codes that aren't allowed give zeros. */
    private static final byte[] GROUPS_OF_3 = createGroups(3, 3, 5);
    private static final byte[] GROUPS_OF_5 = createGroups(5, 3, 7);
    private static final byte[] GROUPS_OF_11 = createGroups(11, 2, 7);

    static {
        for (int quantizer = 0; quantizer < LEVELS.length; quantizer++) {
            SHIFTS[quantizer] = (byte) (Integer.numberOfLeadingZeros(LEVELS[quantizer] - 1) + 32);
            ODD[quantizer] = (byte) (LEVELS[quantizer] & 1);
            for (int exponent = 0; exponent <= CodedChannel.MAX_EXPONENT; exponent++) SCALES[(quantizer << 5) | exponent] = Math.scalb(2.0F / LEVELS[quantizer], -exponent);
        }
    }

    /** Index of the next value in the tables with the groups. The lowest two bits are its position in the group. If they are behind the last one, a new group has to be read. */
    private int next3;
    private int next5;
    private int next11;

    /**
     * @param levels Number of levels of the quantizer.
     * @param size Number of mantissas in a group.
     * @param bits Number of bits of a group.
     */
    private static byte @NotNull [] createGroups(int levels, int size, int bits) {
        byte[] groups = new byte[4 << bits];
        int codes = (int) Math.pow(levels, size);
        for (int code = 0; code < codes; code++) {
            int rest = code;
            // The first mantissa has the highest place
            for (int i = size - 1; i >= 0; i--) {
                groups[(4 * code) + i] = (byte) ((rest % levels) - (levels / 2));
                rest /= levels;
            }
        }
        return groups;
    }

    /**
     * Has to be called at the start of every block.
     */
    void startBlock() {
        this.next3 = 3;
        this.next5 = 3;
        this.next11 = 2;
    }

    /**
     * Reads all mantissas of a channel.
     *
     * @param spectrum Gets the values from the start to the end of the channel. The largest possible value is 1.
     * @param noise Fills bins without a mantissa. If it's null, they are 0.
     */
    void read(@NotNull PacketBitReader reader, @NotNull CodedChannel channel, float @NotNull [] spectrum, @Nullable NoiseGenerator noise) {
        // This is the largest part of decoding. With the position in a local variable, it's much faster than with the methods of the reader
        byte[] data = reader.data;
        int size = reader.size;
        int position = reader.getPosition();
        byte[] exponents = channel.exponents;
        byte[] quantizers = channel.quantizers;
        int next3 = this.next3;
        int next5 = this.next5;
        int next11 = this.next11;
        int end = channel.end;
        for (int bin = channel.start; bin < end; bin++) {
            int quantizer = quantizers[bin];
            int scale = (quantizer << 5) | exponents[bin];
            int level;
            if ((SINGLE_QUANTIZERS & (1 << quantizer)) != 0) {
                int shift = SHIFTS[quantizer];
                // Without branches, because the quantizers change all the time. Flipping the highest bit of an unsigned number makes it a signed one. With 3 bits, that's -4 for the lowest level, and
                // adding 1 gives the -3 that the lowest one of 7 levels needs
                int odd = ODD[quantizer];
                level = (int) ((load(data, size, position) ^ ((long) odd << 63)) >> shift) + odd;
                position += 64 - shift;
            } else if (quantizer == 0) {
                spectrum[bin] = (noise != null) ? (noise.next() * getScale(exponents[bin])) : 0.0F;
                continue;
            } else if (quantizer == 1) {
                if ((next3 & 3) == 3) {
                    next3 = (int) (load(data, size, position) >>> 59) << 2;
                    position += 5;
                }
                level = GROUPS_OF_3[next3++];
            } else if (quantizer == 2) {
                if ((next5 & 3) == 3) {
                    next5 = (int) (load(data, size, position) >>> 57) << 2;
                    position += 7;
                }
                level = GROUPS_OF_5[next5++];
            } else {
                if ((next11 & 3) == 2) {
                    next11 = (int) (load(data, size, position) >>> 57) << 2;
                    position += 7;
                }
                level = GROUPS_OF_11[next11++];
            }
            spectrum[bin] = level * SCALES[scale];
        }
        reader.setPosition(position);
        this.next3 = next3;
        this.next5 = next5;
        this.next11 = next11;
    }

    /**
     * Returns the next bits at the top of a long, like {@link PacketBitReader} does it. Behind the end of the frame, they are zeros.
     */
    private static long load(byte @NotNull [] data, int size, int position) {
        return (long) ByteAccess.BIG_ENDIAN_LONGS.get(data, Math.min(position >>> 3, size)) << (position & 7);
    }

    /**
     * Returns the factor for all mantissas with an exponent, 2 to the power of -exponent.
     */
    static float getScale(int exponent) {
        // The first quantizer has a single level, which would be 2 wide
        return 0.5F * SCALES[exponent];
    }

}
