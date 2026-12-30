package de.keksuccino.persephone.media.video.decoder.grain;

import de.keksuccino.persephone.media.video.container.ChromaPosition;
import de.keksuccino.persephone.media.video.container.HdrMetadata;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FilmGrainSynthesizerTest {

    /** Shared by all pictures of a test, so leftovers of the last one would be noticed. */
    private final FilmGrainSynthesizer synthesizer = new FilmGrainSynthesizer();

    /**
     * Everything that can be different gets random values, also extreme ones: the parameters, the size and the pixels.
     */
    @ParameterizedTest
    @CsvSource({"8, 3, 1, 1", "8, 3, 1, 0", "8, 3, 0, 1", "8, 3, 0, 0", "8, 1, 1, 1", "10, 3, 1, 1", "10, 3, 1, 0", "10, 3, 0, 0", "10, 1, 1, 1", "12, 3, 1, 1", "12, 3, 1, 0", "12, 3, 0, 0", "12, 1, 1, 1"})
    void isExact(int bitDepth, int numPlanes, int chromaShiftX, int chromaShiftY) {
        PixelFormat format = new PixelFormat(bitDepth, numPlanes, chromaShiftX, chromaShiftY);
        Random random = new Random(1L);
        int straight = 0;
        for (int round = 0; round < 60; round++) {
            DecodedPicture picture = createPicture(random, format, 1 + random.nextInt((round < 50) ? 100 : 300), 1 + random.nextInt(75), createParams(random));
            this.synthesizer.prepare(picture);
            if (GrainStrengthTest.isStraight(picture.grain, bitDepth)) straight++;
            GrainReference reference = new GrainReference(picture);
            for (int plane = 0; plane < numPlanes; plane++) {
                int width = format.planeWidth(plane, picture.width);
                int stride = (width << format.pixelShift()) + random.nextInt(9);
                byte[] pixels = new byte[(stride * format.planeHeight(plane, picture.height)) + 5];
                this.synthesizer.writePlane(picture, plane, pixels, 5, stride);
                for (int y = 0; y < format.planeHeight(plane, picture.height); y++) {
                    for (int x = 0; x < width; x++) {
                        int expected = reference.getPixel(plane, x, y);
                        int pixel = getPixel(pixels, 5 + (y * stride), x, format);
                        if (pixel != expected) assertEquals(expected, pixel, "round " + round + ", " + picture.width + "x" + picture.height + ", plane " + plane + " at " + x + "," + y);
                    }
                    // Nothing between the rows gets changed
                    for (int i = width << format.pixelShift(); i < stride; i++) assertEquals(0, pixels[5 + (y * stride) + i]);
                }
            }
        }
        // Both ways to get the strength of the noise have to get tested
        assertTrue((straight > 5) && (straight < 55), straight + " straight lines");
    }

    /**
     * A picture can get shown several times, and somebody could only need a part of it.
     */
    @ParameterizedTest
    @CsvSource({"8, 1, 1", "10, 1, 0", "12, 0, 0"})
    void theOrderOfTheRowsDoesNotMatter(int bitDepth, int chromaShiftX, int chromaShiftY) {
        Random random = new Random(2L);
        PixelFormat format = new PixelFormat(bitDepth, 3, chromaShiftX, chromaShiftY);
        FilmGrainParams params = createParams(random);
        // Every pixel needs strong noise, because without it, the noise of a wrong place would look the same
        params.numYPoints = 1;
        params.pointYScaling[0] = 255;
        params.grainScaling = 8;
        params.grainScaleShift = 0;
        params.chromaScalingFromLuma = true;
        params.overlapFlag = true;
        DecodedPicture picture = createPicture(random, format, 90, 140, params);
        byte[][] before = {picture.frame.planes[0].clone(), picture.frame.planes[1].clone(), picture.frame.planes[2].clone()};
        byte[][] expected = {picture.copyPlane(0), picture.copyPlane(1), picture.copyPlane(2)};
        this.synthesizer.prepare(picture);
        for (int i = 0; i < 500; i++) {
            int plane = random.nextInt(3);
            int y = random.nextInt(format.planeHeight(plane, 140));
            int[] row = this.synthesizer.createRow(picture.frame, plane, y, 0);
            int width = format.planeWidth(plane, 90);
            for (int x = 0; x < width; x++) {
                int pixel = (format.pixelShift() == 0) ? ((row[x >> 2] >>> (8 * (x & 3))) & 0xFF) : ((row[x >> 1] >>> (16 * (x & 1))) & 0xFFFF);
                assertEquals(getPixel(expected[plane], (y * width) << format.pixelShift(), x, format), pixel);
            }
        }
        // The decoder still needs the pixels without grain
        for (int plane = 0; plane < 3; plane++) assertArrayEquals(before[plane], picture.frame.planes[plane]);
    }

    @Test
    void theBiasGetsAddedToEveryInt() {
        Random random = new Random(3L);
        for (int bitDepth = 8; bitDepth <= 10; bitDepth += 2) {
            for (int points = 1; points < 4; points += 2) {
                FilmGrainParams params = createParams(random);
                setPoints(random, params, points);
                DecodedPicture picture = createPicture(random, new PixelFormat(bitDepth, 1, 1, 1), 64, 1, params);
                this.synthesizer.prepare(picture);
                int[] row = this.synthesizer.createRow(picture.frame, 0, 0, 0).clone();
                int[] biased = this.synthesizer.createRow(picture.frame, 0, 0, 0x3C003C00);
                for (int i = 0; i < 16; i++) assertEquals(row[i] + 0x3C003C00, biased[i]);
            }
        }
    }

    private static void setPoints(Random random, FilmGrainParams params, int count) {
        params.numYPoints = count;
        fillPoints(random, count, params.pointYValue, params.pointYScaling);
    }

    private static FilmGrainParams createParams(Random random) {
        FilmGrainParams params = new FilmGrainParams();
        params.applyGrain = true;
        params.grainSeed = random.nextInt(1 << 16);
        setPoints(random, params, random.nextInt(4) * random.nextInt(5));
        params.chromaScalingFromLuma = random.nextInt(4) == 0;
        if (!params.chromaScalingFromLuma) {
            params.numCbPoints = random.nextInt(4) * random.nextInt(4);
            params.numCrPoints = random.nextInt(4) * random.nextInt(4);
            fillPoints(random, params.numCbPoints, params.pointCbValue, params.pointCbScaling);
            fillPoints(random, params.numCrPoints, params.pointCrValue, params.pointCrScaling);
        }
        params.grainScaling = 8 + random.nextInt(4);
        params.arCoeffLag = random.nextInt(4);
        params.arCoeffShift = 6 + random.nextInt(4);
        params.grainScaleShift = random.nextInt(4);
        params.overlapFlag = random.nextInt(4) != 0;
        params.clipToRestrictedRange = random.nextBoolean();
        // From nearly nothing to the largest values that the bitstream can have
        int range = 1 << (2 + random.nextInt(7));
        for (int[] coefficients : new int[][] {params.arCoeffsY, params.arCoeffsCb, params.arCoeffsCr}) {
            for (int i = 0; i < coefficients.length; i++) coefficients[i] = (random.nextInt(8) == 0) ? ((range / 2) - 1) : (random.nextInt(range) - (range / 2));
        }
        // Most videos have exactly these factors, and there is a faster way that's only right if all of them have these values
        params.cbMult = randomFactor(random, 128);
        params.cbLumaMult = randomFactor(random, 192);
        params.cbOffset = randomFactor(random, 256);
        params.crMult = randomFactor(random, 128);
        params.crLumaMult = randomFactor(random, 192);
        params.crOffset = randomFactor(random, 256);
        return params;
    }

    private static int randomFactor(Random random, int normal) {
        return (random.nextInt(4) != 0) ? normal : random.nextInt((normal == 256) ? 512 : 256);
    }

    private static void fillPoints(Random random, int count, int[] values, int[] scalings) {
        int[] sorted = random.ints(0, 256).distinct().limit(count).sorted().toArray();
        for (int i = 0; i < count; i++) {
            values[i] = sorted[i];
            scalings[i] = random.nextInt(256);
        }
        if ((count != 2) || random.nextBoolean()) return;
        values[0] = 0;
        values[1] = 255;
    }

    private static DecodedPicture createPicture(Random random, PixelFormat format, int width, int height, FilmGrainParams params) {
        VideoFrame frame = new FramePool<>(VideoFrame::new, 16).acquire(width, height, format);
        int max = format.maxValue();
        int middle = random.nextInt(max + 1);
        // Some pictures only have similar pixels, others have all of them, and some have mostly black and white ones
        int range = random.nextInt(3 * max);
        for (byte[] pixels : frame.planes) {
            for (int i = 0; i < pixels.length - format.pixelShift(); i += 1 << format.pixelShift()) {
                int value = Math.max(0, Math.min(max, (middle + random.nextInt(range + 1)) - (range / 2)));
                pixels[i] = (byte) value;
                if (format.pixelShift() != 0) pixels[i + 1] = (byte) (value >> 8);
            }
        }
        int matrix = random.nextBoolean() ? VideoColors.IDENTITY : VideoColors.UNSPECIFIED;
        VideoColors colors = new VideoColors(VideoColors.UNSPECIFIED, VideoColors.UNSPECIFIED, matrix, false, format.numPlanes() == 1, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN);
        return new DecodedPicture(frame, width, height, 0L, colors, params);
    }

    private static int getPixel(byte @NotNull [] pixels, int row, int x, PixelFormat format) {
        if (format.pixelShift() == 0) return pixels[row + x] & 0xFF;
        return (pixels[row + (2 * x)] & 0xFF) | ((pixels[row + (2 * x) + 1] & 0xFF) << 8);
    }

}
