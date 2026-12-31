package de.keksuccino.persephone.media.video.ac3;

import de.keksuccino.persephone.media.video.audio.PacketBitReader;
import de.keksuccino.persephone.media.video.vpx.BitWriter;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrameSettingsTest {

    /** Rows of table E.1.9 of the specification. R means that a block uses the exponents of the one before. */
    @ParameterizedTest
    @CsvSource({ "0,D15 R R R R R", "1,D15 R R R R D45", "3,D15 R R R D45 D45", "6,D25 R R D45 D25 R", "8,D25 R D15 R R R", "13,D25 R D45 D25 R D45", "17,D45 D15 R R R D45", "20,D45 D25 R D25 R R",
            "26,D45 D45 D25 R D25 R", "31,D45 D45 D45 D45 D45 D45" })
    void exponentStrategiesMatchTheSpecification(int code, String strategies) {
        FrameHeader header = new FrameHeader();
        header.blocks = 6;
        header.mode = ChannelMode.STEREO;
        // The strategies come once per frame, no hybrid transform, and all other flags are off. Then coupling is off in all blocks
        BitWriter bits = new BitWriter().write(0, 12).write(0, 6).write(code, 5).write(31 - code, 5).write(0, 64);
        PacketBitReader reader = new PacketBitReader();
        reader.start(bits.toBytes(), 0, bits.toBytes().length);
        FrameSettings settings = new FrameSettings();
        assertTrue(settings.readExtended(reader, header));
        String[] expected = strategies.split(" ");
        for (int block = 0; block < 6; block++) {
            int strategy = switch (expected[block]) {
                case "D15" -> CodedChannel.D15;
                case "D25" -> CodedChannel.D25;
                case "D45" -> CodedChannel.D45;
                default -> CodedChannel.REUSE;
            };
            assertEquals(strategy, settings.exponentStrategies[block][0], "Block " + block);
        }
    }

}
