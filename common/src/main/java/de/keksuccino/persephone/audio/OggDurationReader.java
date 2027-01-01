package de.keksuccino.persephone.audio;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;
import java.util.Arrays;

/**
 * Finds out how long an Ogg Vorbis file is, without decoding it. All sounds of Minecraft have this format.
 *
 * <p>Ogg files consist of pages, and every page knows the number of audio samples up to its end. So this only needs the first page, which has the sample rate, and the last one.</p>
 */
final class OggDurationReader {

    private static final int PAGE_SIGNATURE = 0x4F676753; // OggS
    /** The signature, the version, the flags, the sample number, the ID of the stream, two other numbers, and the number of segments. The sizes of the segments follow after that. */
    private static final int PAGE_HEADER_SIZE = 27;
    private static final int SAMPLE_NUMBER_OFFSET = 6;
    private static final int STREAM_ID_OFFSET = 14;
    private static final int MAX_PAGE_SIZE = PAGE_HEADER_SIZE + 255 + (255 * 255);
    /** The start of the first packet: its type, {@code vorbis}, the version, the number of channels and the sample rate. */
    private static final int STREAM_HEADER_SIZE = 16;
    private static final int SAMPLE_RATE_OFFSET = 12;
    private static final long STREAM_SIGNATURE = 0x01766F7262697300L; // 1, vorbis, and the first byte of the version

    private OggDurationReader() {
    }

    /**
     * Skips everything between the start and the end if the stream is a normal file, and has to read all of it otherwise. Doesn't close the stream.
     *
     * @return NULL if it's no Ogg Vorbis file, or if its end is missing.
     */
    @Nullable
    static Duration read(@NotNull InputStream stream) throws IOException {
        ByteBuffer page = ByteBuffer.wrap(stream.readNBytes(PAGE_HEADER_SIZE));
        if ((page.capacity() < PAGE_HEADER_SIZE) || (page.getInt(0) != PAGE_SIGNATURE)) return null;
        stream.skipNBytes(Byte.toUnsignedInt(page.get(PAGE_HEADER_SIZE - 1)));
        ByteBuffer header = ByteBuffer.wrap(stream.readNBytes(STREAM_HEADER_SIZE));
        if ((header.capacity() < STREAM_HEADER_SIZE) || (header.getLong(0) != STREAM_SIGNATURE)) return null;
        long sampleRate = Integer.toUnsignedLong(header.order(ByteOrder.LITTLE_ENDIAN).getInt(SAMPLE_RATE_OFFSET));
        long samples = findLastSampleNumber(ByteBuffer.wrap(readEnd(stream)), page.getInt(STREAM_ID_OFFSET));
        return ((sampleRate > 0L) && (samples >= 0L)) ? Duration.ofMillis(Math.round((samples * 1000.0D) / sampleRate)) : null;
    }

    /**
     * @return At least the last page, if it's complete.
     */
    private static byte @NotNull [] readEnd(@NotNull InputStream stream) throws IOException {
        // Compressed streams don't know how much is left, so they skip nothing here
        long skippable = (long)stream.available() - MAX_PAGE_SIZE;
        if (skippable > 0L) stream.skip(skippable);
        byte[] end = new byte[MAX_PAGE_SIZE * 2];
        int size = 0;
        while (true) {
            int read = stream.read(end, size, end.length - size);
            if (read < 0) return Arrays.copyOf(end, size);
            size += read;
            if (size < end.length) continue;
            System.arraycopy(end, MAX_PAGE_SIZE, end, 0, MAX_PAGE_SIZE);
            size = MAX_PAGE_SIZE;
        }
    }

    /**
     * @return -1 if there is no page of the stream.
     */
    private static long findLastSampleNumber(@NotNull ByteBuffer data, int streamId) {
        for (int i = data.capacity() - PAGE_HEADER_SIZE; i >= 0; i--) {
            // The audio can have the signature in it too, so the other values have to fit as well
            if ((data.getInt(i) != PAGE_SIGNATURE) || (data.get(i + 4) != 0) || (data.getInt(i + STREAM_ID_OFFSET) != streamId)) continue;
            long sampleNumber = Long.reverseBytes(data.getLong(i + SAMPLE_NUMBER_OFFSET));
            // Pages in the middle of a big packet have -1
            if (sampleNumber >= 0L) return sampleNumber;
        }
        return -1L;
    }

}
