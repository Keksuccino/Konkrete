package de.keksuccino.persephone.media.image;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

final class FileImageSource implements ImageSource {

    private static final Logger LOGGER = LogManager.getLogger();

    private final FileChannel channel;
    private final String name;

    FileImageSource(@NotNull FileChannel channel, @NotNull String name) {
        this.channel = channel;
        this.name = name;
    }

    void append(byte @NotNull [] bytes, int count) throws IOException {
        ByteBuffer buffer = ByteBuffer.wrap(bytes, 0, count);
        while (buffer.hasRemaining()) {
            this.channel.write(buffer);
        }
    }

    @Override
    public int read(@NotNull ByteBuffer target, long position) throws IOException {
        return this.channel.read(target, position);
    }

    @Override
    public long size() throws IOException {
        return this.channel.size();
    }

    @Override
    public void close() {
        try {
            this.channel.close();
        } catch (IOException ex) {
            LOGGER.warn("[PERSEPHONE] Failed to close an image file: {}", this.name, ex);
        }
    }

}
