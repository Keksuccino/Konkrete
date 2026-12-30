package de.keksuccino.persephone.media.video.flac;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Random;

/**
 * Makes random but valid FLAC frames that use everything the format has, also what normal encoders never do: every kind of subframe, every order, unusual precisions, escape codes and so on. The original
 * samples are known, so tests can compare them with what the decoder gives.
 */
final class RandomFlacStream {

    /** Longer unary numbers would only make the frames huge. */
    private static final int MAX_UNARY_BITS = 7;
    private static final int[][] FIXED = { {}, { 1 }, { 2, -1 }, { 3, -3, 1 }, { 4, -6, 4, -1 } };

    private final Random random;
    private final int sampleRate;
    private final int channels;
    private final int bits;
    /** The original samples of the last frame. */
    int[][] samples;
    private long sampleNumber;
    private ByteArrayOutputStream bytes;
    /** The lowest bits of this don't fill a byte yet. */
    private long pending;
    private int pendingBits;

    RandomFlacStream(long seed, int sampleRate, int channels, int bits) {
        this.random = new Random(seed);
        this.sampleRate = sampleRate;
        this.channels = channels;
        this.bits = bits;
    }

    /**
     * The signature and the stream info.
     */
    byte[] codecPrivate(int maxBlockSize) {
        ByteBuffer data = ByteBuffer.allocate(42).putInt(0x664C6143).putInt(0x80000022).putShort((short) 16).putShort((short) maxBlockSize).putShort((short) 0).putInt(0);
        return data.putInt((this.sampleRate << 12) | ((this.channels - 1) << 9) | ((this.bits - 1) << 4)).array();
    }

    byte[] nextFrame(int blockSize) {
        this.bytes = new ByteArrayOutputStream();
        this.samples = new int[this.channels][blockSize];
        int mode = (this.channels == 2) ? new int[] { 1, 8, 9, 10 }[this.random.nextInt(4)] : (this.channels - 1);
        this.writeHeader(blockSize, mode);
        long[][] signals = new long[this.channels][];
        for (int channel = 0; channel < this.channels; channel++) signals[channel] = this.createSignal(blockSize);
        if (mode >= 8) {
            // Similar channels
            if (this.random.nextBoolean()) signals[1] = this.vary(signals[0]);
        }
        for (int channel = 0; channel < this.channels; channel++) {
            for (int i = 0; i < blockSize; i++) this.samples[channel][i] = (int) signals[channel][i];
        }
        if (mode >= 8) {
            for (int i = 0; i < blockSize; i++) {
                long left = signals[0][i];
                long right = signals[1][i];
                signals[0][i] = (mode == 9) ? (left - right) : ((mode == 10) ? ((left + right) >> 1) : left);
                signals[1][i] = (mode == 9) ? right : (left - right);
            }
        }
        for (int channel = 0; channel < this.channels; channel++) this.writeSubframe(signals[channel], this.bits + (((mode >= 8) && (channel == ((mode == 9) ? 0 : 1))) ? 1 : 0));
        this.write(0, -this.pendingBits & 7);
        this.write(checksum(this.bytes.toByteArray(), 16, 0x8005), 16);
        this.sampleNumber += blockSize;
        return this.bytes.toByteArray();
    }

    private void writeHeader(int blockSize, int mode) {
        this.write(0b1111111111111001, 16);
        int log = 31 - Integer.numberOfLeadingZeros(blockSize);
        boolean powerOfTwo = (blockSize == (1 << log)) && (log >= 8) && this.random.nextBoolean();
        boolean small = (blockSize <= 256) && this.random.nextBoolean();
        int blockSizeCode = (blockSize == 192) ? 1 : (powerOfTwo ? log : (small ? 6 : 7));
        int rateCode = this.random.nextInt(4);
        if (rateCode == 1) rateCode = ((this.sampleRate % 1000) == 0) && (this.sampleRate < 256000) ? 12 : 0;
        if (rateCode == 2) rateCode = (this.sampleRate < 65536) ? 13 : 0;
        if (rateCode == 3) rateCode = ((this.sampleRate % 10) == 0) ? 14 : 0;
        int bitsCode = Arrays.asList(0, 8, 12, 0, 16, 20, 24, 32).indexOf(this.bits);
        this.write(blockSizeCode, 4);
        this.write(rateCode, 4);
        this.write(mode, 4);
        this.write(((bitsCode < 0) || this.random.nextBoolean()) ? 0 : bitsCode, 3);
        this.write(0, 1);
        this.writeNumber(this.sampleNumber);
        if (blockSizeCode == 6) this.write(blockSize - 1, 8);
        if (blockSizeCode == 7) this.write(blockSize - 1, 16);
        if (rateCode == 12) this.write(this.sampleRate / 1000, 8);
        if (rateCode == 13) this.write(this.sampleRate, 16);
        if (rateCode == 14) this.write(this.sampleRate / 10, 16);
        this.write(checksum(this.bytes.toByteArray(), 8, 0x07), 8);
    }

    private void writeNumber(long number) {
        int bytes = 1;
        while (number >= (1L << ((bytes == 1) ? 7 : ((5 * bytes) + 1)))) bytes++;
        if (bytes == 1) {
            this.write(number, 8);
            return;
        }
        this.write((0xFF00 >> bytes) & 0xFF | (number >> (6 * (bytes - 1))), 8);
        for (int i = bytes - 2; i >= 0; i--) this.write(0x80 | ((number >> (6 * i)) & 0x3F), 8);
    }

    /**
     * Samples that use the whole range or only a part of it, with or without zeros in the lowest bits.
     */
    private long[] createSignal(int length) {
        long[] signal = new long[length];
        int shift = this.random.nextBoolean() ? 0 : this.random.nextInt(this.bits);
        int size = this.random.nextBoolean() ? (this.bits - shift) : (this.random.nextInt(this.bits - shift) + 1);
        int kind = this.random.nextInt(4);
        long limit = 1L << (size - 1);
        double phase = this.random.nextDouble();
        for (int i = 0; i < length; i++) {
            long noise = this.random.nextLong(-limit, limit);
            signal[i] = switch (kind) {
                case 0 -> (i == 0) ? noise : signal[0] >> shift;
                case 1 -> noise;
                case 2 -> this.random.nextBoolean() ? -limit : (limit - 1);
                default -> Math.round((limit - 1) * Math.sin(phase * i));
            } << shift;
        }
        return signal;
    }

    private long[] vary(long[] signal) {
        long limit = (1L << (this.bits - 1)) - 1;
        long[] result = signal.clone();
        for (int i = 0; i < result.length; i++) result[i] = Math.max(-limit, Math.min(limit, result[i] + this.random.nextInt(4)));
        return result;
    }

    private void writeSubframe(long[] signal, int bits) {
        long all = 0L;
        boolean constant = true;
        for (long sample : signal) {
            all |= sample;
            constant &= sample == signal[0];
        }
        int wasted = ((all == 0L) || this.random.nextBoolean()) ? 0 : Long.numberOfTrailingZeros(all);
        long[] values = new long[signal.length];
        for (int i = 0; i < values.length; i++) values[i] = signal[i] >> wasted;
        int codedBits = bits - wasted;
        for (int attempt = 0; attempt < 20; attempt++) {
            int kind = this.random.nextInt(8);
            if ((kind == 0) && constant) {
                this.writeSubframeHeader(0, wasted);
                this.write(values[0], codedBits);
                return;
            }
            if (kind == 1) break;
            boolean fixed = kind <= 3;
            int order = fixed ? this.random.nextInt(5) : (this.random.nextInt(32) + 1);
            if (order >= values.length) continue;
            int precision = this.random.nextInt(15) + 1;
            int shift = fixed ? 0 : this.random.nextInt(16);
            int[] coefficients = fixed ? FIXED[order] : new int[order];
            for (int i = 0; !fixed && (i < order); i++) coefficients[i] = this.random.nextInt(1 << precision) - (1 << (precision - 1));
            long[] residual = predict(values, coefficients, shift);
            if (residual == null) continue;
            this.writeSubframeHeader(fixed ? (8 + order) : (31 + order), wasted);
            for (int i = 0; i < order; i++) this.write(values[i], codedBits);
            if (!fixed) {
                this.write(precision - 1, 4);
                this.write(shift, 5);
                for (int coefficient : coefficients) this.write(coefficient, precision);
            }
            this.writeResidual(residual, order);
            return;
        }
        this.writeSubframeHeader(1, wasted);
        for (long value : values) this.write(value, codedBits);
    }

    private void writeSubframeHeader(int type, int wastedBits) {
        this.write(type, 7);
        this.write((wastedBits > 0) ? 1 : 0, 1);
        if (wastedBits > 0) this.writeUnary(wastedBits - 1);
    }

    /**
     * Returns the difference to the prediction for all samples, or null if one of them needs more than 32 bits.
     */
    private static long[] predict(long[] values, int[] coefficients, int shift) {
        long[] residual = values.clone();
        for (int i = coefficients.length; i < values.length; i++) {
            long sum = 0L;
            for (int j = 0; j < coefficients.length; j++) sum += coefficients[j] * values[i - 1 - j];
            residual[i] -= sum >> shift;
            if (Math.abs(residual[i]) > Integer.MAX_VALUE) return null;
        }
        return residual;
    }

    private void writeResidual(long[] residual, int order) {
        int maxPartitionOrder = 0;
        while ((maxPartitionOrder < 15) && ((residual.length & ((2 << maxPartitionOrder) - 1)) == 0) && ((residual.length >> (maxPartitionOrder + 1)) > order)) maxPartitionOrder++;
        int partitionOrder = this.random.nextInt(maxPartitionOrder + 1);
        int partitionSize = residual.length >> partitionOrder;
        long largest = 0L;
        for (int i = order; i < residual.length; i++) largest = Math.max(largest, Math.abs(residual[i]));
        // The short parameters go up to 14, and escape codes up to 31 bits. So the largest values always need the long parameters
        int parameterBits = ((largest >= (1L << (14 + MAX_UNARY_BITS - 1))) || this.random.nextBoolean()) ? 5 : 4;
        this.write(parameterBits - 4, 2);
        this.write(partitionOrder, 4);
        for (int partition = 0; partition < (1 << partitionOrder); partition++) {
            int start = (partition == 0) ? order : (partition * partitionSize);
            this.writePartition(Arrays.copyOfRange(residual, start, (partition + 1) * partitionSize), parameterBits);
        }
    }

    private void writePartition(long[] values, int parameterBits) {
        long largest = 0L;
        for (long value : values) largest = Math.max(largest, (value < 0L) ? ~value : value);
        int size = 64 - Long.numberOfLeadingZeros(largest);
        int escapedBits = (largest == 0L) && Arrays.stream(values).allMatch(value -> value == 0L) ? 0 : (size + 1);
        if ((escapedBits <= 31) && (this.random.nextInt(4) == 0)) {
            this.write(-1, parameterBits);
            this.write(escapedBits, 5);
            for (long value : values) this.write(value, escapedBits);
            return;
        }
        int maxParameter = (1 << parameterBits) - 2;
        int minParameter = Math.max(0, (size + 1) - MAX_UNARY_BITS);
        int parameter = Math.min(maxParameter, minParameter + this.random.nextInt(MAX_UNARY_BITS + 2));
        this.write(parameter, parameterBits);
        for (long value : values) {
            long folded = (value < 0L) ? ((-2L * value) - 1L) : (2L * value);
            this.writeUnary((int) (folded >> parameter));
            this.write(folded, parameter);
        }
    }

    private void writeUnary(int value) {
        for (int i = 0; i < value; i++) this.write(0, 1);
        this.write(1, 1);
    }

    private void write(long value, int bits) {
        this.pending = (this.pending << bits) | (value & ((1L << bits) - 1L));
        this.pendingBits += bits;
        for (; this.pendingBits >= 8; this.pendingBits -= 8) this.bytes.write((int) (this.pending >> (this.pendingBits - 8)));
    }

    static int checksum(byte[] data, int bits, int polynomial) {
        int checksum = 0;
        for (byte value : data) {
            checksum ^= (value & 0xFF) << (bits - 8);
            for (int i = 0; i < 8; i++) checksum = (checksum << 1) ^ (((checksum >> (bits - 1)) & 1) * ((1 << bits) | polynomial));
        }
        return checksum;
    }

}
