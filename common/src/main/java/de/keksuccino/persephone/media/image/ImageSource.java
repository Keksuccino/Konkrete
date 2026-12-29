package de.keksuccino.persephone.media.image;

import de.keksuccino.persephone.file.TempPath;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * The bytes of an image file, for {@link ImageFormat#readImage(ImageSource, String)} and {@code ImageTexture.ofSource(...)}. Images don't load all of them into the memory. They only remember where
 * the compressed data of their frames is, and read it again every time a frame gets decoded.
 *
 * <p>A source belongs to the image or the texture that gets it. They close it, also if reading the image fails. So only close a source yourself if nothing else ever got it.</p>
 *
 * <p>Own implementations must not remember a position between two reads, because several decoders of an image can read at the same time. {@link #close()} has to work in every thread at any time,
 * also while another thread reads.</p>
 */
public interface ImageSource extends AutoCloseable {

    /**
     * Opens a file on the drive. It gets read directly while the image gets used, and stays open until the source gets closed. Other programs can still rename, replace and delete it.<br>
     * Never interrupt a thread that reads from the source, because that closes it.
     */
    @NotNull
    static ImageSource open(@NotNull Path file) throws IOException {
        // Never use FileInputStream or RandomAccessFile for this, because they block renaming and deleting the file on Windows
        return new FileImageSource(FileChannel.open(file, StandardOpenOption.READ), file.toString());
    }

    /**
     * For an image file that is in the memory already.
     *
     * @param bytes Don't get copied, so don't change them.
     */
    @NotNull
    static ImageSource of(byte @NotNull [] bytes) {
        return new MemoryImageSource(bytes);
    }

    /**
     * Copies an image out of a stream, for example from the internet. This waits until everything got read, so never do it in the main thread. The caller has to close the stream.
     *
     * <p>Up to 1 MB stays in the memory. Bigger images go to a temporary file that gets deleted when the source gets closed, on most systems also if the game crashes. Never interrupt a thread that
     * reads from the source, because that closes the file.</p>
     *
     * @param tempDirectory The directory of the mod for temporary files, see {@link TempPath}. Gets created if it's needed and doesn't exist.
     */
    @NotNull
    static ImageSource copyOf(@NotNull InputStream in, @NotNull Path tempDirectory) throws IOException {
        byte[] start = in.readNBytes(MemoryImageSource.MAX_COPY_BYTES + 1);
        if (start.length <= MemoryImageSource.MAX_COPY_BYTES) return new MemoryImageSource(start);
        FileImageSource file = new FileImageSource(TempPath.openChannel(tempDirectory, "image_"), "temporary file");
        try {
            file.append(start, start.length);
            int count;
            while ((count = in.read(start)) >= 0) {
                file.append(start, count);
            }
        } catch (Throwable ex) {
            file.close();
            throw ex;
        }
        return file;
    }

    /**
     * Reads bytes into the remaining space of the buffer, like {@link FileChannel#read(ByteBuffer, long)}.
     *
     * @return How many bytes got read, which can be less than there is space for, or -1 if the position is at or after the end.
     */
    int read(@NotNull ByteBuffer target, long position) throws IOException;

    /**
     * @return How many bytes there are right now. Files can change at any time.
     */
    long size() throws IOException;

    /**
     * Closes the file. A read that runs right now in another thread finishes or fails first, and all later ones fail, so nothing uses the file anymore after this.
     */
    @Override
    void close();

}
