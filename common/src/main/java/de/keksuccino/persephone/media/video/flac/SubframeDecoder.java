package de.keksuccino.persephone.media.video.flac;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Decodes subframes, the samples of one channel in a frame (section 9.2). Not thread-safe.<br><br>
 *
 * There are two methods, because of a single special case: the difference of two channels with 32 bits needs 33 bits, so it doesn't fit into an int. Everything else uses the fast one.
 */
final class SubframeDecoder {

    private static final int CONSTANT = 0;
    private static final int VERBATIM = 1;
    private static final int FIRST_FIXED = 8;
    private static final int LAST_FIXED = 12;
    private static final int FIRST_LINEAR = 32;

    private final LinearPredictor predictor = new LinearPredictor();
    /** What {@link #readHeader(PacketBitReader)} found. */
    private int type;
    private int wastedBits;

    /**
     * Reads a subframe.
     *
     * @param bits The size of the samples, 4 to 32.
     * @param samples Gets the samples, starting with index 0.
     * @return False if the subframe is broken.
     */
    boolean decode(@NotNull PacketBitReader reader, int bits, int @NotNull [] samples, int blockSize) {
        if (!this.readHeader(reader) || (this.wastedBits >= bits)) return false;
        int codedBits = bits - this.wastedBits;
        if (this.type == CONSTANT) {
            Arrays.fill(samples, 0, blockSize, reader.readSigned(codedBits));
        } else if (this.type == VERBATIM) {
            readSamples(reader, codedBits, samples, blockSize);
        } else {
            boolean linear = this.type >= FIRST_LINEAR;
            int order = this.getOrder();
            if (order > blockSize) return false;
            readSamples(reader, codedBits, samples, order);
            if ((linear && !this.predictor.read(reader, order)) || !ResidualReader.read(reader, samples, order, blockSize)) return false;
            if (linear) {
                this.predictor.restore(samples, blockSize, codedBits);
            } else {
                FixedPredictor.restore(samples, blockSize, order);
            }
        }
        if (this.wastedBits > 0) {
            for (int i = 0; i < blockSize; i++) samples[i] <<= this.wastedBits;
        }
        return !reader.isExhausted();
    }

    /**
     * Reads a subframe whose samples have 33 bits. That's rare, so it's made to be short and not to be fast.
     *
     * @param residual Scratch memory for a value per sample.
     * @param samples Gets the samples, starting with index 0.
     * @return False if the subframe is broken.
     */
    boolean decodeWide(@NotNull PacketBitReader reader, int @NotNull [] residual, long @NotNull [] samples, int blockSize) {
        if (!this.readHeader(reader) || (this.wastedBits > 32)) return false;
        int codedBits = 33 - this.wastedBits;
        if (this.type == CONSTANT) {
            Arrays.fill(samples, 0, blockSize, readWide(reader, codedBits));
        } else if (this.type == VERBATIM) {
            for (int i = 0; i < blockSize; i++) samples[i] = readWide(reader, codedBits);
        } else {
            int order = this.getOrder();
            if (order > blockSize) return false;
            for (int i = 0; i < order; i++) samples[i] = readWide(reader, codedBits);
            if (this.type < FIRST_LINEAR) {
                this.predictor.setFixed(order);
            } else if (!this.predictor.read(reader, order)) {
                return false;
            }
            if (!ResidualReader.read(reader, residual, order, blockSize)) return false;
            this.predictor.restoreWide(residual, samples, blockSize);
        }
        for (int i = 0; i < blockSize; i++) samples[i] <<= this.wastedBits;
        return !reader.isExhausted();
    }

    /**
     * Reads the type of a subframe and how many of the lowest bits of all samples are 0 and got left out ("wasted bits"). Sections 9.2.1 and 9.2.2.
     *
     * @return False if the type isn't valid.
     */
    private boolean readHeader(@NotNull PacketBitReader reader) {
        // The first bit is always 0, so a header with a 1 there has a type that is too large
        this.type = reader.read(7);
        this.wastedBits = (reader.read(1) != 0) ? (reader.readUnary() + 1) : 0;
        return (this.type <= VERBATIM) || ((this.type >= FIRST_FIXED) && (this.type <= LAST_FIXED)) || ((this.type >= FIRST_LINEAR) && (this.type < (FIRST_LINEAR + LinearPredictor.MAX_ORDER)));
    }

    /**
     * How many samples before a sample its prediction needs.
     */
    private int getOrder() {
        return (this.type >= FIRST_LINEAR) ? ((this.type - FIRST_LINEAR) + 1) : (this.type - FIRST_FIXED);
    }

    private static void readSamples(@NotNull PacketBitReader reader, int bits, int @NotNull [] samples, int count) {
        for (int i = 0; i < count; i++) samples[i] = reader.readSigned(bits);
    }

    private static long readWide(@NotNull PacketBitReader reader, int bits) {
        return (bits <= 32) ? reader.readSigned(bits) : (((long) reader.readSigned(bits - 32) << 32) | (reader.read(32) & 0xFFFFFFFFL));
    }

}
