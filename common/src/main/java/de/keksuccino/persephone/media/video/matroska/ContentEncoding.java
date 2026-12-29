package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.VideoFormatException.Problem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * What a file does to the data of a track to save space (RFC 9559, section 5.1.4.1.31). Two ways are supported: header stripping, which leaves out the bytes that all frames start with, and zlib. The
 * others have no useful specification and no program writes them.
 */
final class ContentEncoding {

    static final ContentEncoding NONE = new ContentEncoding();

    /** Several times as much as an uncompressed 1440p picture. */
    static final int MAX_FRAME_SIZE = 32 * 1024 * 1024;
    private static final int MAX_PREFIX_SIZE = 1024;
    private static final int MIN_INFLATED_SIZE = 1024;

    // ContentEncodingScope
    private static final int SCOPE_FRAMES = 1;
    private static final int SCOPE_CODEC_PRIVATE = 2;
    // ContentEncodingType
    private static final int TYPE_COMPRESSION = 0;
    private static final int TYPE_ENCRYPTION = 1;
    // ContentCompAlgo
    private static final int ALGORITHM_ZLIB = 0;
    private static final int ALGORITHM_HEADER_STRIPPING = 3;

    private long scope;
    private long type;
    private long algorithm = ALGORITHM_ZLIB;
    /** Only for header stripping. */
    private byte @Nullable [] prefix = new byte[0];
    private boolean stacked;

    private ContentEncoding() {
    }

    /**
     * Reads the ContentEncodings element that the reader is at.
     */
    @NotNull
    static ContentEncoding read(@NotNull EbmlReader reader) throws IOException {
        ContentEncoding encoding = NONE;
        long end = reader.getDataEnd();
        long next;
        for (long child = reader.getDataPosition(); reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            if (reader.getId() != ElementIds.CONTENT_ENCODING) continue;
            boolean stacked = encoding != NONE;
            encoding = readEncoding(reader, reader.getDataPosition(), next);
            encoding.stacked = stacked;
            // Encryption is the better reason why the track can't get played
            if (encoding.type == TYPE_ENCRYPTION) break;
        }
        return encoding;
    }

    private static ContentEncoding readEncoding(EbmlReader reader, long position, long end) throws IOException {
        ContentEncoding encoding = new ContentEncoding();
        encoding.scope = SCOPE_FRAMES;
        long next;
        for (long child = position; reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            switch (reader.getId()) {
                case ElementIds.CONTENT_ENCODING_SCOPE -> encoding.scope = reader.readUnsigned(SCOPE_FRAMES);
                case ElementIds.CONTENT_ENCODING_TYPE -> encoding.type = reader.readUnsigned(TYPE_COMPRESSION);
                case ElementIds.CONTENT_COMPRESSION -> encoding.readCompression(reader, reader.getDataPosition(), next);
                default -> {}
            }
        }
        return encoding;
    }

    private void readCompression(EbmlReader reader, long position, long end) throws IOException {
        for (long child = position; reader.readChild(child, end); child = reader.getDataEnd()) {
            if (reader.getId() == ElementIds.CONTENT_COMPRESSION_ALGORITHM) {
                this.algorithm = reader.readUnsigned(ALGORITHM_ZLIB);
            } else if (reader.getId() == ElementIds.CONTENT_COMPRESSION_SETTINGS) {
                this.prefix = (reader.getDataSize() <= MAX_PREFIX_SIZE) ? reader.readBytes(reader.getDataPosition(), (int) reader.getDataSize()) : null;
            }
        }
    }

    /**
     * Returns why the data can't get read, or NULL if it can.
     */
    @Nullable
    VideoFormatException getProblem() {
        if (this.type == TYPE_ENCRYPTION) return new VideoFormatException(Problem.ENCRYPTED);
        // Several encodings on top of each other don't exist in practice
        boolean supported = !this.stacked && this.type == TYPE_COMPRESSION && ((this.algorithm == ALGORITHM_HEADER_STRIPPING) ? this.prefix != null : this.algorithm == ALGORITHM_ZLIB);
        return supported ? null : new VideoFormatException(Problem.BROKEN_DATA, "unsupported compression");
    }

    /**
     * If the frames in the blocks have to go through {@link #decode(byte[], int, int)}. That's not the case for normal files.
     */
    boolean changesFrames() {
        return (this.scope & SCOPE_FRAMES) != 0;
    }

    boolean changesCodecPrivate() {
        return (this.scope & SCOPE_CODEC_PRIVATE) != 0;
    }

    /**
     * Restores the original data. Only allowed without a {@link #getProblem()}.
     *
     * @return A new array that contains nothing else, or NULL if the data is broken.
     */
    byte @Nullable [] decode(byte @NotNull [] data, int offset, int size) {
        if (this.algorithm == ALGORITHM_ZLIB) return inflate(data, offset, size);
        byte[] result = Arrays.copyOf(this.prefix, this.prefix.length + size);
        System.arraycopy(data, offset, result, this.prefix.length, size);
        return result;
    }

    private static byte @Nullable [] inflate(byte[] data, int offset, int size) {
        Inflater inflater = new Inflater();
        try {
            inflater.setInput(data, offset, size);
            byte[] result = new byte[Math.max(MIN_INFLATED_SIZE, (int) Math.min(MAX_FRAME_SIZE, size * 4L))];
            int length = 0;
            while (true) {
                int count = inflater.inflate(result, length, result.length - length);
                length += count;
                if (inflater.finished()) return Arrays.copyOf(result, length);
                if (length == result.length) {
                    if (length == MAX_FRAME_SIZE) return null;
                    result = Arrays.copyOf(result, (int) Math.min(MAX_FRAME_SIZE, length * 2L));
                } else if (count == 0) {
                    // The data is cut off, or needs a dictionary that nobody has
                    return null;
                }
            }
        } catch (DataFormatException ex) {
            return null;
        } finally {
            inflater.end();
        }
    }

}
