package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.decoder.VideoDecoderTest;
import de.keksuccino.persephone.media.video.decoder.VideoDecoderTest.Result;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

@Timeout(20)
class WarmUpVideoTest {

    /** The MD5s of all pixels come from other decoders. */
    private static final Map<WarmUpVideo, Result> EXPECTED = Map.of(
            WarmUpVideo.AV1, new Result("244c541e9e354941260bac2687440f72", 52),
            WarmUpVideo.AV1_10_BIT, new Result("9d7a10ac046c2ef472282b1c86f95aa9", 59),
            WarmUpVideo.VP9, new Result("db5227e733f041cce4c36bd2002efc2c", 27),
            WarmUpVideo.VP9_10_BIT, new Result("a012407662c7a2ef5c00374576182304", 29),
            WarmUpVideo.VP8, new Result("79542150a3ec7950e989cbc36fe5871c", 12));

    /**
     * The clips have different sizes and settings, so a decoder also has to get along with the changes between them.
     */
    @ParameterizedTest
    @EnumSource
    void allPicturesAreExact(WarmUpVideo video) throws Exception {
        try (VideoDecoder decoder = video.createDecoder()) {
            assertEquals(EXPECTED.get(video), VideoDecoderTest.decode(decoder, video.readPackets()));
        }
    }

}
