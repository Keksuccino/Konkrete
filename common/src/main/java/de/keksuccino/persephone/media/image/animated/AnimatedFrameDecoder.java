package de.keksuccino.persephone.media.image.animated;

import de.keksuccino.persephone.media.image.ImageSourceChangedException;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * Decodes the raw data of single frames of an {@link AnimatedImage}. Frames often only have the part of the image that changes, and this doesn't put them together. So most code should use
 * {@link AnimatedImageCanvas} or {@link AnimatedFrameStream} instead, which give complete pictures.
 *
 * <p>Every row goes to the {@link RowConsumer} as soon as it is decoded, so most decoders only need memory for a few rows, no matter how big the frame is.</p>
 *
 * <p>Comes from {@link AnimatedImage#createFrameDecoder()}. Whoever creates a decoder has to close it, because it can have native memory. That doesn't close the image. Not thread-safe.</p>
 */
public interface AnimatedFrameDecoder extends AutoCloseable {

    /**
     * Decodes the pixels of a frame, but only the ones of its own region, see {@link AnimatedImageFrame}. The frames before it, its blending and its disposal are the job of the caller.
     *
     * <p>Rows can come in any order, for example if the frame is interlaced. If the data of a frame is broken, pixels can be missing.</p>
     *
     * @throws ImageSourceChangedException If the data of a PNG or GIF image isn't the same anymore as when the image got read, or can't get read.
     * @throws IOException If the data of the frame is too broken to show it. For JPEG and BMP images, also if it can't get read. They don't notice every change of it.
     */
    void decode(int frameIndex, @NotNull RowConsumer consumer) throws IOException;

    @Override
    void close();

    @FunctionalInterface
    interface RowConsumer {

        /**
         * Gets called for every row that got decoded. The rows of interlaced PNG images come in several parts, so there can be more than one call for the same row.
         *
         * @param y The row of the pixels in the region of the frame.
         * @param x The column of the first pixel in the region of the frame.
         * @param step The distance between two pixels in columns. Interlaced frames can have rows with only every second, fourth or eighth pixel.
         * @param pixels Has the pixels at its start, as ABGR ({@code 0xAABBGGRR}, which are RGBA bytes in the memory) without premultiplied alpha. Gets used again for the next row, so don't keep it.
         * @param count How many pixels there are.
         */
        void acceptRow(int y, int x, int step, int @NotNull [] pixels, int count);

    }

}
