package de.keksuccino.persephone.media.video.mp3;

import de.keksuccino.persephone.media.util.ByteAccess;
import de.keksuccino.persephone.media.video.audio.ChecksumTrust;
import de.keksuccino.persephone.media.video.audio.Crc16;
import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import org.jetbrains.annotations.NotNull;

/**
 * The settings of a frame, right behind its header and the optional checksum (table 4, section 4.2.4).
 */
final class SideInfo {

    /** The names of the info frames that encoders write, as big endian numbers. */
    private static final int XING = 0x58696E67;
    private static final int INFO = 0x496E666F;
    private static final int VBRI = 0x56425249;
    /** Where "VBRI" is, counted from the end of the header. The others are right behind the side info. */
    private static final int VBRI_OFFSET = 32;
    private static final int MAX_SIZE = 32;

    /** How many bytes of main data from the frames before belong to this frame, see {@link BitReservoir}. */
    int mainDataBegin;
    /** Number of bytes of main data that belong to this frame, wherever they are. */
    int mainDataSize;
    /** For every channel, 4 bits for groups of bands (table 15), the first group is the highest bit. If a bit is set, the second granule has the same scale factors as the first one in there. */
    final int[] sharedScaleFactors = new int[2];
    /** For every granule and channel. */
    final GranuleInfo[][] granules = { { new GranuleInfo(), new GranuleInfo() }, { new GranuleInfo(), new GranuleInfo() } };

    private final Crc16 crc = new Crc16();
    /** What the checksum protects, with the checksum behind it. */
    private final byte[] protectedData = new byte[2 + MAX_SIZE + FrameHeader.CHECKSUM_SIZE];
    private final ChecksumTrust checksumTrust = new ChecksumTrust();

    /**
     * Reads the settings.
     *
     * @param reader Gets used for reading, no matter what it was used for before.
     * @param offset Array index of the header of the frame.
     * @param end Array index of the end of the frame. It has to be complete.
     * @return False if the frame has no sound that can get decoded, because it's broken or an info frame. The main data is unknown then.
     */
    boolean read(@NotNull PacketBitReader reader, byte @NotNull [] packet, int offset, int end, int header) {
        int size = FrameHeader.getSideInfoSize(header);
        int start = offset + FrameHeader.getMainDataOffset(header) - size;
        if (FrameHeader.hasChecksum(header) && !this.isIntact(packet, offset, start, size)) return false;
        if (isInfoFrame(packet, offset, start + size, end)) return false;

        boolean mpeg1 = FrameHeader.isMpeg1(header);
        int channels = FrameHeader.getChannels(header);
        reader.start(packet, start, size);
        this.mainDataBegin = reader.read(mpeg1 ? 9 : 8);
        // Private bits, they only fill the last byte
        reader.skip(mpeg1 ? ((channels == 1) ? 5 : 3) : channels);
        for (int channel = 0; channel < channels; channel++) this.sharedScaleFactors[channel] = mpeg1 ? reader.read(4) : 0;
        ScaleFactorBands bands = ScaleFactorBands.get(header);
        boolean valid = true;
        int bits = 0;
        for (int granule = 0; granule < FrameHeader.getGranules(header); granule++) {
            for (int channel = 0; channel < channels; channel++) {
                valid &= this.granules[granule][channel].read(reader, mpeg1, bands);
                bits += this.granules[granule][channel].dataLength;
            }
        }
        this.mainDataSize = (bits + 7) / 8;
        return valid;
    }

    /**
     * Checks the settings with the checksum of the frame (section 4.3.3), so broken frames get silent instead of noisy. The main data has no checksum.
     */
    private boolean isIntact(byte @NotNull [] packet, int offset, int start, int size) {
        byte[] data = this.protectedData;
        // The first two bytes of the header aren't protected. All bits of the checksum start with 1, which is the same as inverting the first 16 bits of the data
        data[0] = (byte) ~packet[offset + 2];
        data[1] = (byte) ~packet[offset + 3];
        System.arraycopy(packet, start, data, 2, size);
        System.arraycopy(packet, offset + FrameHeader.SIZE, data, 2 + size, FrameHeader.CHECKSUM_SIZE);
        return this.checksumTrust.isIntact(this.crc.calculate(data, 0, 2 + size + FrameHeader.CHECKSUM_SIZE) == 0);
    }

    /**
     * Encoders write an additional frame to the start of a file, with a table for seeking and other information instead of sound. Some programs keep it when they put the sound into a video file. It counts
     * like a normal frame there, so it has to be silent instead of getting left out.
     */
    private static boolean isInfoFrame(byte @NotNull [] packet, int offset, int mainData, int end) {
        if (hasName(packet, mainData, end, XING) || hasName(packet, mainData, end, INFO)) return true;
        return hasName(packet, offset + FrameHeader.SIZE + VBRI_OFFSET, end, VBRI);
    }

    private static boolean hasName(byte @NotNull [] packet, int position, int end, int name) {
        return (position <= (end - 4)) && ((int) ByteAccess.BIG_ENDIAN_INTS.get(packet, position) == name);
    }

}
