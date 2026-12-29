package de.keksuccino.persephone.media.video.mp4;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * The descriptor in the "esds" box (ISO/IEC 14496-1, section 7.2.6), which describes streams that have no sample entry type of their own.
 *
 * @param objectType The object type indication, which stands for the codec.
 * @param setupData Setup data of the codec (DecoderSpecificInfo), empty if there is none.
 */
record ElementaryStream(int objectType, byte @NotNull [] setupData) {

    private static final int ES_DESCRIPTOR = 0x03;
    private static final int DECODER_CONFIG_DESCRIPTOR = 0x04;
    private static final int DECODER_SPECIFIC_INFO = 0x05;
    // Flags of the ES_Descriptor, which tell about fields between them and the next descriptor
    private static final int DEPENDENCE_FLAG = 0x80;
    private static final int URL_FLAG = 0x40;
    private static final int CLOCK_REFERENCE_FLAG = 0x20;
    /** Object type, stream type, buffer size and two bitrates. */
    private static final int DECODER_CONFIG_SIZE = 13;
    private static final int MAX_SIZE_BYTES = 4;
    /** Version and flags of the box. */
    private static final int BOX_FIELDS_SIZE = 4;

    /**
     * @param data The content of the box.
     * @return NULL if the descriptor is broken.
     */
    @Nullable
    static ElementaryStream parse(byte @NotNull [] data) {
        int start = findContent(data, BOX_FIELDS_SIZE, ES_DESCRIPTOR);
        if (start >= 0 && start + 3 <= data.length) {
            int flags = data[start + 2];
            start += 3;
            if ((flags & DEPENDENCE_FLAG) != 0) start += 2;
            if ((flags & URL_FLAG) != 0) start += 1 + ((start < data.length) ? data[start] & 0xFF : 0);
            if ((flags & CLOCK_REFERENCE_FLAG) != 0) start += 2;
        } else {
            // Some files leave out the outer descriptor
            start = BOX_FIELDS_SIZE;
        }
        start = findContent(data, start, DECODER_CONFIG_DESCRIPTOR);
        if (start < 0 || start >= data.length) return null;
        int objectType = data[start] & 0xFF;
        int setupStart = findContent(data, start + DECODER_CONFIG_SIZE, DECODER_SPECIFIC_INFO);
        if (setupStart < 0) return new ElementaryStream(objectType, new byte[0]);
        int setupEnd = Math.min(data.length, setupStart + readSize(data, start + DECODER_CONFIG_SIZE + 1));
        return new ElementaryStream(objectType, Arrays.copyOfRange(data, setupStart, Math.max(setupStart, setupEnd)));
    }

    /**
     * Returns where the content of a descriptor starts, or -1 if there is another one or none at the position.
     */
    private static int findContent(byte[] data, int position, int tag) {
        if (position >= data.length || data[position] != tag) return -1;
        // The size has 7 bits per byte, and the highest bit tells if there is one more byte
        for (int i = 1; i <= MAX_SIZE_BYTES && position + i < data.length; i++) {
            if ((data[position + i] & 0x80) == 0) return position + i + 1;
        }
        return -1;
    }

    private static int readSize(byte[] data, int position) {
        int size = 0;
        for (int i = position; i < data.length; i++) {
            size = (size << 7) | (data[i] & 0x7F);
            if ((data[i] & 0x80) == 0) break;
        }
        return size;
    }

}
