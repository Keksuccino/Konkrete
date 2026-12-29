package de.keksuccino.persephone.media.video.decoder;

import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

/**
 * A tiny video (IVF file in Base64) made from generated test patterns.
 *
 * @param md5 MD5 of all visible pixels of all pictures, plane after plane. It comes from another decoder.
 * @param pictures How many pictures the video has. That can be less than the number of packets, because some of them have only hidden frames.
 */
public record VideoSample(@NotNull String md5, int pictures, @NotNull String file) {

    /**
     * The data of every packet. The arrays are new ones for every call.
     */
    @NotNull
    public List<byte[]> packets() {
        byte[] bytes = Base64.getDecoder().decode(this.file);
        ByteBuffer buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        List<byte[]> packets = new ArrayList<>();
        // The file header has 32 bytes. Every packet starts with its size (4 bytes) and its timestamp (8 bytes).
        int position = 32;
        while (position < bytes.length) {
            int size = buffer.getInt(position);
            packets.add(Arrays.copyOfRange(bytes, position + 12, position + 12 + size));
            position += 12 + size;
        }
        return packets;
    }

}
