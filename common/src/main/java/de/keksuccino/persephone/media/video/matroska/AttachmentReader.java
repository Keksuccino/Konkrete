package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.container.Attachment;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads the Attachments element (RFC 9559, section 5.1.6).
 */
final class AttachmentReader {

    /** Broken files can claim to have millions of them, and every one of them needs memory. */
    private static final int MAX_ATTACHMENTS = 10_000;

    private AttachmentReader() {
    }

    /**
     * Lists the files in the Attachments element at the position, without reading their content.
     *
     * @return NULL if the element isn't completely downloaded yet.
     */
    @Nullable
    static List<Attachment> readAll(@NotNull EbmlReader reader, long position) throws IOException {
        List<Attachment> attachments = new ArrayList<>();
        long end = reader.getEnd();
        long availableEnd = reader.getAvailableEnd(position);
        if (availableEnd < end && availableEnd - position < EbmlReader.MAX_HEADER_SIZE) return null;
        if (!reader.readElement(position, end) || reader.getId() != ElementIds.ATTACHMENTS || reader.getDataSize() == EbmlReader.UNKNOWN_SIZE) return attachments;
        if (reader.getDataEnd() > availableEnd && availableEnd < end) return null;
        end = Math.min(end, reader.getDataEnd());
        long next;
        for (long child = reader.getDataPosition(); reader.readChild(child, end) && attachments.size() < MAX_ATTACHMENTS; child = next) {
            next = reader.getDataEnd();
            if (reader.getId() != ElementIds.ATTACHED_FILE) continue;
            Attachment attachment = readFile(reader, reader.getDataPosition(), next);
            if (attachment != null) attachments.add(attachment);
        }
        return attachments;
    }

    @Nullable
    private static Attachment readFile(EbmlReader reader, long position, long end) throws IOException {
        String name = "";
        String mimeType = "";
        long dataPosition = -1;
        long dataSize = 0;
        for (long child = position; reader.readChild(child, end); child = reader.getDataEnd()) {
            switch (reader.getId()) {
                case ElementIds.FILE_NAME -> name = reader.readText();
                case ElementIds.FILE_MEDIA_TYPE -> mimeType = reader.readString();
                case ElementIds.FILE_DATA -> {
                    dataPosition = reader.getDataPosition();
                    dataSize = reader.getDataSize();
                }
                default -> {}
            }
        }
        return (dataPosition >= 0) ? new Attachment(name, mimeType, dataSize, dataPosition) : null;
    }

}
