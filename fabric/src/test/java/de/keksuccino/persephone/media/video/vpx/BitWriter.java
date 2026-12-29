package de.keksuccino.persephone.media.video.vpx;

import java.util.Arrays;

/**
 * Writes headers that consist of plain bits.
 */
public final class BitWriter {

    private byte[] data = new byte[64];
    private int bits;

    /**
     * Writes a number, the highest bit first.
     */
    public BitWriter write(int value, int count) {
        for (int i = count - 1; i >= 0; i--) {
            if ((this.bits >> 3) == this.data.length) this.data = Arrays.copyOf(this.data, this.data.length * 2);
            this.data[this.bits >> 3] |= (byte) (((value >> i) & 1) << (7 - (this.bits & 7)));
            this.bits++;
        }
        return this;
    }

    public BitWriter write(boolean flag) {
        return this.write(flag ? 1 : 0, 1);
    }

    /**
     * Writes a flag that tells if the value is there, and then the absolute value and the sign.
     */
    public BitWriter writeOptionalSigned(int value, int count) {
        this.write(value != 0);
        return (value == 0) ? this : this.write(Math.abs(value), count).write(value < 0);
    }

    /**
     * Returns all bytes, with zeros at the end of the last one.
     */
    public byte[] toBytes() {
        return Arrays.copyOf(this.data, (this.bits + 7) >> 3);
    }

}
