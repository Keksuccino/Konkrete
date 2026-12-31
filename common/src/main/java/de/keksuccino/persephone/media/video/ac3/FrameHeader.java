package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;

/**
 * The header of a frame: the synchronization information and the bit stream information "bsi" (sections 4.3.1, 4.3.2 and, for version 6, D.1.2 of the specification, and E.1.2.2 for E-AC-3). It gets
 * reused for all frames.<br><br>
 *
 * Most of it is only information for other devices, like how loud speech is on average (dialnorm), or how to mix the sound with another track. All of that gets skipped.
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
    /** The normal level of sound that gets mixed, for frames of E-AC-3 that don't tell another one. */
    private static final float DEFAULT_LEVEL = level(-2);

    // Stream types of E-AC-3 (table E.1.1)
    /** A frame that was made as E-AC-3. */
    private static final int TYPE_INDEPENDENT = 0;
    /** A frame that was converted from AC-3. */
    private static final int TYPE_CONVERTED = 2;

    /** If it's a frame of E-AC-3. */
    boolean extended;
    /** The number of blocks, 1, 2, 3 or 6. */
    int blocks;
    /** The size of the frame in 16-bit words. Only for E-AC-3. */
    int words;
    /** If the frame has additional values for devices that convert it to AC-3. Only for E-AC-3. */
    boolean convertible;
    /** fscod: 0 for 48 kHz, 1 for 44.1 kHz and 2 for 32 kHz. */
    int rateCode;
    ChannelMode mode = ChannelMode.MONO;
    /** lfeon, if there is a channel for low frequencies. */
    boolean lowFrequency;
    /** How loud the center has to be when the channels get mixed. Not used by modes without one. */
    float centerLevel;
    /** The same for the channels at the side and in the back. */
    float surroundLevel;
    /** The same for the channel for low frequencies. It's normally 0, so nobody hears it in stereo. */
    float lowFrequencyLevel;

    private static float level(int steps) {
        return (float) Math.pow(2.0D, steps * LEVEL_STEP);
    }

    /**
     * Skips a flag, and the bits that only exist if it's set.
     */
    private static void skipOptional(@NotNull PacketBitReader reader, int bits) {
        if (reader.readFlag()) reader.skip(bits);
    }

    /**
     * The number of channels, including the one for low frequencies.
     */
    int getChannels() {
        return this.mode.channels + (this.lowFrequency ? 1 : 0);
    }

    /**
     * Two programs have their own values for some information.
     */
    private int getPrograms() {
        return (this.mode == ChannelMode.TWO_PROGRAMS) ? 2 : 1;
    }

    /**
     * Reads the header, and goes to what comes behind it.
     *
     * @param reader At the start of a frame that {@link Ac3Packets#getFrameSize(byte[], int, int)} accepted.
     * @param extended If it's a frame of E-AC-3.
     */
    void read(@NotNull PacketBitReader reader, boolean extended) {
        this.extended = extended;
        this.lowFrequencyLevel = 0.0F;
        if (extended) {
            this.readExtended(reader);
        } else {
            this.readStandard(reader);
        }
        if (reader.readFlag()) reader.skip((reader.read(6) + 1) * 8); // addbsi
    }

    private void readStandard(@NotNull PacketBitReader reader) {
        this.blocks = FrameReader.MAX_BLOCKS;
        this.convertible = false;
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
        for (int program = 0; program < this.getPrograms(); program++) {
            reader.skip(5); // dialnorm
            skipOptional(reader, 8); // compr
            skipOptional(reader, 8); // langcod
            skipOptional(reader, 7); // mixlevel, roomtyp
        }
        reader.skip(2); // copyrightb, origbs
        if (version == ALTERNATE_VERSION) {
            this.readAlternateLevels(reader);
        } else {
            skipOptional(reader, 14); // timecod1
        }
        skipOptional(reader, 14); // timecod2, or xbsi2 with information about the recording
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

    private void readExtended(@NotNull PacketBitReader reader) {
        reader.skip(16); // syncword
        int type = reader.read(2);
        this.convertible = type == TYPE_INDEPENDENT;
        reader.skip(3); // substreamid
        this.words = reader.read(11) + 1;
        this.rateCode = reader.read(2);
        this.blocks = Ac3Packets.getBlocks(reader.read(2));
        this.mode = ChannelMode.of(reader.read(3));
        this.lowFrequency = reader.readFlag();
        reader.skip(5); // bsid
        for (int program = 0; program < this.getPrograms(); program++) {
            reader.skip(5); // dialnorm
            skipOptional(reader, 8); // compr
        }
        this.centerLevel = DEFAULT_LEVEL;
        this.surroundLevel = DEFAULT_LEVEL;
        if (reader.readFlag()) this.readMixing(reader);
        if (reader.readFlag()) this.skipInformation(reader);
        boolean complete = this.blocks == FrameReader.MAX_BLOCKS;
        if (this.convertible && !complete) reader.skip(1); // convsync
        if ((type == TYPE_CONVERTED) && (complete || reader.readFlag())) reader.skip(6); // blkid, frmsizecod
    }

    /**
     * Reads the mixing metadata. Only the levels for normal stereo sound are important here. The rest is for mixing two programs, like a movie and the description of what happens in it.
     */
    private void readMixing(@NotNull PacketBitReader reader) {
        if (this.mode.ordinal() > ChannelMode.STEREO.ordinal()) reader.skip(2); // dmixmod
        if (this.mode.hasCenterLevel()) {
            reader.skip(3); // ltrtcmixlev
            this.centerLevel = ALTERNATE_CENTER_LEVELS[reader.read(3)];
        }
        if (this.mode.hasSurroundLevel()) {
            reader.skip(3); // ltrtsurmixlev
            this.surroundLevel = ALTERNATE_SURROUND_LEVELS[reader.read(3)];
        }
        // lfemixlevcod is in steps of 1 dB, and section E.2.9 tells how to mix it
        if (this.lowFrequency && reader.readFlag()) this.lowFrequencyLevel = (float) Math.pow(10.0D, ((10.0D - reader.read(5)) - 4.5D) / 20.0D);
        if (!this.convertible) return;
        for (int program = 0; program < this.getPrograms(); program++) skipOptional(reader, 6); // pgmscl
        skipOptional(reader, 6); // extpgmscl
        switch (reader.read(2)) { // mixdef
            case 1 -> reader.skip(5);
            case 2 -> reader.skip(12);
            case 3 -> reader.skip((reader.read(5) + 2) * 8);
            default -> {
            }
        }
        if (this.mode.ordinal() < ChannelMode.STEREO.ordinal()) {
            for (int program = 0; program < this.getPrograms(); program++) skipOptional(reader, 8 + 6); // panmean, paninfo
        }
        if (!reader.readFlag()) return;
        if (this.blocks == 1) {
            reader.skip(5); // blkmixcfginfo
        } else {
            for (int block = 0; block < this.blocks; block++) skipOptional(reader, 5);
        }
    }

    /**
     * Skips the informational metadata.
     */
    private void skipInformation(@NotNull PacketBitReader reader) {
        reader.skip(3 + 1 + 1); // bsmod, copyrightb, origbs
        if (this.mode == ChannelMode.STEREO) reader.skip(2 + 2); // dsurmod, dheadphonmod
        if (this.mode.ordinal() >= ChannelMode.FRONT_2_SIDE_2.ordinal()) reader.skip(2); // dsurexmod
        for (int program = 0; program < this.getPrograms(); program++) skipOptional(reader, 5 + 2 + 1); // mixlevel, roomtyp, adconvtyp
        reader.skip(1); // sourcefscod
    }

}
