package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.VideoCodec;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.HexFormat;

import static org.junit.jupiter.api.Assertions.*;

class KeyFramesTest {

    @ParameterizedTest
    @CsvSource({
            // Profiles 0, 1 and 3, always a key frame, another frame and one that only shows an old frame
            "VP9, 82, true", "VP9, 86, false", "VP9, 88, false", "VP9, A2, true", "VP9, A6, false", "VP9, B1, true", "VP9, B3, false", "VP9, B4, false",
            "VP8, 10, true", "VP8, 11, false",
            // A temporal delimiter, a sequence header, and then the frame
            "AV1, 1200 0A0100 32021000, true", "AV1, 1200 0A0100 32023000, false",
            // Hidden key frames, and old frames that get shown
            "AV1, 32020000, false", "AV1, 1A0180, false",
            // With an extension, without a size, and behind metadata
            "AV1, 3600021000, true", "AV1, 3600023000, false", "AV1, 3010, true", "AV1, 3030, false", "AV1, 2A03301030 32021000, true", "AV1, 2A03101010 32023000, false",
            // A still picture has a frame header without these bits
            "AV1, 0A0118 32023000, true",
            // The frame is too far away or doesn't exist, so nothing speaks against it
            "AV1, 2A8101, true", "AV1, 1200, true", "AV1, 2AFFFFFFFFFFFFFFFFFF, true", "AV1, FF, true"})
    void looksAtTheFirstFrame(VideoCodec codec, String start, boolean possible) {
        byte[] data = HexFormat.of().parseHex(start.replace(" ", ""));
        assertEquals(possible, KeyFrames.isPossible(codec, data, data.length));
    }

}
