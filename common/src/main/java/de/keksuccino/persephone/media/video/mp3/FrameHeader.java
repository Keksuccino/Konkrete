package de.keksuccino.persephone.media.video.mp3;

/**
 * The header of a frame (section 4.2.2). It has 4 bytes, and all methods get them as one int with the first byte at the top. Except for {@link #isValid(int)}, all of them need a valid header.<br><br>
 *
 * The emphasis (table 12) gets ignored, so the sound comes out exactly like it's stored. The same goes for the copyright and all other flags that no method in here is made for.
 */
final class FrameHeader {

    /** Number of bytes. */
    static final int SIZE = 4;
    /** Number of bytes of the checksum that can follow. */
    static final int CHECKSUM_SIZE = 2;
    /** Everything that is the same in all frames of a track: the version, the layer and the sample rate. */
    private static final int TRACK_MASK = 0xFFFE0C00;
    /** From table 8, in kilobits per second. 0 is the "free format", where the header doesn't tell it. */
    private static final int[] BITRATES_MPEG1 = { 0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320 };
    /** MPEG-2.5 officially only goes up to 64, but there are files with more. */
    private static final int[] BITRATES_MPEG2 = { 0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160 };
    /** From table 9, for MPEG-1. MPEG-2 has half of it and MPEG-2.5 a quarter. */
    private static final int[] SAMPLE_RATES = { 44100, 48000, 32000 };

    private FrameHeader() {
    }

    /**
     * If this is a header of a frame with Layer III (section 4.3.2). About one of 15000 random numbers is one too.
     */
    static boolean isValid(int header) {
        return isValidForAnyLayer(header) && (((header >> 17) & 3) == 1);
    }

    /**
     * If this is a header of a frame with Layer I or II.
     */
    static boolean isOtherLayer(int header) {
        return isValidForAnyLayer(header) && (((header >> 17) & 3) > 1);
    }

    private static boolean isValidForAnyLayer(int header) {
        boolean sync = (header >>> 21) == 0x7FF;
        boolean version = ((header >> 19) & 3) != 1;
        return sync && version && (((header >> 12) & 15) != 15) && (((header >> 10) & 3) != 3);
    }

    /**
     * If both headers can belong to the same track.
     */
    static boolean isSameTrack(int header, int other) {
        return ((header ^ other) & TRACK_MASK) == 0;
    }

    static boolean isMpeg1(int header) {
        return ((header >> 19) & 3) == 3;
    }

    private static boolean isMpeg25(int header) {
        return ((header >> 19) & 3) == 0;
    }

    static int getGranules(int header) {
        return isMpeg1(header) ? 2 : 1;
    }

    /**
     * Samples per channel in the frame.
     */
    static int getSamples(int header) {
        return getGranules(header) * FrameDecoder.GRANULE_SAMPLES;
    }

    static int getSampleRate(int header) {
        int rate = SAMPLE_RATES[(header >> 10) & 3];
        if (isMpeg1(header)) return rate;
        return isMpeg25(header) ? (rate / 4) : (rate / 2);
    }

    /**
     * If frames can have this sample rate.
     */
    static boolean isSampleRate(int sampleRate) {
        for (int rate : SAMPLE_RATES) {
            if ((sampleRate == rate) || (sampleRate == (rate / 2)) || (sampleRate == (rate / 4))) return true;
        }
        return false;
    }

    /**
     * A number from 0 to 8 for every sample rate: first the ones of MPEG-1, then MPEG-2 and MPEG-2.5, always in the order of the header.
     */
    static int getSampleRateIndex(int header) {
        int group = isMpeg1(header) ? 0 : (isMpeg25(header) ? 6 : 3);
        return group + ((header >> 10) & 3);
    }

    static int getChannels(int header) {
        return (((header >> 6) & 3) == 3) ? 1 : 2;
    }

    static boolean hasChecksum(int header) {
        return ((header >> 16) & 1) == 0;
    }

    /**
     * If the frame has mid and side instead of left and right (table 11).
     */
    static boolean isMidSide(int header) {
        return (((header >> 6) & 3) == 1) && (((header >> 5) & 1) != 0);
    }

    /**
     * If the upper frequencies of the frame are only stored once for both channels (table 11).
     */
    static boolean isIntensity(int header) {
        return (((header >> 6) & 3) == 1) && (((header >> 4) & 1) != 0);
    }

    /**
     * Number of bytes of the side info (table 13).
     */
    static int getSideInfoSize(int header) {
        if (isMpeg1(header)) return (getChannels(header) == 1) ? 17 : 32;
        return (getChannels(header) == 1) ? 9 : 17;
    }

    /**
     * Number of bytes in front of the main data: the header, the checksum and the side info. No complete frame is shorter.
     */
    static int getMainDataOffset(int header) {
        return SIZE + (hasChecksum(header) ? CHECKSUM_SIZE : 0) + getSideInfoSize(header);
    }

    /**
     * If the header doesn't tell the length of the frame. All frames of such a track have the same length then, except for the padding.
     */
    static boolean isFreeFormat(int header) {
        return ((header >> 12) & 15) == 0;
    }

    /**
     * 1 if the frame has an additional byte. That's for bitrates that aren't a whole number of bytes per frame.
     */
    static int getPadding(int header) {
        return (header >> 9) & 1;
    }

    /**
     * Number of bytes of the whole frame, including the header (section 4.3.2). Not for the free format.
     */
    static int getLength(int header) {
        int bitrate = (isMpeg1(header) ? BITRATES_MPEG1 : BITRATES_MPEG2)[(header >> 12) & 15];
        return ((getSamples(header) / 8) * 1000 * bitrate) / getSampleRate(header) + getPadding(header);
    }

}
