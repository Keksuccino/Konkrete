package de.keksuccino.persephone.media.image;

import de.keksuccino.persephone.media.image.animated.AnimatedImage;
import de.keksuccino.persephone.media.image.animated.AnimatedImageCanvas;
import de.keksuccino.persephone.media.image.animated.AnimatedImageTestSupport;
import de.keksuccino.persephone.media.image.apng.ApngTestFiles;
import de.keksuccino.persephone.media.image.gif.GifTestFiles;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Only public because the tests of textures use it to create images. */
public class ImageFormatTest {

    @Test
    void contentDecidesTheFormat() throws IOException {
        assertEquals(ImageFormat.PNG, detect(ApngTestFiles.fourFrames()));
        assertEquals(ImageFormat.GIF, detect(GifTestFiles.paletteGif(1, 1).end()));
        assertEquals(ImageFormat.JPEG, detect(encode("jpg", 4, 4)));
        assertEquals(ImageFormat.BMP, detect(encode("bmp", 4, 4)));
        assertNull(detect("<svg></svg>".getBytes(StandardCharsets.US_ASCII)));
        assertNull(detect("RIFF    WEBP".getBytes(StandardCharsets.US_ASCII)));
        assertNull(detect(new byte[0]));
        assertNull(detect(new byte[] {(byte) 0x89, 'P', 'N', 'G'}));
    }

    @Test
    void detectingWorksWithSourcesThatOnlyReturnAFewBytes() throws IOException {
        byte[] file = ApngTestFiles.fourFrames();
        AnimatedImageTestSupport.MemorySource source = new AnimatedImageTestSupport.MemorySource(file) {
            @Override
            public int read(@NotNull ByteBuffer target, long position) throws IOException {
                ByteBuffer single = target.slice(target.position(), Math.min(1, target.remaining()));
                int count = super.read(single, position);
                if (count > 0) target.position(target.position() + count);
                return count;
            }
        };

        assertEquals(ImageFormat.PNG, ImageFormat.detect(source));
        assertFalse(source.isClosed());
    }

    @Test
    void unknownFormatClosesTheSource() {
        AnimatedImageTestSupport.MemorySource source = new AnimatedImageTestSupport.MemorySource(new byte[100]);

        assertThrows(IOException.class, () -> ImageFormat.readImage(source, "image"));

        assertTrue(source.isClosed());
    }

    @ParameterizedTest
    @ValueSource(strings = {"jpg", "bmp"})
    void stbImagesHaveTheRightPixels(String format) throws IOException {
        AnimatedImageTestSupport.MemorySource source = new AnimatedImageTestSupport.MemorySource(encode(format, 40, 30));

        try (AnimatedImage image = ImageFormat.readImage(source, "image"); AnimatedImageCanvas canvas = new AnimatedImageCanvas(image)) {
            assertEquals(40, image.getWidth());
            assertEquals(30, image.getHeight());
            assertFalse(image.isAnimated());
            assertTrue(canvas.nextFrame());
            // JPEG changes the colors a bit
            int tolerance = format.equals("bmp") ? 0 : 12;
            for (int y = 0; y < 30; y++) {
                for (int x = 0; x < 40; x++) {
                    int pixel = canvas.getPixels()[y * 40 + x];
                    assertEquals(255, pixel >>> 24);
                    assertEquals(x * 6, pixel & 0xFF, tolerance);
                    assertEquals(y * 8, (pixel >>> 8) & 0xFF, tolerance);
                    assertEquals(100, (pixel >>> 16) & 0xFF, tolerance);
                }
            }
            assertFalse(canvas.nextFrame());
        }
        assertTrue(source.isClosed());
    }

    @Test
    void brokenStbImagesFailAndCloseTheSource() throws IOException {
        byte[] jpeg = encode("jpg", 40, 30);
        for (byte[] file : new byte[][] {Arrays.copyOf(jpeg, 3), Arrays.copyOf(jpeg, 50), {'B', 'M'}}) {
            AnimatedImageTestSupport.MemorySource source = new AnimatedImageTestSupport.MemorySource(file);
            assertThrows(IOException.class, () -> ImageFormat.readImage(source, "image"));
            assertTrue(source.isClosed());
        }
        assertThrows(IOException.class, () -> ImageFormat.JPEG.read(ImageSource.of(new byte[0]), "image"));
    }

    /**
     * Sources can come from other mods, so closing them can fail too. People still have to find out what was wrong with the image.
     */
    @Test
    void problemsWhileClosingDontHideTheRealOne() {
        IllegalStateException closeProblem = new IllegalStateException("closing");
        List<Executable> readers = new ArrayList<>();
        readers.add(() -> ImageFormat.readImage(new UnreadableSource(closeProblem), "image"));
        for (ImageFormat format : List.of(ImageFormat.PNG, ImageFormat.GIF, ImageFormat.JPEG, ImageFormat.BMP)) readers.add(() -> format.read(new UnreadableSource(closeProblem), "image"));
        for (Executable reader : readers) {
            UnreadableException problem = assertThrows(UnreadableException.class, reader);
            assertArrayEquals(new Throwable[] {closeProblem}, problem.getSuppressed());
        }
    }

    @Test
    void tooBigStbImageFailsBeforeItGetsDecoded() throws IOException {
        byte[] file = encode("bmp", 4, 4);
        // The width is in the header
        ApngTestFiles.putInt(file, 18, Integer.reverseBytes(AnimatedImage.MAX_DIMENSION + 1));

        assertThrows(IOException.class, () -> ImageFormat.readImage(ImageSource.of(file), "image"));
    }

    @Test
    void stbImageNoticesThatItsFileChanged() throws IOException {
        AnimatedImageTestSupport.MemorySource source = new AnimatedImageTestSupport.MemorySource(encode("bmp", 4, 4));
        AnimatedImage image = ImageFormat.readImage(source, "image");

        source.data = encode("bmp", 5, 4);

        try (AnimatedImageCanvas canvas = new AnimatedImageCanvas(image)) {
            assertThrows(ImageSourceChangedException.class, canvas::nextFrame);
        }
    }

    private static ImageFormat detect(byte @NotNull [] file) throws IOException {
        return ImageFormat.detect(ImageSource.of(file));
    }

    /**
     * An image with a color gradient.
     */
    public static byte @NotNull [] encode(@NotNull String format, int width, int height) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, ((x * 6) << 16) | ((y * 8) << 8) | 100);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, format, out));
        return out.toByteArray();
    }

    private static final class UnreadableException extends IOException {
    }

    /** Neither reading nor closing works. */
    private static final class UnreadableSource extends AnimatedImageTestSupport.MemorySource {

        private final RuntimeException closeProblem;

        private UnreadableSource(RuntimeException closeProblem) {
            super(new byte[100]);
            this.closeProblem = closeProblem;
        }

        @Override
        public int read(@NotNull ByteBuffer target, long position) throws IOException {
            throw new UnreadableException();
        }

        @Override
        public void close() {
            throw this.closeProblem;
        }

    }

}
