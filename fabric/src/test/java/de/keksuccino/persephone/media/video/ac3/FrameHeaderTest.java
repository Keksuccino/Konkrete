package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import de.keksuccino.persephone.media.video.vpx.BitWriter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrameHeaderTest {

    /** The specification rounds the levels to 0.1 dB. */
    private static final double TOLERANCE = 0.01D;

    /** The codes and their levels in dB, from tables D.2.4, D.2.6 and section E.2.9 of the specification. */
    @ParameterizedTest
    @CsvSource({ "0,3,0,3.0,-1.5,5.5", "2,4,5,0.0,-3.0,0.5", "4,5,10,-3.0,-4.5,-4.5", "6,6,31,-6.0,-6.0,-25.5" })
    void framesCanTellTheirMixLevels(int center, int surround, int lowFrequency, double centerLevel, double surroundLevel, double lowFrequencyLevel) {
        FrameHeader header = new FrameHeader();
        // The levels for matrix surround come before the ones for normal stereo sound
        BitWriter bits = start().write(true).write(2, 2).write(1, 3).write(center, 3).write(1, 3).write(surround, 3).write(true).write(lowFrequency, 5);
        read(header, bits);
        assertEquals(toFactor(centerLevel), header.centerLevel, TOLERANCE);
        assertEquals(toFactor(surroundLevel), header.surroundLevel, TOLERANCE);
        assertEquals(toFactor(lowFrequencyLevel), header.lowFrequencyLevel, TOLERANCE);

        // Nothing of it stays for the next frame
        read(header, start().write(false));
        assertEquals(toFactor(-3.0D), header.centerLevel, TOLERANCE);
        assertEquals(toFactor(-3.0D), header.surroundLevel, TOLERANCE);
        assertEquals(0.0F, header.lowFrequencyLevel);
    }

    @Test
    void channelsCanBeLeftOut() {
        FrameHeader header = new FrameHeader();
        read(header, start().write(true).write(2, 2).write(1, 3).write(7, 3).write(1, 3).write(7, 3).write(false));
        assertEquals(0.0F, header.centerLevel);
        assertEquals(0.0F, header.surroundLevel);
        assertEquals(0.0F, header.lowFrequencyLevel);
    }

    /**
     * A frame of E-AC-3 with 5.1 channels, until behind compre.
     */
    private static BitWriter start() {
        return new BitWriter().write(0x0B77, 16).write(0, 5).write(99, 11).write(0, 2).write(3, 2).write(7, 3).write(true).write(16, 5).write(31, 5).write(false);
    }

    private static void read(FrameHeader header, BitWriter bits) {
        byte[] data = bits.write(0, 100).toBytes();
        PacketBitReader reader = new PacketBitReader();
        reader.start(data, 0, data.length);
        header.read(reader, true);
        assertEquals(ChannelMode.FRONT_3_SIDE_2, header.mode);
        assertTrue(header.lowFrequency);
    }

    private static double toFactor(double decibels) {
        return Math.pow(10.0D, decibels / 20.0D);
    }

}
