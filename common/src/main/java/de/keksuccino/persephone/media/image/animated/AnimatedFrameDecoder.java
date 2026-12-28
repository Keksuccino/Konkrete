package de.keksuccino.persephone.media.image.animated;

import de.keksuccino.persephone.media.image.ImageSourceChangedException;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * Decodes the frames of one {@link AnimatedImage}. Every row goes to the {@link RowConsumer} as soon as it is decoded, so most decoders only need memory for a few rows, no matter how big the frame is.
 * Not thread-safe.
 */
public interface AnimatedFrameDecoder extends AutoCloseable {

    /**
     * Decodes the pixels of a frame. Rows can come in any order, for example if the frame is interlaced. If the data of a frame is broken, pixels can be missing.
     *
     * @throws ImageSourceChangedException If the data isn't the same anymore as when the image got read, or can't get read.
     * @throws IOException If the data of the frame is too broken to show it.
     */
    void decode(int frameIndex, @NotNull RowConsumer consumer) throws IOException;

    @Override
    void close();

    @FunctionalInterface
    interface RowConsumer {

        /**
         * @param y The row of the pixels in the region of the frame.
         * @param x The column of the first pixel in the region of the frame.
         * @param step The distance between two pixels in columns. Interlaced frames can have rows with only every second, fourth or eighth pixel.
         * @param pixels Has the pixels at its start, as ABGR ({@code 0xAABBGGRR}, which are RGBA bytes in the memory) without premultiplied alpha. Gets used again for the next row, so don't keep it.
         * @param count How many pixels there are.
         */
        void acceptRow(int y, int x, int step, int @NotNull [] pixels, int count);

    }

}
