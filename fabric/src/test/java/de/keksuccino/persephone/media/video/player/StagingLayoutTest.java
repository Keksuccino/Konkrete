package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.frame.VideoFrame;
import de.keksuccino.persephone.media.video.decoder.grain.FilmGrainParams;
import de.keksuccino.persephone.media.video.decoder.grain.FilmGrainSynthesizer;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StagingLayoutTest {

    /**
     * Every pixel has to be where the GPU looks for it, with the number that the shader expects, and with the grain of the picture. The last plane can end right at the end of the memory.
     */
    @ParameterizedTest
    @CsvSource({"8, 3, 1, 1", "8, 3, 0, 0", "8, 1, 1, 1", "10, 3, 1, 1", "10, 3, 1, 0", "10, 1, 1, 1", "12, 3, 1, 1", "12, 3, 0, 0"})
    void writesEveryPixelToItsPlace(int bitDepth, int numPlanes, int chromaShiftX, int chromaShiftY) {
        PixelFormat format = new PixelFormat(bitDepth, numPlanes, chromaShiftX, chromaShiftY);
        FilmGrainSynthesizer synthesizer = new FilmGrainSynthesizer();
        Random random = new Random(1L);
        for (int width = 61; width <= 64; width++) {
            // No grain at all, only luma, only one chroma plane, and all planes
            for (int grainPlanes : new int[] {0, 1, 2, 7}) {
                DecodedPicture picture = createPicture(random, format, width, 33, (grainPlanes == 0) ? null : createGrain(grainPlanes));
                StagingLayout layout = StagingLayout.of(picture);
                ByteBuffer memory = ByteBuffer.allocateDirect(layout.getSize()).order(ByteOrder.nativeOrder());
                layout.write(picture, memory, synthesizer);
                for (int plane = 0; plane < numPlanes; plane++) {
                    byte[] pixels = picture.copyPlane(plane);
                    assertEquals(0, layout.getOffset(plane) % 256);
                    assertEquals(0, layout.getRowBytes(plane) % 4);
                    assertTrue((layout.getOffset(plane) + (layout.getRowBytes(plane) * layout.getHeight(plane))) <= layout.getOffset(plane + 1));
                    boolean changed = !Arrays.equals(pixels, new DecodedPicture(picture.frame, width, 33, 0L, VideoColors.UNKNOWN, null).copyPlane(plane));
                    assertEquals((grainPlanes & (1 << plane)) != 0, changed);
                    for (int i = 0; i < layout.getWidth(plane) * layout.getHeight(plane); i++) {
                        int position = layout.getOffset(plane) + ((i / layout.getWidth(plane)) * layout.getRowBytes(plane)) + ((i % layout.getWidth(plane)) << format.pixelShift());
                        if (bitDepth == 8) {
                            assertEquals(pixels[i], memory.get(position));
                        } else {
                            int pixel = (pixels[2 * i] & 0xFF) | (pixels[(2 * i) + 1] << 8);
                            assertEquals(HalfFloatPixels.getZero(bitDepth) + (pixel / HalfFloatPixels.SCALE), HalfFloatPixelsTest.decode(memory.getShort(position)));
                        }
                    }
                }
            }
        }
    }

    private static FilmGrainParams createGrain(int planes) {
        FilmGrainParams grain = new FilmGrainParams();
        grain.applyGrain = true;
        grain.grainSeed = 1234;
        grain.numYPoints = planes & 1;
        grain.numCbPoints = (planes >> 1) & 1;
        grain.numCrPoints = planes >> 2;
        grain.pointYScaling[0] = grain.pointCbScaling[0] = grain.pointCrScaling[0] = 200;
        grain.grainScaling = 10;
        grain.arCoeffShift = 6;
        grain.cbLumaMult = grain.crLumaMult = 192;
        grain.cbMult = grain.crMult = 128;
        grain.cbOffset = grain.crOffset = 256;
        grain.overlapFlag = true;
        return grain;
    }

    private static DecodedPicture createPicture(Random random, PixelFormat format, int width, int height, @Nullable FilmGrainParams grain) {
        VideoFrame frame = new FramePool<>(VideoFrame::new, 16).acquire(width, height, format);
        for (byte[] pixels : frame.planes) {
            random.nextBytes(pixels);
            if (format.pixelShift() == 0) continue;
            for (int i = 1; i < pixels.length; i += 2) pixels[i] &= (byte) (format.maxValue() >> 8);
        }
        return new DecodedPicture(frame, width, height, 0L, VideoColors.UNKNOWN, grain);
    }

}
