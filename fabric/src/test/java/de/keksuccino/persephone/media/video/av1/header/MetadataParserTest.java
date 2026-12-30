package de.keksuccino.persephone.media.video.av1.header;

import de.keksuccino.persephone.media.video.container.HdrMetadata;
import org.junit.jupiter.api.Test;
import java.util.Arrays;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class MetadataParserTest {

    private static final HdrMetadata KNOWN = new HdrMetadata(500.0F, 300.0F);
    /** The type, MaxCLL = 1200, MaxFALL = 400 and the trailing bits. */
    private static final byte[] LIGHT_LEVEL = HexFormat.of().parseHex("0104B0019080");
    /** The type, the primaries of P3 and white, 4000 and 0.005 cd/m², and the trailing bits. */
    private static final byte[] MASTERING_DISPLAY = HexFormat.of().parseHex("02AE1451EB43D7B0A326660F5C50005400" + "000FA000" + "00000052" + "80");

    @Test
    void readsTheBrightness() throws Exception {
        assertEquals(new HdrMetadata(500.0F, 1200.0F), MetadataParser.parse(LIGHT_LEVEL, 0, LIGHT_LEVEL.length, KNOWN));
        assertEquals(new HdrMetadata(4000.0F, 300.0F), MetadataParser.parse(MASTERING_DISPLAY, 0, MASTERING_DISPLAY.length, KNOWN));
        // Packets have other data around the metadata
        byte[] packet = new byte[LIGHT_LEVEL.length + 9];
        System.arraycopy(LIGHT_LEVEL, 0, packet, 7, LIGHT_LEVEL.length);
        assertEquals(new HdrMetadata(500.0F, 1200.0F), MetadataParser.parse(packet, 7, LIGHT_LEVEL.length, KNOWN));
    }

    @Test
    void ignoresEverythingElse() throws Exception {
        for (byte[] metadata : new byte[][]{LIGHT_LEVEL, MASTERING_DISPLAY}) {
            // The last byte only has the trailing bits
            for (int size = 0; size < (metadata.length - 1); size++) assertSame(KNOWN, MetadataParser.parse(Arrays.copyOf(metadata, size), 0, size, KNOWN));
            byte[] other = metadata.clone();
            for (int type : new int[]{0, 3, 4, 5, 127, 129, 255}) {
                other[0] = (byte) type;
                assertSame(KNOWN, MetadataParser.parse(other, 0, other.length, KNOWN));
            }
        }
    }

}
