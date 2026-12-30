package de.keksuccino.persephone.media.video.av1;

import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.Degradation;
import de.keksuccino.persephone.media.video.decoder.VideoDecoder;
import de.keksuccino.persephone.media.video.decoder.VideoSample;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks which frames lose their loop filters because of {@link Degradation#SKIP_FILTERS}, and that nobody notices it.
 */
class SkippedFiltersTest {

    /** The packet with the second key frame of {@link Av1Sample#PYRAMID}. */
    private static final int KEY_FRAME = 17;

    /** After the second key frame, there is no pyramid. The pictures 18 and 20 aren't used as reference. */
    @Test
    void theTopLayersOfAPyramidStayExact() throws Exception {
        List<Picture> pictures = decode(Av1Sample.PYRAMID, Degradation.SKIP_FILTERS);
        List<Picture> expected = decode(Av1Sample.PYRAMID, Degradation.NONE);
        assertEquals(List.of(0, 8, 16, 17, 19), IntStream.range(0, pictures.size()).filter(i -> pictures.get(i).exact).boxed().toList());
        for (int i = 0; i < expected.size(); i++) {
            if (pictures.get(i).exact) assertArrayEquals(expected.get(i).luma, pictures.get(i).luma, "Picture " + i);
        }
    }

    /**
     * The limits are a bit above the errors of the current rule. If they get larger, more people see that something is missing.
     */
    @Test
    void theErrorsOfTheLowerLayersStaySmall() throws Exception {
        List<Picture> pictures = decode(Av1Sample.PYRAMID, Degradation.SKIP_FILTERS);
        List<Picture> expected = decode(Av1Sample.PYRAMID, Degradation.NONE);
        for (int i = 0; i < expected.size(); i++) {
            double error = meanSquaredError(expected.get(i).luma, pictures.get(i).luma);
            assertTrue(error < 3.5D, "Picture " + i + " has an error of " + error);
        }
    }

    /** Frames with all filters aren't exact either if one of their references isn't. */
    @Test
    void picturesStayMarkedUntilTheNextKeyFrame() throws Exception {
        List<Picture> expected = decode(Av1Sample.PYRAMID, Degradation.NONE);
        for (int firstExact = 1; firstExact <= KEY_FRAME; firstExact++) {
            List<Picture> pictures = decode(Av1Sample.PYRAMID, Degradation.SKIP_FILTERS, firstExact);
            for (int i = 0; i < expected.size(); i++) {
                boolean exact = pictures.get(i).exact;
                assertTrue(exact || (i < KEY_FRAME));
                if (exact) assertArrayEquals(expected.get(i).luma, pictures.get(i).luma, "Picture " + i);
            }
        }
    }

    @Test
    void errorsCanNotAddUpWithoutAPyramid() throws Exception {
        List<Picture> pictures = decode(Av1Sample.CHAIN, Degradation.SKIP_FILTERS);
        List<Picture> expected = decode(Av1Sample.CHAIN, Degradation.NONE);
        List<Integer> usedPictures = decode(Av1Sample.CHAIN, Degradation.NOT_SHOWN).stream().map(Picture::index).toList();
        assertTrue(usedPictures.size() >= 7);
        for (int i : usedPictures) {
            assertTrue(pictures.get(i).exact);
            assertArrayEquals(expected.get(i).luma, pictures.get(i).luma, "Picture " + i);
        }
    }

    private static double meanSquaredError(byte[] expected, byte[] actual) {
        long sum = 0L;
        for (int i = 0; i < expected.length; i++) {
            int difference = (expected[i] & 0xFF) - (actual[i] & 0xFF);
            sum += difference * difference;
        }
        return (double) sum / expected.length;
    }

    @NotNull
    private static List<Picture> decode(@NotNull VideoSample sample, @NotNull Degradation degradation) throws Exception {
        return decode(sample, degradation, Integer.MAX_VALUE);
    }

    /**
     * @param firstExact From this packet on, there is no degradation anymore.
     */
    @NotNull
    private static List<Picture> decode(@NotNull VideoSample sample, @NotNull Degradation degradation, int firstExact) throws Exception {
        List<Picture> pictures = new ArrayList<>();
        try (VideoDecoder decoder = new Av1Decoder()) {
            decoder.setDegradation(degradation);
            List<byte[]> packets = sample.packets();
            for (int i = 0; i < packets.size(); i++) {
                if (i == firstExact) decoder.setDegradation(Degradation.NONE);
                decoder.submit(packets.get(i), 0, packets.get(i).length, i);
            }
            for (DecodedPicture picture = decoder.await(20_000L); picture != null; picture = decoder.await(20_000L)) {
                pictures.add(new Picture((int) picture.timestamp, picture.copyPlane(0), picture.frame.exact));
                picture.release();
            }
        }
        return pictures;
    }

    private record Picture(int index, byte @NotNull [] luma, boolean exact) {
    }

}
