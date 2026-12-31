package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.ac3.Ac3Packets;
import de.keksuccino.persephone.media.video.container.AudioFormat;
import de.keksuccino.persephone.media.video.container.ChromaPosition;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.container.HdrMetadata;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Turns the setup data of codecs from the format of MP4 files into the one of Matroska files, which all decoders use.
 */
final class CodecSetup {

    /** Used if there is no setup data, or if it's broken. */
    static final byte[] NONE = new byte[0];
    /** Object type indication of Vorbis. It isn't registered, but all programs use the same one. */
    static final int VORBIS_OBJECT_TYPE = 0xDD;

    private static final int VPX_RECORD_SIZE = 10;
    private static final byte[] OPUS_SIGNATURE = "OpusHead".getBytes(StandardCharsets.US_ASCII);
    private static final int OPUS_HEADER_SIZE = 19;
    private static final int OPUS_CHANNELS = 9;
    /** Size of the "dOps" box without a channel mapping. */
    private static final int OPUS_BOX_SIZE = 11;
    private static final byte[] FLAC_SIGNATURE = "fLaC".getBytes(StandardCharsets.US_ASCII);
    /** Version and flags, which many boxes start with. */
    private static final int BOX_FIELDS_SIZE = 4;
    private static final int AC3_BOX_SIZE = 3;
    private static final int EAC3_BOX_SIZE = 5;
    private static final int[] AC3_SAMPLE_RATES = {48000, 44100, 32000};
    /** For every value of acmod, without the one for the subwoofer. */
    private static final int[] AC3_CHANNELS = {2, 1, 2, 3, 3, 4, 4, 5};
    /** The bits of chan_loc in a "dec3" box that stand for two channels, like the left and the right one in the back. */
    private static final int EAC3_CHANNEL_PAIRS = 0b0_0111_0011;
    private static final int VORBIS_HEADERS = 3;
    private static final int XIPH_LACING = VORBIS_HEADERS - 1;
    /** In the identification header, behind its type, "vorbis" and the version. */
    private static final int VORBIS_CHANNELS = 11;

    private CodecSetup() {
    }

    /**
     * Turns a "vpcC" box (VP Codec ISO Media File Format Binding) into the list of features of VP9: the profile, the level, the bits per channel and the chroma subsampling, each with an id, a length and
     * a value. All values have the same meaning in both formats.
     *
     * @return Empty if the box is broken or has an unknown version.
     */
    static byte @NotNull [] toVp9Features(byte @NotNull [] box) {
        if (!isVpxRecord(box)) return NONE;
        return new byte[]{1, 1, box[4], 2, 1, box[5], 3, 1, (byte) ((box[6] >> 4) & 0x0F), 4, 1, (byte) ((box[6] >> 1) & 0x07)};
    }

    /**
     * Returns the colors in a "vpcC" box, or {@link ColorInfo#UNKNOWN} if the box is broken or has an unknown version.
     */
    @NotNull
    static ColorInfo toColorInfo(byte @NotNull [] box) {
        if (!isVpxRecord(box)) return ColorInfo.UNKNOWN;
        // The box also has the position of the chroma pixels, but many files claim the wrong one, because the box has no value for an unknown position
        return new ColorInfo(box[7] & 0xFF, box[8] & 0xFF, box[9] & 0xFF, ((box[6] & 1) != 0) ? 2 : 1, (box[6] >> 4) & 0x0F, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN);
    }

    /**
     * Version 0 of the box was a draft with other fields.
     */
    private static boolean isVpxRecord(byte[] box) {
        return box.length >= VPX_RECORD_SIZE && box[0] == 1;
    }

    /**
     * Turns a "dOps" box (Encapsulation of Opus in ISO Base Media File Format, section 4.3.2) into the identification header of Opus (RFC 7845, section 5.1). Both have the same fields in the same order,
     * but the box has another version number and stores its numbers with the highest byte first.
     *
     * @return Empty if the box is broken or has an unknown version.
     */
    static byte @NotNull [] toOpusHead(byte @NotNull [] box) {
        if (box.length < OPUS_BOX_SIZE || box[0] != 0) return NONE;
        ByteBuffer source = ByteBuffer.wrap(box, 1, box.length - 1);
        ByteBuffer header = ByteBuffer.allocate(OPUS_HEADER_SIZE + box.length - OPUS_BOX_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        header.put(OPUS_SIGNATURE).put((byte) 1).put(source.get()).putShort(source.getShort()).putInt(source.getInt()).putShort(source.getShort());
        // The channel mapping only has single bytes
        return header.put(source).array();
    }

    /**
     * Returns the number of channels in an identification header of Opus. Only for complete ones, so not for the empty array that {@link #toOpusHead(byte[])} returns for broken boxes.
     */
    static int getOpusChannels(byte @NotNull [] opusHead) {
        return opusHead[OPUS_CHANNELS] & 0xFF;
    }

    /**
     * If two identification headers of Opus have the same channels in the same places, so a decoder for one of them also works for the packets of the other one.
     */
    static boolean hasSameOpusChannels(byte @NotNull [] opusHead, byte @NotNull [] other) {
        if (opusHead.length < OPUS_HEADER_SIZE || other.length < OPUS_HEADER_SIZE) return opusHead.length == other.length;
        return opusHead[OPUS_CHANNELS] == other[OPUS_CHANNELS] && Arrays.equals(opusHead, OPUS_HEADER_SIZE - 1, opusHead.length, other, OPUS_HEADER_SIZE - 1, other.length);
    }

    /**
     * Turns a "dfLa" box (Encapsulation of FLAC in ISO Base Media File Format, section 3.3.2) into the start of a FLAC file. The box has the same metadata blocks, only the signature is missing.
     *
     * @return Empty if the box is broken or has an unknown version.
     */
    static byte @NotNull [] toFlacHeaders(byte @NotNull [] box) {
        if (box.length <= BOX_FIELDS_SIZE || box[0] != 0) return NONE;
        // Both have the same size, version and flags of the box get replaced
        byte[] headers = box.clone();
        System.arraycopy(FLAC_SIGNATURE, 0, headers, 0, BOX_FIELDS_SIZE);
        return headers;
    }

    /**
     * Reads the sample rate and the number of channels from a "dac3" box (ETSI TS 102 366, section F.4). They have the same codes as in every frame of AC-3.
     *
     * @return NULL if the box is broken.
     */
    @Nullable
    static AudioFormat toAc3Format(byte @NotNull [] box) {
        if (box.length < AC3_BOX_SIZE) return null;
        // fscod 2 bits, bsid 5, bsmod 3, acmod 3, lfeon 1 and more that isn't needed here
        int fields = BoxReader.getShort(box, 0);
        return toAc3Format(fields >> 14, (fields >> 2) & 15);
    }

    /**
     * Reads the same from a "dec3" box for E-AC-3 (section F.6). It lists all programs of the track. Only the first one gets played.
     *
     * @return NULL if the box is broken.
     */
    @Nullable
    static AudioFormat toExtendedAc3Format(byte @NotNull [] box) {
        if (box.length < EAC3_BOX_SIZE) return null;
        // data_rate 13 bits and num_ind_sub 3. Then for every program: fscod 2, bsid 5, reserved 1, asvc 1, bsmod 3, acmod 3, lfeon 1, reserved 3, num_dep_sub 4, and chan_loc 9 if that isn't 0
        int fields = BoxReader.getShort(box, 2);
        AudioFormat format = toAc3Format(fields >> 14, fields & 15);
        boolean moreChannels = (box[4] & 0b0001_1110) != 0;
        if (format == null || !moreChannels || box.length == EAC3_BOX_SIZE) return format;
        int locations = BoxReader.getShort(box, 4) & 0x1FF;
        int channels = format.channels() + Integer.bitCount(locations) + Integer.bitCount(locations & EAC3_CHANNEL_PAIRS);
        return new AudioFormat(format.sampleRate(), Math.min(Ac3Packets.MAX_PROGRAM_CHANNELS, channels));
    }

    /**
     * @param mode acmod, and lfeon as the lowest bit.
     * @return NULL if there is no such sample rate.
     */
    @Nullable
    private static AudioFormat toAc3Format(int rateCode, int mode) {
        if (rateCode >= AC3_SAMPLE_RATES.length) return null;
        return new AudioFormat(AC3_SAMPLE_RATES[rateCode], AC3_CHANNELS[mode >> 1] + (mode & 1));
    }

    /**
     * Brings the three headers of Vorbis into the format of Matroska: the number of headers minus one, the sizes of the first two (each is the sum of its bytes, and the first one that isn't 255 ends it),
     * and then the headers. Most files have that already, but some have a 16-bit size in front of every header instead.
     *
     * @return The given array itself if it already has this format. Empty if the headers are broken.
     */
    static byte @NotNull [] toXiphLacing(byte @NotNull [] headers) {
        if (headers.length == 0 || headers[0] == XIPH_LACING) return headers;
        ByteArrayOutputStream sizes = new ByteArrayOutputStream();
        ByteArrayOutputStream content = new ByteArrayOutputStream();
        sizes.write(XIPH_LACING);
        int position = 0;
        for (int i = 0; i < VORBIS_HEADERS; i++) {
            if (position + 2 > headers.length) return NONE;
            int size = BoxReader.getShort(headers, position);
            position += 2;
            if (size > headers.length - position) return NONE;
            if (i < VORBIS_HEADERS - 1) {
                for (int left = size; left >= 0; left -= 255) sizes.write(Math.min(255, left));
            }
            content.write(headers, position, size);
            position += size;
        }
        sizes.writeBytes(content.toByteArray());
        return sizes.toByteArray();
    }

    /**
     * Returns the number of channels in the headers of Vorbis (Vorbis I specification, section 4.2.2), or 0 if they are broken.
     *
     * @param headers In the format of {@link #toXiphLacing(byte[])}.
     */
    static int getVorbisChannels(byte @NotNull [] headers) {
        int position = 1;
        for (int i = 0; i < VORBIS_HEADERS - 1; i++) {
            while (position < headers.length && (headers[position] & 0xFF) == 255) position++;
            position++;
        }
        return (position + VORBIS_CHANNELS < headers.length) ? headers[position + VORBIS_CHANNELS] & 0xFF : 0;
    }

}
