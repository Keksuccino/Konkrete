package de.keksuccino.persephone.media.image.animated;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * An image that got read, but not decoded: its size, how often it plays, its frames, and where their compressed data is. So even huge animations only need a few bytes per frame in the memory.
 * The frames get decoded when they are needed, every time again. {@link de.keksuccino.persephone.media.image.ImageFormat#readImage} creates it.
 *
 * <p><b>Always close the image</b>, because its file stays open until then. That's only not needed if an {@link AnimatedFrameStream} got the image, because the stream closes it.</p>
 *
 * <p>{@link AnimatedImageCanvas} is the easiest way to get the pixels, {@link AnimatedFrameStream} decodes them in the background while the image plays.
 * Images without an animation only have a single frame. So do animations that are broken before the end of their first frame.</p>
 */
public interface AnimatedImage extends AutoCloseable {

    /** The number of plays of an animation that never ends. */
    int INFINITE_PLAYS = 0;
    /** The biggest allowed width and height. Most GPUs don't support bigger textures. */
    int MAX_DIMENSION = 16384;
    /** The biggest allowed number of pixels, which are 256 MB in the memory. */
    long MAX_PIXEL_COUNT = 1L << 26;
    /** Animations end at this frame, so a small file with millions of tiny frames can't fill the memory. */
    int MAX_FRAME_COUNT = 1 << 18;

    /**
     * Checks if an image with this size can get decoded, see {@link #MAX_DIMENSION} and {@link #MAX_PIXEL_COUNT}.
     *
     * @throws IOException If it can't.
     */
    static void checkSize(int width, int height) throws IOException {
        if ((width <= 0) || (height <= 0)) throw new IOException("The image has an invalid size: " + width + "x" + height);
        if ((width > MAX_DIMENSION) || (height > MAX_DIMENSION) || (((long) width * height) > MAX_PIXEL_COUNT)) throw new IOException("The image is too big: " + width + "x" + height);
    }

    /**
     * Only for log messages.
     */
    @NotNull
    String getFormatName();

    int getWidth();

    int getHeight();

    boolean isAnimated();

    /**
     * How often the animation wants to play, or {@link #INFINITE_PLAYS}. Has no meaning for images without an animation.
     */
    int getNumPlays();

    /**
     * How many frames got found in the file, always at least 1. Broken pixels only get noticed while decoding, so it can happen that not all of these frames can get shown.
     */
    int getFrameCount();

    @NotNull
    AnimatedImageFrame getFrame(int index);

    /**
     * Creates a decoder for the raw data of single frames. Most code should use {@link AnimatedImageCanvas} or {@link AnimatedFrameStream} instead, which also put the frames together.
     *
     * @return Has to get closed by the caller, which doesn't close the image. Every thread that decodes frames needs its own decoder.
     */
    @NotNull
    AnimatedFrameDecoder createFrameDecoder();

    /**
     * Closes the file of the image, so no frames can get decoded anymore. Works in every thread, also while a frame gets decoded, which fails then.
     */
    @Override
    void close();

}
