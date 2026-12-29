package de.keksuccino.persephone.media.video.vpx;

import java.util.Arrays;

/**
 * The counterpart of {@link BoolDecoder}: writes symbols that have only two values with an arithmetic coder (section 7 of RFC 6386).
 */
public final class BoolEncoder {

    private byte[] data = new byte[256];
    private int size;
    private int range = 255;
    /** The lower end of the current interval. Its highest bit is the carry of the last byte. */
    private long low;
    /** How many more bits have to get shifted into {@link #low} until the next byte is complete. */
    private int missingBits = 24;

    /**
     * @param probability The probability that the bit is 0, from 0 to 255.
     */
    public void write(boolean bit, int probability) {
        int split = 1 + (((this.range - 1) * probability) >> 8);
        if (bit) {
            this.low += split;
            this.range -= split;
        } else {
            this.range = split;
        }
        while (this.range < 128) {
            this.range <<= 1;
            this.shift();
        }
    }

    public void writeBit(boolean bit) {
        this.write(bit, 128);
    }

    /**
     * Writes a number, the highest bit first.
     */
    public void writeLiteral(int value, int bits) {
        for (int i = bits - 1; i >= 0; i--) this.writeBit(((value >> i) & 1) != 0);
    }

    /**
     * Writes a flag that tells if the value is there, and then the absolute value and the sign.
     */
    public void writeOptionalSigned(int value, int bits) {
        this.writeBit(value != 0);
        if (value == 0) return;
        this.writeLiteral(Math.abs(value), bits);
        this.writeBit(value < 0);
    }

    private void shift() {
        if ((this.low & 0x80000000L) != 0L) {
            // The carry goes through all bytes that are at their maximum
            int i = this.size - 1;
            while (this.data[i] == (byte) 0xFF) this.data[i--] = 0;
            this.data[i]++;
        }
        this.low = (this.low << 1) & 0xFFFFFFFFL;
        if (--this.missingBits > 0) return;
        if (this.size == this.data.length) this.data = Arrays.copyOf(this.data, this.size * 2);
        this.data[this.size++] = (byte) (this.low >> 24);
        this.low &= 0xFFFFFFL;
        this.missingBits = 8;
    }

    /**
     * Ends the data. Everything that a decoder reads after the last written symbol are zeros.
     */
    public byte[] finish() {
        for (int i = 0; i < 32; i++) this.shift();
        return Arrays.copyOf(this.data, this.size);
    }

}
