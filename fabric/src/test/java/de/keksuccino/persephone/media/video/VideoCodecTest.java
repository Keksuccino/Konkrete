package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.vpx.BitWriter;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class VideoCodecTest {

    /** The marker at the end of a VP9 packet with several frames (superframe_header). */
    private static final byte SUPERFRAME = (byte) 0xC1;

    @Test
    void findsHiddenVp9PacketsOfAllProfiles() {
        for (int profile = 0; profile < 4; profile++) {
            for (int flags = 0; flags < 8; flags++) {
                boolean showExisting = (flags & 4) != 0;
                boolean showFrame = (flags & 1) != 0;
                BitWriter header = new BitWriter().write(2, 2).write(profile & 1, 1).write(profile >> 1, 1);
                if (profile == 3) header.write(false);
                // The flag between them is frame_type, the one behind them error_resilient_mode
                byte firstByte = header.write(showExisting).write((flags & 2) != 0).write(showFrame).write(true).write(0, 8).toBytes()[0];
                assertEquals(!showExisting && !showFrame, VideoCodec.VP9.isHidden(firstByte, (byte) 0));
                assertFalse(VideoCodec.VP9.isHidden(firstByte, SUPERFRAME));
            }
        }
    }

}
