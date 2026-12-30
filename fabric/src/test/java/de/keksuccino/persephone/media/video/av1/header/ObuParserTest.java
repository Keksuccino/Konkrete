package de.keksuccino.persephone.media.video.av1.header;

import org.junit.jupiter.api.Test;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ObuParserTest {

    private static final int NO_LAYER = -1;
    /** The two lowest temporal layers and the lowest spatial layer. */
    private static final int OPERATING_POINT = 0x103;

    private final ByteArrayOutputStream packet = new ByteArrayOutputStream();

    /** Section 5.3.1 of the specification. The brightness of an HDR video can be different in every layer, so metadata counts too. */
    @Test
    void unitsOfOtherLayersGetSkipped() throws Exception {
        int[] types = {ObuParser.OBU_SEQUENCE_HEADER, ObuParser.OBU_TEMPORAL_DELIMITER, ObuParser.OBU_FRAME_HEADER, ObuParser.OBU_TILE_GROUP, ObuParser.OBU_METADATA, ObuParser.OBU_FRAME, ObuParser.OBU_REDUNDANT_FRAME_HEADER};
        for (int type : types) {
            this.packet.reset();
            this.add(type, NO_LAYER, 1);
            this.add(type, layer(0, 0), 2);
            this.add(type, layer(1, 0), 3);
            this.add(type, layer(2, 0), 4);
            this.add(type, layer(0, 1), 5);
            boolean always = (type == ObuParser.OBU_SEQUENCE_HEADER) || (type == ObuParser.OBU_TEMPORAL_DELIMITER);
            assertEquals(always ? List.of(1, 2, 3, 4, 5) : List.of(1, 2, 3), this.parse(OPERATING_POINT), "type " + type);
            assertEquals(List.of(1, 2, 3, 4, 5), this.parse(0), "type " + type);
        }
    }

    private static int layer(int temporalId, int spatialId) {
        return (temporalId << 5) | (spatialId << 3);
    }

    /**
     * @param layer The extension of the header, or {@link #NO_LAYER}.
     * @param size How many bytes the unit has, so the test knows which one it is.
     */
    private void add(int type, int layer, int size) {
        this.packet.write((type << 3) | ((layer != NO_LAYER) ? 0b110 : 0b10));
        if (layer != NO_LAYER) this.packet.write(layer);
        this.packet.write(size);
        this.packet.writeBytes(new byte[size]);
    }

    private List<Integer> parse(int operatingPoint) throws Exception {
        ObuParser obus = new ObuParser(this.packet.toByteArray(), 0, this.packet.size());
        List<Integer> sizes = new ArrayList<>();
        while (obus.next(operatingPoint)) sizes.add(obus.getPayloadSize());
        return sizes;
    }

}
