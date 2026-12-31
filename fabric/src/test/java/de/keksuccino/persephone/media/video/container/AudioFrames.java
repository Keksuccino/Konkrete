package de.keksuccino.persephone.media.video.container;

import de.keksuccino.persephone.media.video.vpx.BitWriter;
import java.util.Arrays;

/**
 * Packets of codecs that tell their format in every frame. Only the headers are real, which is all that containers look at.
 */
public final class AudioFrames {

    /** MPEG-1 Layer III with 128 kbit/s, 44100 Hz and stereo sound. */
    public static final int MP3_STEREO = 0xFFFB9000;
    /** MPEG-1 Layer III with 128 kbit/s, 48000 Hz and mono sound. */
    public static final int MP3_MONO = 0xFFFB94C0;
    /** The same as {@link #MP3_STEREO}, but Layer II, which is another codec. */
    public static final int MP2 = 0xFFFD9000;

    private AudioFrames() {
    }

    /**
     * @param header One of the constants.
     * @param seed Makes frames different.
     */
    public static byte[] mpeg(int header, int seed) {
        byte[] frame = new byte[((header & 0x0C00) == 0x0400) ? 384 : 417];
        Arrays.fill(frame, (byte) seed);
        for (int i = 0; i < 4; i++) frame[i] = (byte) (header >> (24 - (8 * i)));
        return frame;
    }

    /**
     * AC-3 with 64 kbit/s and 48000 Hz.
     *
     * @param version 0 to 8.
     * @param surround If it has 5.1 channels instead of stereo.
     */
    public static byte[] ac3(int version, boolean surround) {
        byte[] frame = new byte[256];
        frame[0] = 0x0B;
        frame[1] = 0x77;
        // The sample rate and the size
        frame[4] = 8;
        frame[5] = (byte) (version << 3);
        // The mode, mix levels, and the last bit is for the subwoofer
        frame[6] = (byte) (surround ? 0b111_01_01_1 : 0b010_00_000);
        return frame;
    }

    /**
     * A frame of E-AC-3 with 48000 Hz and 200 bytes.
     *
     * @param type 0 for the frames of a program, 1 for dependent frames with more channels.
     * @param program The number of the program, or the one of the dependent frame.
     * @param blockCode 0 to 3 for 1, 2, 3 or 6 blocks with 256 samples.
     * @param mode The channels (acmod): 1 is mono, 2 stereo, 6 four channels and 7 five of them.
     * @param subwoofer If there is another channel for it.
     */
    public static byte[] eac3(int type, int program, int blockCode, int mode, boolean subwoofer) {
        byte[] frame = new byte[200];
        frame[0] = 0x0B;
        frame[1] = 0x77;
        frame[2] = (byte) ((type << 6) | (program << 3));
        frame[3] = 99;
        frame[4] = (byte) ((blockCode << 4) | (mode << 1) | (subwoofer ? 1 : 0));
        frame[5] = (byte) (16 << 3);
        return frame;
    }

    /**
     * A dependent frame of E-AC-3 with 6 blocks and a map that tells where its channels are.
     *
     * @param map The 16 bits of table E.1.4, the first one is the highest.
     * @param compr If there is a compr in front of the map.
     */
    public static byte[] eac3WithMap(int mode, boolean subwoofer, int map, boolean compr) {
        byte[] frame = eac3(1, 0, 3, mode, subwoofer);
        BitWriter bits = new BitWriter().write(16, 5);
        for (int i = (mode == 0) ? 2 : 1; i > 0; i--) {
            bits.write(31, 5).write(compr); // dialnorm, compre
            if (compr) bits.write(0xA5, 8);
        }
        byte[] header = bits.write(true).write(map, 16).toBytes();
        System.arraycopy(header, 0, frame, 5, header.length);
        return frame;
    }

    /**
     * Sound with 7.1 channels: a normal 5.1 mix with 1792 bytes, and a dependent frame that replaces its two channels at the sides and adds two in the back.
     */
    public static byte[] surround71() {
        byte[] main = Arrays.copyOf(eac3(0, 0, 3, 7, true), 1792);
        main[2] = (1792 / 2 - 1) >> 8;
        main[3] = (byte) (1792 / 2 - 1);
        byte[] dependent = eac3WithMap(6, false, 0b00011010_00000000, false);
        byte[] packet = Arrays.copyOf(main, main.length + dependent.length);
        System.arraycopy(dependent, 0, packet, main.length, dependent.length);
        return packet;
    }

}
