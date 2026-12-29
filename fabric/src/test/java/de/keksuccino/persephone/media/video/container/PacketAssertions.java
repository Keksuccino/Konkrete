package de.keksuccino.persephone.media.video.container;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Turns packets into short texts, which are easy to compare and to read when a test fails.
 */
public final class PacketAssertions {

    private static final long NANOS_PER_MILLI = 1_000_000;

    private PacketAssertions() {
    }

    /**
     * Track, timestamp and duration in milliseconds, discard padding in nanoseconds, key frame flag and a hash of the data.
     */
    @NotNull
    public static String describe(@NotNull Packet packet) {
        byte[] data = Arrays.copyOfRange(packet.data(), packet.offset(), packet.offset() + packet.size());
        return packet.track() + " " + packet.timestampNanos() / NANOS_PER_MILLI + " " + packet.durationNanos() / NANOS_PER_MILLI + " " + packet.discardPaddingNanos() + " " + (packet.keyFrame() ? "key" : "-") + " " + Arrays.hashCode(data);
    }

    /**
     * @param description Like the one of {@link #describe(Packet)}, but without the hash.
     */
    public static void assertPacket(@Nullable Packet packet, @NotNull String description, byte @NotNull [] data) {
        assertNotNull(packet);
        assertEquals(description + " " + Arrays.hashCode(data), describe(packet));
        assertEquals(data.length, packet.size());
    }

    /**
     * Describes all packets up to the end of the video.
     */
    @NotNull
    public static List<String> readAll(@NotNull Demuxer demuxer) throws IOException {
        List<String> packets = new ArrayList<>();
        for (Packet packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) packets.add(describe(packet));
        return packets;
    }

}
