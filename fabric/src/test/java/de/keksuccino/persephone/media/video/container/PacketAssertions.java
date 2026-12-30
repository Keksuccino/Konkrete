package de.keksuccino.persephone.media.video.container;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
     * Reads only the audio of a file with 40 seconds of video, whose audio has 20 ms per packet and only the seconds 0 to 4 and 30 to 32. The rest are pauses, see {@link Demuxer#readPacket()}.
     *
     * @param ends Where every second ends in the file.
     */
    public static void assertPausesAreFoundEarly(byte @NotNull [] file, int @NotNull [] ends, @NotNull Opener opener) throws IOException {
        List<Long> times = new ArrayList<>();
        int empty = 0;
        // Most reads fail at first, and then get repeated once more of the file is there. That must not change anything
        DownloadSource source = new DownloadSource(file);
        source.downloaded = file.length;
        Demuxer demuxer = opener.open(source);
        demuxer.selectTracks(demuxer.getAudioTrack().track());
        source.downloaded = 0;
        while (true) {
            try {
                Packet packet = demuxer.readPacket();
                if (packet == null) break;
                long time = packet.timestampNanos() / NANOS_PER_MILLI;
                if (packet.size() > 0) times.add(time);
                boolean pause = ((time > 4000L) && (time < 30_000L)) || (time > 32_000L);
                assertEquals(pause, packet.size() == 0, "Packet at " + time);
                if (packet.size() == 0) empty++;
            } catch (IOException ex) {
                source.downloaded += 97;
            }
        }
        assertEquals(LongStream.concat(LongStream.range(0L, 200L), LongStream.range(1500L, 1600L)).map(packet -> packet * 20L).boxed().toList(), times);

        Demuxer complete = opener.open(new ArrayByteSource(file));
        complete.selectTracks(complete.getAudioTrack().track());
        assertEquals(times.size() + empty, readAll(complete).size());

        for (int start : new int[]{0, 15}) {
            // The last three seconds of the pause only end with the next real packet
            for (int second = 16; second < 27; second++) {
                source.downloaded = file.length;
                demuxer.seek(start * 1000L * NANOS_PER_MILLI);
                // Three seconds are the least, and the times of the video can be a second apart. The search for the last audio before a pause can look 10 seconds ahead.
                source.downloaded = ends[Math.max(second + 5, (start > 0) ? (start + 12) : 0)];
                long time;
                do {
                    time = demuxer.readPacket().timestampNanos() / NANOS_PER_MILLI;
                } while (time < (second * 1000L));
                assertTrue(time < 30_000L, "Packet at " + time);
            }
        }
        // With the video, there is no need for empty packets
        complete.selectTracks(complete.getVideoTrack().track(), complete.getAudioTrack().track());
        for (Packet packet = complete.readPacket(); packet != null; packet = complete.readPacket()) assertTrue(packet.size() > 0);
    }

    /**
     * The constructor of a demuxer.
     */
    @FunctionalInterface
    public interface Opener {

        @NotNull
        Demuxer open(@NotNull ByteSource source) throws IOException;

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
