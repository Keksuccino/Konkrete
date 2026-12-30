package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;

/**
 * The header of a frame: the synchronization information and the bit stream information "bsi" (sections 4.3.1, 4.3.2 and, for version 6, D.1.2 of the specification). It gets reused for all
 * frames.<br><br>
 *
 * Most of it is only information for other devices, like how loud speech is on average (dialnorm). All of that gets skipped.
 */
final class FrameHeader {

    /** The version that uses the two time codes, which nobody ever needed, for better mix levels instead. */
    private static final int ALTERNATE_VERSION = 6;
    /** The factors are powers of 2 with a quarter as step, that's 1.5 dB. */
    private static final double LEVEL_STEP = 0.25D;
    /** From table 4.4. The last one is reserved and should count as the value in the middle, same for the surround level. */
    private static final float[] CENTER_LEVELS = { level(-2), level(-3), level(-4), level(-3) };
    /** From table 4.5. */
    private static final float[] SURROUND_LEVELS = { level(-2), level(-4), 0.0F, level(-4) };
    /** From table D.1.4. */
    private static final float[] ALTERNATE_CENTER_LEVELS = { level(2), level(1), level(0), level(-1), level(-2), level(-3), level(-4), 0.0F };
    /** From table D.1.5. The first three are reserved and should count as the one after them. */
    private static final float[] ALTERNATE_SURROUND_LEVELS = { level(-1), level(-1), level(-1), level(-1), level(-2), level(-3), level(-4), 0.0F };

    /** fscod: 0 for 48 kHz, 1 for 44.1 kHz and 2 for 32 kHz. */
    int rateCode;
    ChannelMode mode = ChannelMode.MONO;
    /** lfeon, if there is a channel for low frequencies. */
    boolean lowFrequency;
    /** How loud the center has to be when the channels get mixed. Not used by modes without one. */
    float centerLevel;
    /** The same for the channels at the side and in the back. */
    float surroundLevel;

    private static float level(int steps) {
        return (float) Math.pow(2.0D, steps * LEVEL_STEP);
    }

    /**
     * Reads the header, and goes to the first block behind it.
     *
     * @param reader At the start of a frame that {@link Ac3Packets#getFrameSize(byte[], int, int)} accepted.
     */
    void read(@NotNull PacketBitReader reader) {
        reader.skip(32); // syncword, crc1
        this.rateCode = reader.read(2);
        reader.skip(6); // frmsizecod
        int version = reader.read(5);
        reader.skip(3); // bsmod
        this.mode = ChannelMode.of(reader.read(3));
        this.centerLevel = CENTER_LEVELS[this.mode.hasCenterLevel() ? reader.read(2) : 0];
        this.surroundLevel = SURROUND_LEVELS[this.mode.hasSurroundLevel() ? reader.read(2) : 0];
        if (this.mode == ChannelMode.STEREO) reader.skip(2); // dsurmod
        this.lowFrequency = reader.readFlag();
        skipProgramInformation(reader);
        if (this.mode == ChannelMode.TWO_PROGRAMS) skipProgramInformation(reader);
        reader.skip(2); // copyrightb, origbs
        if (version == ALTERNATE_VERSION) {
            this.readAlternateLevels(reader);
        } else {
            skipOptional(reader, 14); // timecod1
        }
        skipOptional(reader, 14); // timecod2, or xbsi2 with information about the recording
        if (reader.readFlag()) reader.skip((reader.read(6) + 1) * 8); // addbsi
    }

    /**
     * Skips dialnorm, compr, langcod, mixlevel and roomtyp.
     */
    private static void skipProgramInformation(@NotNull PacketBitReader reader) {
        reader.skip(5);
        skipOptional(reader, 8);
        skipOptional(reader, 8);
        skipOptional(reader, 7);
    }

    /**
     * Skips a flag, and the bits that only exist if it's set.
     */
    private static void skipOptional(@NotNull PacketBitReader reader, int bits) {
        if (reader.readFlag()) reader.skip(bits);
    }

    /**
     * Reads xbsi1. It has levels for two ways of mixing. The ones for normal stereo sound replace the ones from before.
     */
    private void readAlternateLevels(@NotNull PacketBitReader reader) {
        if (!reader.readFlag()) return;
        reader.skip(2 + 3 + 3); // dmixmod, ltrtcmixlev, ltrtsurmixlev
        this.centerLevel = ALTERNATE_CENTER_LEVELS[reader.read(3)];
        this.surroundLevel = ALTERNATE_SURROUND_LEVELS[reader.read(3)];
    }

}
