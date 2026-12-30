package de.keksuccino.persephone.media.image;

import de.keksuccino.persephone.media.image.animated.AnimatedFrameDecoder;
import de.keksuccino.persephone.media.image.animated.AnimatedImage;
import de.keksuccino.persephone.media.image.animated.AnimatedImageFrame;
import de.keksuccino.persephone.util.CloseableUtils;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.stb.STBImage;
import org.lwjgl.system.MemoryUtil;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;

/**
 * An image that gets decoded by stb, which is a part of Minecraft. It never is animated.
 */
final class StbImage implements AnimatedImage {

    /** These images can't get decoded piece by piece, so the whole file has to fit into the memory. */
    private static final long MAX_FILE_BYTES = 128L * 1024L * 1024L;

    private final ImageSource source;
    private final StillFrame frame;

    private StbImage(@NotNull ImageSource source, int width, int height) {
        this.source = source;
        this.frame = new StillFrame(width, height);
    }

    @NotNull
    static StbImage read(@NotNull ImageSource source, @NotNull String name) throws IOException {
        ByteBuffer file = null;
        try {
            file = readFile(source);
            int[] width = new int[1];
            int[] height = new int[1];
            if (!STBImage.stbi_info_from_memory(file, width, height, new int[1])) throw new IOException("The image is broken: " + STBImage.stbi_failure_reason());
            AnimatedImage.checkSize(width[0], height[0]);
            return new StbImage(source, width[0], height[0]);
        } catch (Throwable ex) {
            CloseableUtils.closeAfterProblem(source, ex);
            throw ex;
        } finally {
            MemoryUtil.memFree(file);
        }
    }

    /**
     * @return Native memory that the caller has to free.
     */
    @NotNull
    private static ByteBuffer readFile(@NotNull ImageSource source) throws IOException {
        long size = source.size();
        if (size <= 0L) throw new IOException("The image file is empty");
        if (size > MAX_FILE_BYTES) throw new IOException("The image file is too big: " + size + " bytes");
        ByteBuffer file = MemoryUtil.memAlloc((int) size);
        try {
            while (file.hasRemaining()) {
                if (source.read(file, file.position()) <= 0) throw new ImageSourceChangedException("The image file got shorter while reading it");
            }
        } catch (Throwable ex) {
            MemoryUtil.memFree(file);
            throw ex;
        }
        return file.flip();
    }

    @Override
    @NotNull
    public String getFormatName() {
        return "JPEG or BMP";
    }

    @Override
    public int getWidth() {
        return this.frame.width;
    }

    @Override
    public int getHeight() {
        return this.frame.height;
    }

    @Override
    public boolean isAnimated() {
        return false;
    }

    @Override
    public int getNumPlays() {
        return 1;
    }

    @Override
    public int getFrameCount() {
        return 1;
    }

    @Override
    @NotNull
    public AnimatedImageFrame getFrame(int index) {
        return this.frame;
    }

    @Override
    @NotNull
    public AnimatedFrameDecoder createFrameDecoder() {
        return new Decoder();
    }

    @Override
    public void close() {
        this.source.close();
    }

    private record StillFrame(int width, int height) implements AnimatedImageFrame {

        @Override
        public int x() {
            return 0;
        }

        @Override
        public int y() {
            return 0;
        }

        @Override
        public long delayNanos() {
            return 0L;
        }

        @Override
        @NotNull
        public Disposal disposal() {
            return Disposal.KEEP;
        }

        @Override
        @NotNull
        public Blending blending() {
            return Blending.REPLACE;
        }

    }

    private final class Decoder implements AnimatedFrameDecoder {

        @Override
        public void decode(int frameIndex, @NotNull RowConsumer consumer) throws IOException {
            int width = StbImage.this.getWidth();
            int height = StbImage.this.getHeight();
            ByteBuffer pixels = this.decodePixels(width, height);
            try {
                IntBuffer rows = pixels.order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
                int[] row = new int[width];
                for (int y = 0; y < height; y++) {
                    rows.get(row);
                    consumer.acceptRow(y, 0, 1, row, width);
                }
            } finally {
                STBImage.stbi_image_free(pixels);
            }
        }

        @NotNull
        private ByteBuffer decodePixels(int width, int height) throws IOException {
            int[] decodedWidth = new int[1];
            int[] decodedHeight = new int[1];
            ByteBuffer pixels;
            // Never keep this memory for later, because closing the image in another thread would have to free it while stb still reads it
            ByteBuffer file = readFile(StbImage.this.source);
            try {
                pixels = STBImage.stbi_load_from_memory(file, decodedWidth, decodedHeight, new int[1], STBImage.STBI_rgb_alpha);
            } finally {
                MemoryUtil.memFree(file);
            }
            if (pixels == null) throw new IOException("The image is broken: " + STBImage.stbi_failure_reason());
            if ((decodedWidth[0] != width) || (decodedHeight[0] != height)) {
                STBImage.stbi_image_free(pixels);
                throw new ImageSourceChangedException("The size of the image changed");
            }
            return pixels;
        }

        @Override
        public void close() {
        }

    }

}
