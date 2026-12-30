package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.audio.Speaker;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Arrays;
import java.util.HexFormat;

import static de.keksuccino.persephone.media.video.audio.Speaker.*;
import static de.keksuccino.persephone.media.video.mp4.Mp4Writer.*;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class ChannelLayoutsTest {

    /**
     * @param box The content of the box. Version and flags, 1 for channels, the number of the layout, and the speakers if that is 0.
     */
    @ParameterizedTest
    @CsvSource({
            "00000000 01 00 00 01 02 03 08 09, FRONT_LEFT FRONT_RIGHT FRONT_CENTER LOW_FREQUENCY BACK_LEFT BACK_RIGHT",
            "00000000 01 09 0000000000000000, FRONT_LEFT FRONT_RIGHT BACK_CENTER",
            "00000000 01 06 0000000000000000, FRONT_LEFT FRONT_RIGHT FRONT_CENTER LOW_FREQUENCY SIDE_LEFT SIDE_RIGHT",
            // A position with angles, and one that doesn't exist
            "00000000 01 00 0a 7e 001e05 02 70, BACK_CENTER UNKNOWN FRONT_CENTER UNKNOWN",
            // The newer version of the box
            "01000000 10 03 00 03 0a 01 00, BACK_CENTER FRONT_RIGHT FRONT_LEFT",
            "01000000 10 03 03 00, FRONT_LEFT FRONT_RIGHT FRONT_CENTER"})
    void readsTheBoxOfTheIsoStandard(String box, String speakers) {
        Speaker[] expected = speakers(speakers);
        assertArrayEquals(expected, ChannelLayouts.readIso(HexFormat.of().parseHex(box.replace(" ", "")), expected.length));
    }

    @Test
    void readsTheThreeKindsOfTheQuickTimeBox() {
        // A mask, a known layout with the center first, and a list with a label for every channel
        assertArrayEquals(speakers("FRONT_LEFT FRONT_RIGHT BACK_CENTER"), ChannelLayouts.readQuickTime(ints(0, 1 << 16, 0x103, 0), 3));
        assertArrayEquals(speakers("FRONT_CENTER FRONT_LEFT FRONT_RIGHT SIDE_LEFT SIDE_RIGHT LOW_FREQUENCY"), ChannelLayouts.readQuickTime(ints(0, (124 << 16) | 6, 0, 0), 6));
        assertArrayEquals(speakers("FRONT_LEFT FRONT_RIGHT FRONT_CENTER LOW_FREQUENCY BACK_LEFT BACK_RIGHT SIDE_LEFT SIDE_RIGHT"), ChannelLayouts.readQuickTime(ints(0, (189 << 16) | 8, 0, 0), 8));
        byte[] labels = join(ints(0, 0, 0, 3), ints(9, 0, 0, 0, 0), ints(1, 0, 0, 0, 0), ints(77, 0, 0, 0, 0));
        assertArrayEquals(speakers("BACK_CENTER FRONT_LEFT UNKNOWN"), ChannelLayouts.readQuickTime(labels, 3));
    }

    /**
     * Boxes that are broken or don't fit to the number of channels must not make the sound unusable.
     */
    @Test
    void brokenBoxesMeanTheDefaultOrder() {
        for (byte[] box : new byte[][]{new byte[0], new byte[4], ints(0), {0, 0, 0, 0, 1}, {0, 0, 0, 0, 1, 0, 1, 2}, {0, 0, 0, 0, 1, 2}, {0, 0, 0, 0, 1, (byte) 0xFF}, {0, 0, 0, 0, 2, 0}}) {
            assertArrayEquals(getDefaults(5), ChannelLayouts.readIso(box, 5), Arrays.toString(box));
        }
        for (byte[] box : new byte[][]{new byte[0], new byte[15], ints(0, 1 << 16, 0, 0), ints(0, (124 << 16) | 6, 0, 0), ints(0, 0x7FFF0005, 0, 0), ints(0, 0, 0, 5), ints(0, 0, 0, -1), ints(0, 5, 0, 0)}) {
            assertArrayEquals(getDefaults(5), ChannelLayouts.readQuickTime(box, 5), Arrays.toString(box));
        }
    }

    private static Speaker[] speakers(String names) {
        return Arrays.stream(names.split(" ")).map(Speaker::valueOf).toArray(Speaker[]::new);
    }

}
