package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.subtitle.SubtitleFormat;
import de.keksuccino.persephone.media.subtitle.tx3g.TimedTextPacket;
import de.keksuccino.persephone.media.subtitle.vtt.file.VttPacket;
import de.keksuccino.persephone.media.video.container.Packet;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns samples with subtitles into packets, in the format that the renderers want. MP4 files store subtitles in another way than all others:
 * <ul>
 *     <li>Samples follow each other without gaps, and only one of them counts at a time. If there is nothing to see, there is a sample without text, which doesn't become a packet.</li>
 *     <li>If several cues of WebVTT are visible at the same time, they are in the same sample, and become several packets. Whenever one of them starts or ends, a new sample starts with everything
 *     that is visible from then on. So long cues get cut into several packets that continue each other.</li>
 *     <li>If the edit list leaves out something in the middle of a sample, the sample becomes several packets too.</li>
 * </ul>
 */
final class SubtitlePackets {

    /** The size of the text, which is all that a sample without text has. */
    private static final int EMPTY_TEXT_SIZE = 2;
    /** Boxes of WebVTT samples have a size and a type, and the text of a cue is a box inside of another one. */
    private static final int EMPTY_CUE_SIZE = 2 * BoxReader.HEADER_SIZE;

    /** Hours, minutes, seconds and milliseconds. The hours can be missing. */
    private static final Pattern TIME = Pattern.compile("(?:(\\d{2,9}):)?(\\d{2}):(\\d{2})\\.(\\d{3})");

    private final MediaTrack track;
    private final EditList edits;
    private final boolean webVtt;
    /** What is left of the current sample. */
    private final ArrayDeque<Packet> packets = new ArrayDeque<>();

    SubtitlePackets(@NotNull MediaTrack track) {
        this.track = track;
        this.edits = track.getEdits();
        this.webVtt = track.getBox().getDescription().getSubtitleFormat() == SubtitleFormat.WEBVTT;
    }

    /**
     * If a sample of this size can have a text. Many files have one without text between all others, and nobody has to read them.
     */
    boolean canBeVisible(int size) {
        return size > (this.webVtt ? EMPTY_CUE_SIZE : EMPTY_TEXT_SIZE);
    }

    /**
     * Adds the packets of a sample.
     *
     * @param description Number of its sample entry, starting with 1.
     * @param start When it starts in the media, in nanoseconds.
     * @param end When it ends in the media. The same as the start if nobody knows it.
     */
    void add(byte @NotNull [] sample, int description, long start, long end) {
        for (int part = 0; part < this.edits.getPartCount(); part++) {
            long from = Math.max(start, this.edits.getStart(part));
            long until = Math.min(end, this.edits.getEnd(part));
            boolean visible = (start < end) ? from < until : (from == start && start < this.edits.getEnd(part));
            if (!visible) continue;
            long time = this.edits.getTime(part) + from - this.edits.getStart(part);
            if (this.webVtt) {
                this.addCues(sample, start, from, time, until - from);
            } else {
                this.add(TimedTextPacket.create(description - 1, (int) toMillis(from - start), sample), time, until - from);
            }
        }
    }

    private void add(byte[] data, long time, long duration) {
        this.packets.add(new Packet(this.track.getType(), time, duration, 0, true, data, 0, data.length));
    }

    private static long toMillis(long nanos) {
        return Math.round(nanos / 1.0e6);
    }

    /**
     * Adds a packet for every cue of a WebVTT sample (ISO/IEC 14496-30, section 7). Timestamps inside of a text are times of the original file, so every packet needs the one that belongs to its
     * start.
     *
     * @param sampleStart When the sample starts in the media.
     * @param start When the packet starts in the media.
     * @param time When the packet starts in the video.
     */
    private void addCues(byte[] sample, long sampleStart, long start, long time, long duration) {
        for (int position = 0, size; (size = getBoxSize(sample, position, sample.length)) > 0; position += size) {
            if (BoxReader.getInt(sample, position + 4) != BoxTypes.VTTC) continue;
            String identifier = "";
            String settings = "";
            int text = 0;
            int textSize = 0;
            long clock = toMillis(sampleStart);
            int end = position + size;
            for (int child = position + BoxReader.HEADER_SIZE, childSize; (childSize = getBoxSize(sample, child, end)) > 0; child += childSize) {
                int content = child + BoxReader.HEADER_SIZE;
                int contentSize = childSize - BoxReader.HEADER_SIZE;
                switch (BoxReader.getInt(sample, child + 4)) {
                    case BoxTypes.IDEN -> identifier = new String(sample, content, contentSize, StandardCharsets.UTF_8);
                    case BoxTypes.STTG -> settings = new String(sample, content, contentSize, StandardCharsets.UTF_8);
                    case BoxTypes.PAYL -> {
                        text = content;
                        textSize = contentSize;
                    }
                    case BoxTypes.CTIM -> clock = parseTime(new String(sample, content, contentSize, StandardCharsets.UTF_8), clock);
                    default -> {
                    }
                }
            }
            if (textSize == 0) continue;
            clock += toMillis(start - sampleStart);
            this.add(VttPacket.create(identifier, clock, toMillis(duration), settings, sample, text, textSize), time, duration);
        }
    }

    /**
     * Returns the size of the box at the position, or 0 if there is none or if it goes over the end.
     */
    private static int getBoxSize(byte[] sample, int position, int end) {
        if (end - position < BoxReader.HEADER_SIZE) return 0;
        int size = BoxReader.getInt(sample, position);
        return (size >= BoxReader.HEADER_SIZE && size <= end - position) ? size : 0;
    }

    /**
     * @param defaultTime For everything that isn't a time.
     * @return In milliseconds.
     */
    private static long parseTime(String text, long defaultTime) {
        Matcher time = TIME.matcher(text);
        if (!time.matches()) return defaultTime;
        long hours = (time.group(1) != null) ? Long.parseLong(time.group(1)) : 0;
        return ((hours * 60 + Long.parseLong(time.group(2))) * 60 + Long.parseLong(time.group(3))) * 1000 + Long.parseLong(time.group(4));
    }

    /**
     * If there are no packets left of the last sample.
     */
    boolean isEmpty() {
        return this.packets.isEmpty();
    }

    /**
     * Takes out the next packet of the last sample, or returns NULL if there is none.
     */
    @Nullable
    Packet poll() {
        return this.packets.poll();
    }

    void clear() {
        this.packets.clear();
    }

}
