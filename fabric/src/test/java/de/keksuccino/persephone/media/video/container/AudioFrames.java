package de.keksuccino.persephone.media.video.container;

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
     * @param version 8 for AC-3, 16 for E-AC-3.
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

}
