package de.keksuccino.persephone.media.video;

import de.keksuccino.persephone.media.video.av1.Av1Decoder;
import de.keksuccino.persephone.media.video.av1.Av1WarmUpVideo;
import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import de.keksuccino.persephone.media.video.decoder.job.DecoderThreads;
import de.keksuccino.persephone.media.video.decoder.job.ThreadedDecoder;
import de.keksuccino.persephone.media.video.vp8.Vp8Decoder;
import de.keksuccino.persephone.media.video.vp8.Vp8WarmUpVideo;
import de.keksuccino.persephone.media.video.vp9.Vp9Decoder;
import de.keksuccino.persephone.media.video.vp9.Vp9WarmUpVideo;
import de.keksuccino.persephone.threading.DaemonThreads;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Prepares the decoders before the first video starts. Java first runs new code very slowly and only compiles what gets used a lot, so the first second of the first video needs
 * several times as long as the rest. Decoding a tiny video over and over again in the background gets that done early.
 */
final class DecoderWarmUp {

    /** After about this many pictures, nearly everything important is compiled. */
    private static final int PICTURES = 3000;
    private static final long MAX_NANOS = 8_000_000_000L;
    private static final long WAIT_MILLIS = 1000L;

    /** The codecs whose warm-up waits, runs or is done. {@link #start(VideoCodec...)} ignores them. */
    private static final Set<VideoCodec> STARTED = EnumSet.noneOf(VideoCodec.class);
    private static final ArrayDeque<VideoCodec> WAITING = new ArrayDeque<>();
    private static boolean running;

    private DecoderWarmUp() {
    }

    /**
     * Starts the warm-up in the background, one codec after the other. It takes a few seconds per codec and stops as soon as a real video gets decoded. The next call for that
     * codec starts it again then. A call for a codec whose warm-up waits, runs or is done does nothing.
     *
     * @param codecs The most important one first. None for all of them.
     */
    static synchronized void start(@NotNull VideoCodec @NotNull ... codecs) {
        for (VideoCodec codec : (codecs.length > 0) ? codecs : VideoCodec.values()) {
            if (STARTED.add(codec)) WAITING.add(codec);
        }
        if (running || WAITING.isEmpty()) return;
        running = true;
        DaemonThreads.start("Persephone-VideoDecoderWarmUp", DecoderWarmUp::run);
    }

    @Nullable
    private static synchronized VideoCodec takeNext() {
        VideoCodec codec = WAITING.poll();
        if (codec == null) running = false;
        return codec;
    }

    /**
     * Lets the next {@link #start(VideoCodec...)} start the warm-up of a codec again, because a real video came in between.
     */
    private static synchronized void forget(VideoCodec codec) {
        STARTED.remove(codec);
    }

    private static void run() {
        Thread.currentThread().setPriority(Thread.MIN_PRIORITY);
        for (VideoCodec codec = takeNext(); codec != null; codec = takeNext()) {
            try {
                if (!warmUp(codec)) forget(codec);
            } catch (Exception ignored) {
                // Then the first real video has to do it. The other codecs still get their warm-up
            }
        }
    }

    /**
     * @return False if a real video was more important.
     */
    private static boolean warmUp(VideoCodec codec) throws VideoFormatException, InterruptedException {
        long end = System.nanoTime() + MAX_NANOS;
        List<byte[]> packets = readPackets(getVideo(codec));
        try (ThreadedDecoder<?> decoder = createDecoder(codec)) {
            decoder.setBackground();
            int pictures = 0;
            while ((pictures < PICTURES) && (System.nanoTime() < end)) {
                if (DecoderThreads.INSTANCE.hasPlayingDecoders() || DecoderThreads.INSTANCE.hasBusyDecoders()) return false;
                for (byte[] packet : packets) {
                    decoder.submit(packet, 0, packet.length, 0L);
                }
                for (DecodedPicture picture = decoder.await(WAIT_MILLIS); picture != null; picture = decoder.await(WAIT_MILLIS)) {
                    picture.release();
                    pictures++;
                }
            }
        }
        return true;
    }

    private static String getVideo(VideoCodec codec) {
        return switch (codec) {
            case AV1 -> Av1WarmUpVideo.FILE;
            case VP9 -> Vp9WarmUpVideo.FILE;
            case VP8 -> Vp8WarmUpVideo.FILE;
        };
    }

    private static ThreadedDecoder<?> createDecoder(VideoCodec codec) {
        return switch (codec) {
            case AV1 -> new Av1Decoder();
            case VP9 -> new Vp9Decoder();
            case VP8 -> new Vp8Decoder();
        };
    }

    /**
     * Reads the packets of an IVF file.
     */
    @NotNull
    private static List<byte[]> readPackets(@NotNull String base64) {
        ByteBuffer buffer = ByteBuffer.wrap(Base64.getDecoder().decode(base64)).order(ByteOrder.LITTLE_ENDIAN);
        List<byte[]> packets = new ArrayList<>();
        // The file header has 32 bytes. Every packet starts with its size (4 bytes) and its timestamp (8 bytes).
        buffer.position(32);
        while (buffer.hasRemaining()) {
            byte[] packet = new byte[buffer.getInt()];
            buffer.getLong();
            buffer.get(packet);
            packets.add(packet);
        }
        return packets;
    }

}
