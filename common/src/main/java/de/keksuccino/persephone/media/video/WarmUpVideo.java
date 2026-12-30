package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.av1.Av1Decoder;
import de.keksuccino.persephone.media.video.decoder.job.ThreadedDecoder;
import de.keksuccino.persephone.media.video.vp8.Vp8Decoder;
import de.keksuccino.persephone.media.video.vp9.Vp9Decoder;
import org.jetbrains.annotations.NotNull;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * The tiny videos that {@link DecoderWarmUp} decodes, one for every kind of video whose decoder has code of its own.<br><br>
 *
 * Each of them is an IVF file with several clips behind each other. All clips start with a key frame, so the decoder doesn't care that they have different sizes. The last one is a normal video, which shows Java what
 * happens most of the time. All others are for the rest: they consist of random decisions, and were chosen because they take many branches that the normal video doesn't have. {@link DecoderWarmUp} explains why that's
 * important.<br>
 * The decoders can change without changing these files. Then the first video starts a bit slower, but nothing gets wrong.
 */
enum WarmUpVideo {

    AV1("av1_8_bit.ivf", Av1Decoder::new),
    /** Also for 12 bits, which nearly nobody uses. Most of the code is the same as for 10 bits. */
    AV1_10_BIT("av1_10_bit.ivf", Av1Decoder::new),
    VP9("vp9_8_bit.ivf", Vp9Decoder::new),
    /** Also for 12 bits, like {@link #AV1_10_BIT}. */
    VP9_10_BIT("vp9_10_bit.ivf", Vp9Decoder::new),
    VP8("vp8.ivf", Vp8Decoder::new);

    private static final String FOLDER = "/assets/persephone/video/warm_up/";
    private static final int FILE_HEADER_BYTES = 32;

    private final String file;
    private final Supplier<ThreadedDecoder<?>> decoders;

    WarmUpVideo(@NotNull String file, @NotNull Supplier<ThreadedDecoder<?>> decoders) {
        this.file = file;
        this.decoders = decoders;
    }

    @NotNull
    static WarmUpVideo of(@NotNull VideoCodec codec, int bitDepth) {
        return switch (codec) {
            case AV1 -> (bitDepth > 8) ? AV1_10_BIT : AV1;
            case VP9 -> (bitDepth > 8) ? VP9_10_BIT : VP9;
            case VP8 -> VP8;
        };
    }

    @NotNull
    ThreadedDecoder<?> createDecoder() {
        return this.decoders.get();
    }

    /**
     * Reads the file and returns the data of all its packets, in their order.
     */
    @NotNull
    List<byte[]> readPackets() throws IOException {
        try (InputStream in = WarmUpVideo.class.getResourceAsStream(FOLDER + this.file)) {
            if (in == null) throw new FileNotFoundException("A video for the warm-up is missing: " + this.file);
            ByteBuffer buffer = ByteBuffer.wrap(in.readAllBytes()).order(ByteOrder.LITTLE_ENDIAN).position(FILE_HEADER_BYTES);
            List<byte[]> packets = new ArrayList<>();
            while (buffer.hasRemaining()) {
                byte[] packet = new byte[buffer.getInt()];
                // The timestamp
                buffer.getLong();
                buffer.get(packet);
                packets.add(packet);
            }
            return packets;
        }
    }

}
