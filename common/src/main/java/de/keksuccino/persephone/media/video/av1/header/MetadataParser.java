package de.keksuccino.persephone.media.video.av1.header;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.HdrMetadata;
import de.keksuccino.persephone.media.video.decoder.BitReader;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the metadata OBUs that tell how bright an HDR video gets (metadata_obu of the specification, section 5.8). All other metadata doesn't matter for showing a video.
 */
@ApiStatus.Internal
public final class MetadataParser {

    // metadata_type
    private static final int TYPE_HDR_CLL = 1;
    private static final int TYPE_HDR_MDCV = 2;
    /** The type and four bytes. */
    private static final int MIN_CLL_SIZE = 5;
    /** The type and 24 bytes. */
    private static final int MIN_MDCV_SIZE = 25;
    /** luminance_max is a number with 8 bits behind the point. */
    private static final float LUMINANCE_UNIT = 1.0F / 256.0F;

    private MetadataParser() {
    }

    /**
     * @param offset Where the payload of the OBU starts.
     * @param known What the video told before. The OBU normally only has a part of the values.
     * @return The known values together with the ones of the OBU. If the OBU is broken or has something else, that's {@code known} itself.
     */
    @NotNull
    public static HdrMetadata parse(byte @NotNull [] data, int offset, int size, @NotNull HdrMetadata known) throws VideoFormatException {
        if (size < MIN_CLL_SIZE) return known;
        // Both types fit into one byte of leb128
        int type = data[offset];
        if ((type != TYPE_HDR_CLL) && ((type != TYPE_HDR_MDCV) || (size < MIN_MDCV_SIZE))) return known;
        BitReader bits = new BitReader("AV1", data, offset + 1, size - 1);
        if (type == TYPE_HDR_CLL) return new HdrMetadata(known.displayPeak(), bits.readBits(16));
        // The position of red, green, blue and white in the color diagram, two numbers for each
        for (int i = 0; i < 8; i++) bits.readBits(16);
        return new HdrMetadata(((bits.readBits(16) * 65536.0F) + bits.readBits(16)) * LUMINANCE_UNIT, known.contentPeak());
    }

}
