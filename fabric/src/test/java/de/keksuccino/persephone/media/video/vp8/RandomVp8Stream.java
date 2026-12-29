package de.keksuccino.persephone.media.video.vp8;

import de.keksuccino.persephone.media.video.vpx.BoolEncoder;
import de.keksuccino.persephone.media.video.vpx.RandomData;
import org.jetbrains.annotations.NotNull;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * Creates valid VP8 videos that use everything that the format has, also the things that no encoder uses. The first part of the frame headers has random values, and everything after it
 * consists of random bytes, see {@link RandomData}: the probabilities, modes, motion vectors and coefficients. The same seed always gives the same video.<br><br>
 *
 * Decoders can give different results when huge coefficients overflow the transforms. So seeds are only useful for tests after another decoder confirmed the pictures. Some rules of the format
 * are easy to miss, even for popular decoders. Only few videos depend on them ({@link #RARE}), so that a mistake there doesn't hide all others.
 */
public final class RandomVp8Stream {

    private static final int SEGMENTS = 4;
    private static final int MAX_QUANTIZER = 127;
    private static final int MAX_LEVEL = 63;
    /** How often a frame uses a rule that's easy to miss, in percent. */
    private static final int RARE = 8;

    private final Random random;
    /** The average amount of random data for coefficients, in quarters of a byte per macroblock. */
    private final int density;
    private final int maxQuantizer;
    private final boolean sizeChanges;
    /** -1 if every frame has another version. */
    private final int version;
    private int width;
    private int height;
    private boolean absoluteSegments;
    private final int[] segmentQuantizers = new int[SEGMENTS];
    private final int[] segmentLevels = new int[SEGMENTS];
    private boolean segmentsBefore;

    private RandomVp8Stream(long seed) {
        this.random = new Random(seed);
        this.density = 1 << this.random.nextInt(10);
        this.maxQuantizer = this.chance(80) ? 40 : MAX_QUANTIZER;
        this.sizeChanges = this.chance(30);
        this.version = this.chance(50) ? 0 : (this.random.nextInt(5) - 1);
        this.chooseSize();
    }

    /**
     * @return The data of the packets. Some of them have hidden frames.
     */
    @NotNull
    public static List<byte[]> create(long seed) {
        RandomVp8Stream stream = new RandomVp8Stream(seed);
        List<byte[]> packets = new ArrayList<>();
        packets.add(stream.createFrame(true));
        for (int i = stream.random.nextInt(12); i >= 0; i--) packets.add(stream.createFrame(stream.chance(6)));
        return packets;
    }

    private void chooseSize() {
        boolean tiny = this.chance(15);
        this.width = 1 + this.random.nextInt(tiny ? 20 : 200);
        this.height = 1 + this.random.nextInt(tiny ? 20 : 200);
    }

    private boolean chance(int percent) {
        return this.random.nextInt(100) < percent;
    }

    private byte[] createFrame(boolean key) {
        if (key) {
            if (this.sizeChanges) this.chooseSize();
            this.absoluteSegments = false;
            Arrays.fill(this.segmentQuantizers, 0);
            Arrays.fill(this.segmentLevels, 0);
        }
        int partitionsLog2 = this.random.nextInt(4);
        byte[] firstPartition = this.createFirstPartition(key, partitionsLog2);
        ByteArrayOutputStream frame = new ByteArrayOutputStream();
        int version = (this.version < 0) ? this.random.nextInt(4) : this.version;
        write(frame, (key ? 0 : 1) | (version << 1) | (this.chance(88) ? 16 : 0) | (firstPartition.length << 5), 3);
        if (key) {
            write(frame, 0x2A019D, 3);
            // The two highest bits tell players how much they should scale the picture
            write(frame, this.width | (this.random.nextInt(4) << 14), 2);
            write(frame, this.height | (this.random.nextInt(4) << 14), 2);
        }
        frame.writeBytes(firstPartition);
        this.writeCoefficients(frame, 1 << partitionsLog2);
        return frame.toByteArray();
    }

    private static void write(ByteArrayOutputStream frame, int value, int bytes) {
        for (int i = 0; i < bytes; i++) frame.write(value >> (8 * i));
    }

    /** Section 9.2 and the following ones. */
    private byte[] createFirstPartition(boolean key, int partitionsLog2) {
        BoolEncoder encoder = new BoolEncoder();
        if (key) {
            // Color space and clamping type
            encoder.writeLiteral(this.random.nextInt(4), 2);
        }
        int quantizer = this.random.nextInt(this.maxQuantizer + 1);
        int level = this.chance(85) ? this.random.nextInt(MAX_LEVEL + 1) : 0;
        this.writeSegmentation(encoder, key, quantizer, level);
        encoder.writeBit(this.chance(30));
        encoder.writeLiteral(level, 6);
        encoder.writeLiteral(this.random.nextBoolean() ? this.random.nextInt(8) : 0, 3);
        this.writeLevelDeltas(encoder);
        encoder.writeLiteral(partitionsLog2, 2);
        encoder.writeLiteral(quantizer, 7);
        boolean quantizerDeltas = this.chance(25);
        for (int i = 0; i < 5; i++) this.writeOptional(encoder, quantizerDeltas ? 60 : 0, this.random.nextInt(31) - 15, 4);
        if (!key) this.writeReferenceUpdates(encoder);
        // refresh_entropy_probs, and refresh_last for all but key frames
        encoder.writeLiteral(this.random.nextInt(key ? 2 : 4), key ? 1 : 2);
        int macroblocks = this.countMacroblocks(0, 1);
        byte[] data = RandomData.create(this.random, 1 + this.random.nextInt(40 + (macroblocks * 12)), macroblocks * 12);
        for (byte value : data) encoder.writeLiteral(value & 0xFF, 8);
        return encoder.finish();
    }

    /** Section 9.3. The values of the segments replace the quantizer and the filter level of the frame, or they get added to them. */
    private void writeSegmentation(BoolEncoder encoder, boolean key, int quantizer, int level) {
        boolean enabled = this.chance(40);
        encoder.writeBit(enabled);
        // Rare: frames without segments don't change the map, so later frames can go on with it. And key frames that don't have a new map start with an empty one.
        boolean updateMap = this.chance(60) || ((key || !this.segmentsBefore) && !this.chance(RARE));
        this.segmentsBefore = enabled;
        if (!enabled) return;
        encoder.writeBit(updateMap);
        // Rare: the sums get clamped before the other deltas of the frame get added, and once more after it
        boolean outside = this.chance(RARE);
        boolean updateData = this.chance(40) || (!outside && !this.fitsSegments(quantizer, level));
        encoder.writeBit(updateData);
        if (updateData) {
            this.absoluteSegments = this.random.nextBoolean();
            encoder.writeBit(this.absoluteSegments);
            this.writeSegmentValues(encoder, this.segmentQuantizers, this.maxQuantizer, this.absoluteSegments ? 0 : (outside ? (this.maxQuantizer >> 1) : quantizer), 7);
            this.writeSegmentValues(encoder, this.segmentLevels, MAX_LEVEL, this.absoluteSegments ? 0 : (outside ? (MAX_LEVEL >> 1) : level), 6);
        }
        for (int i = 0; updateMap && (i < (SEGMENTS - 1)); i++) {
            boolean coded = this.chance(80);
            encoder.writeBit(coded);
            if (coded) encoder.writeLiteral(this.random.nextInt(256), 8);
        }
    }

    private boolean fitsSegments(int quantizer, int level) {
        for (int i = 0; !this.absoluteSegments && (i < SEGMENTS); i++) {
            if (((quantizer + this.segmentQuantizers[i]) & ~MAX_QUANTIZER) != 0) return false;
            if (((level + this.segmentLevels[i]) & ~MAX_LEVEL) != 0) return false;
        }
        return true;
    }

    private void writeSegmentValues(BoolEncoder encoder, int[] values, int limit, int base, int bits) {
        for (int i = 0; i < SEGMENTS; i++) {
            int value = this.random.nextInt(limit + 1) - base;
            values[i] = this.writeOptional(encoder, 60, value, bits) ? value : 0;
        }
    }

    private void writeLevelDeltas(BoolEncoder encoder) {
        boolean enabled = this.chance(60);
        encoder.writeBit(enabled);
        if (!enabled) return;
        boolean update = this.random.nextBoolean();
        encoder.writeBit(update);
        // 4 reference frames and 4 modes
        for (int i = 0; update && (i < 8); i++) this.writeOptional(encoder, 40, this.random.nextInt(127) - 63, 6);
    }

    /** Section 9.7: golden and altref can get the new frame, or one of the other references. */
    private void writeReferenceUpdates(BoolEncoder encoder) {
        boolean golden = this.chance(25);
        boolean altref = this.chance(25);
        encoder.writeBit(golden);
        encoder.writeBit(altref);
        int goldenSource = golden ? 0 : this.random.nextInt(3);
        int altrefSource = altref ? 0 : this.random.nextInt(3);
        // Rare: altref gets its copy first, so a golden frame that copies altref gets the new one
        if ((goldenSource == 2) && !this.chance(RARE)) altrefSource = 0;
        if (!golden) encoder.writeLiteral(goldenSource, 2);
        if (!altref) encoder.writeLiteral(altrefSource, 2);
        // The sign biases
        encoder.writeLiteral(this.random.nextInt(4), 2);
    }

    /** Writes a flag that tells if there is a value, then the absolute value and the sign. */
    private boolean writeOptional(BoolEncoder encoder, int percent, int value, int bits) {
        boolean coded = this.chance(percent);
        encoder.writeBit(coded);
        if (!coded) return false;
        encoder.writeLiteral(Math.abs(value), bits);
        encoder.writeBit(value < 0);
        return true;
    }

    /** The partitions with the coefficients. Each of them has every n-th row of macroblocks. */
    private void writeCoefficients(ByteArrayOutputStream frame, int partitions) {
        byte[][] data = new byte[partitions][];
        for (int i = 0; i < partitions; i++) {
            int macroblocks = this.countMacroblocks(i, partitions);
            data[i] = RandomData.create(this.random, 1 + this.random.nextInt(1 + ((macroblocks * this.density) >> 1)), macroblocks * 25);
        }
        for (int i = 0; i < (partitions - 1); i++) write(frame, data[i].length, 3);
        for (byte[] partition : data) frame.writeBytes(partition);
    }

    private int countMacroblocks(int partition, int partitions) {
        int rows = (((this.height + 15) >> 4) + partitions - 1 - partition) / partitions;
        return ((this.width + 15) >> 4) * rows;
    }

}
