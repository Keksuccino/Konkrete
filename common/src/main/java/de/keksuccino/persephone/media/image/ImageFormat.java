package de.keksuccino.persephone.media.image;

import de.keksuccino.persephone.media.image.animated.AnimatedImage;
import de.keksuccino.persephone.media.image.apng.ApngReader;
import de.keksuccino.persephone.media.image.gif.GifReader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * The image formats that can get decoded. The content decides which one an image has, never its name or what a server says about it.
 *
 * <pre>{@code
 * try (AnimatedImage image = ImageFormat.readImage(ImageSource.open(path), path.toString()); AnimatedImageCanvas canvas = new AnimatedImageCanvas(image)) {
 *     while (canvas.nextFrame()) {
 *         addFrame(canvas.getPixels(), canvas.getFrame().delayNanos());
 *     }
 * }
 * }</pre>
 */
public enum ImageFormat {

    /** Also animated ones (APNG). */
    PNG(ApngReader::read, 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'),
    GIF(GifReader::read, 'G', 'I', 'F', '8'),
    JPEG(StbImage::read, 0xFF, 0xD8, 0xFF),
    BMP(StbImage::read, 'B', 'M');

    private static final ImageFormat[] FORMATS = values();
    private static final int MAX_SIGNATURE_LENGTH = 8;

    private final Reader reader;
    private final int[] signature;

    ImageFormat(@NotNull Reader reader, int @NotNull ... signature) {
        this.reader = reader;
        this.signature = signature;
    }

    /**
     * Never closes the source.
     *
     * @return NULL if the image has a format that is not supported, or isn't an image at all.
     */
    @Nullable
    public static ImageFormat detect(@NotNull ImageSource source) throws IOException {
        ByteBuffer start = ByteBuffer.allocate(MAX_SIGNATURE_LENGTH);
        int count;
        do {
            count = source.read(start, start.position());
        } while ((count > 0) && start.hasRemaining());
        for (ImageFormat format : FORMATS) {
            if (format.matches(start.array(), start.position())) return format;
        }
        return null;
    }

    private boolean matches(byte @NotNull [] start, int length) {
        if (length < this.signature.length) return false;
        for (int i = 0; i < this.signature.length; i++) {
            if ((start[i] & 0xFF) != this.signature[i]) return false;
        }
        return true;
    }

    /**
     * Finds out the format and reads the image.
     *
     * @throws IOException If the format is not supported, or for the same reasons as {@link #read(ImageSource, String)}.
     * @see #read(ImageSource, String)
     */
    @NotNull
    public static AnimatedImage readImage(@NotNull ImageSource source, @NotNull String name) throws IOException {
        ImageFormat format;
        try {
            format = detect(source);
            if (format == null) throw new IOException("This is not an image, or its format is not supported");
        } catch (Throwable ex) {
            source.close();
            throw ex;
        }
        return format.read(source, name);
    }

    /**
     * Reads everything about the image except its pixels, which only get decoded when someone needs them. This reads the complete file, so never do it in the main thread.
     *
     * @param source Belongs to the image from now on, which closes it. If this fails, it gets closed right away.
     * @param name Only for log messages.
     * @throws IOException If the image is broken or too big, see {@link AnimatedImage#MAX_DIMENSION} and {@link AnimatedImage#MAX_PIXEL_COUNT}, or reading it failed.
     */
    @NotNull
    public AnimatedImage read(@NotNull ImageSource source, @NotNull String name) throws IOException {
        return this.reader.read(source, name);
    }

    @FunctionalInterface
    private interface Reader {

        @NotNull AnimatedImage read(@NotNull ImageSource source, @NotNull String name) throws IOException;

    }

}
