package de.keksuccino.persephone.media.subtitle.tx3g;

import org.jetbrains.annotations.NotNull;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * What all packets of a Timed Text track need, but don't contain themselves. The demuxer makes it out of the header of the video file, and it gets to the renderer as the bytes of
 * {@link de.keksuccino.persephone.media.video.container.SubtitleTrackInfo#codecPrivate()}. Nothing else uses these bytes and they never get saved, so {@link #toBytes()} and {@link #parse(byte[])} are
 * the only definition of their format.
 *
 * @param timeScale Ticks per second for the times inside of the packets.
 * @param entries The sample entries of the track. {@link TimedTextPacket} tells which one a packet uses.
 */
public record TimedTextSetup(@NotNull TextRegion region, long timeScale, @NotNull List<Entry> entries) {

    public byte @NotNull [] toBytes() {
        int size = TextRegion.SIZE + Long.BYTES + Integer.BYTES;
        for (Entry entry : this.entries) size += 1 + Integer.BYTES + entry.data.length;
        ByteBuffer target = ByteBuffer.allocate(size);
        this.region.write(target);
        target.putLong(this.timeScale).putInt(this.entries.size());
        for (Entry entry : this.entries) target.put((byte) (entry.quickTime ? 1 : 0)).putInt(entry.data.length).put(entry.data);
        return target.array();
    }

    /**
     * @param data Made by {@link #toBytes()}.
     */
    @NotNull
    static TimedTextSetup parse(byte @NotNull [] data) {
        ByteBuffer source = ByteBuffer.wrap(data);
        TextRegion region = TextRegion.read(source);
        long timeScale = source.getLong();
        int count = source.getInt();
        List<Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            boolean quickTime = source.get() != 0;
            byte[] content = new byte[source.getInt()];
            source.get(content);
            entries.add(new Entry(quickTime, content));
        }
        return new TimedTextSetup(region, timeScale, entries);
    }

    /**
     * A sample entry of the track.
     *
     * @param quickTime If it has the type "text", which is an older format from QuickTime files, and not "tx3g". The samples that use the entry are different then too.
     * @param data The content of the box, starting with the 8 bytes that all sample entries have.
     */
    public record Entry(boolean quickTime, byte @NotNull [] data) {
    }

}
