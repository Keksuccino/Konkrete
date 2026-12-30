package de.keksuccino.persephone.media.subtitle.vtt.file;

import de.keksuccino.persephone.media.subtitle.ass.script.EventIndex;
import de.keksuccino.persephone.media.subtitle.ass.script.KnownPackets;
import de.keksuccino.persephone.media.subtitle.ass.script.TextDecoder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The content of a WebVTT file, or of a WebVTT track in a video file. Only used by one thread at a time.<br><br>
 *
 * Most cues only exist as a piece of text, with the few numbers that are needed to find them. A {@link VttCue} gets made when it becomes visible, and thrown away when it's over. So files with a hundred thousand cues don't need much more memory
 * than their text.
 */
public final class VttFile {

    /** How much text the packets of a video can have. */
    private static final int MAX_PACKET_DATA = 1 << 28;
    /** The order in which cues look for their place (the text track cue order of HTML): by their start, and longer ones first. */
    private static final Comparator<VttCue> ORDER = Comparator.comparingLong(VttCue::getStartTime).thenComparing(Comparator.comparingLong(VttCue::getEndTime).reversed()).thenComparingInt(VttCue::getNumber);

    private final String language;
    private final List<String> styleSheets = new ArrayList<>();
    private final List<VttRegion> regions = new ArrayList<>();
    private final EventIndex index = new EventIndex();
    /** The text of all cues, and maybe of everything else in the file. */
    private byte[] data;
    private int dataSize;
    /** Where the ID, the line with the times and the text of every cue start in {@link #data}. An ID that doesn't exist has the same start as the times. */
    private int[] ids = new int[16];
    private int[] timings = new int[16];
    private int[] texts = new int[16];
    private int[] ends = new int[16];
    /** For every cue what turns the time of its text into the one of the video, see {@link VttCue#toTextTime(long)}. NULL if the cues come from a file. */
    private long @Nullable [] clockOffsets;
    /** NULL before the first packet. */
    @Nullable
    private KnownPackets knownPackets;

    /** The result of the last search, and from when until when it's right. Empty if it never is. */
    private List<VttCue> activeCues = List.of();
    private Map<Integer, VttCue> activeByNumber = Map.of();
    private long validFrom = Long.MAX_VALUE;
    private long validUntil = Long.MIN_VALUE;

    private VttFile(@NotNull String language, byte @NotNull [] data, int dataSize) {
        this.language = language;
        this.data = data;
        this.dataSize = dataSize;
    }

    /**
     * If a text is a WebVTT file. The word at its start decides it.
     *
     * @param text UTF-8, also with a byte order mark.
     */
    public static boolean isWebVtt(byte @NotNull [] text) {
        return VttParser.hasSignature(text, TextDecoder.getByteOrderMarkSize(text));
    }

    /**
     * Reads a complete file. Whatever is wrong in it gets left out.
     *
     * @param text UTF-8. The file keeps the array, so it must not get changed.
     * @param language Language of the text as a tag like {@code en-US}. NULL if it's unknown.
     */
    @NotNull
    public static VttFile parse(byte @NotNull [] text, @Nullable String language) {
        int start = TextDecoder.getByteOrderMarkSize(text);
        int end = text.length;
        if (hasCarriageReturn(text)) {
            byte[] copy = new byte[text.length];
            end = copyLines(text, start, text.length - start, copy, 0);
            start = 0;
            text = copy;
        }
        VttFile file = new VttFile((language != null) ? language : "", text, end);
        new VttParser(file, text, start, end).parse();
        file.trim();
        return file;
    }

    /**
     * Makes a file for a track in a video file. Its cues follow with {@link #addPacket(byte[], int, int, long, long)}.
     *
     * @param header The start of the file, with its regions and style sheets. Can be empty.
     */
    @NotNull
    public static VttFile createTrack(byte @NotNull [] header, @Nullable String language) {
        VttFile parsed = parse(header, language);
        VttFile file = new VttFile(parsed.language, new byte[1024], 0);
        file.styleSheets.addAll(parsed.styleSheets);
        file.regions.addAll(parsed.regions);
        file.clockOffsets = new long[file.ids.length];
        return file;
    }

    private static boolean hasCarriageReturn(byte[] text) {
        for (byte character : text) {
            if (character == '\r') return true;
        }
        return false;
    }

    /**
     * Copies a text and turns all kinds of line breaks into line feeds.
     *
     * @return Where the copy ends in the target.
     */
    private static int copyLines(byte[] source, int offset, int size, byte[] target, int position) {
        int end = offset + size;
        for (int i = offset; i < end; i++) {
            byte character = source[i];
            if (character == '\r') {
                if (((i + 1) < end) && (source[i + 1] == '\n')) continue;
                character = '\n';
            }
            target[position++] = character;
        }
        return position;
    }

    /**
     * Broken characters and zeros become replacement characters.
     */
    @NotNull
    static String decode(byte @NotNull [] data, int start, int end) {
        return new String(data, start, end - start, StandardCharsets.UTF_8).replace('\0', '\uFFFD');
    }

    void addStyleSheet(@NotNull String styleSheet) {
        this.styleSheets.add(styleSheet);
    }

    void addRegion(@NotNull VttRegion region) {
        this.regions.add(region);
    }

    /**
     * Adds a cue that is somewhere in the data. All positions are the first byte of something, and the line break in front of the next thing doesn't belong to it.
     *
     * @param idEnd The same as the start if there is no ID.
     */
    void addCue(long startTime, long endTime, int idStart, int idEnd, int timingStart, int textStart, int textEnd) {
        if (endTime > startTime) this.addCue(clampTime(startTime), clampTime(endTime), false, (idEnd > idStart) ? idStart : timingStart, timingStart, textStart, textEnd);
    }

    private void addCue(int startTime, int endTime, boolean open, int id, int timing, int text, int end) {
        int cue = this.index.size();
        if (cue == this.ids.length) this.resize(EventIndex.grow(cue));
        this.index.add(startTime, endTime, open);
        this.ids[cue] = id;
        this.timings[cue] = timing;
        this.texts[cue] = text;
        this.ends[cue] = end;
        this.validUntil = Long.MIN_VALUE;
    }

    private static int clampTime(long time) {
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, time));
    }

    private void resize(int size) {
        this.ids = Arrays.copyOf(this.ids, size);
        this.timings = Arrays.copyOf(this.timings, size);
        this.texts = Arrays.copyOf(this.texts, size);
        this.ends = Arrays.copyOf(this.ends, size);
        if (this.clockOffsets != null) this.clockOffsets = Arrays.copyOf(this.clockOffsets, size);
    }

    /**
     * Gives back the memory that is only useful for adding more cues.
     */
    private void trim() {
        this.index.trim();
        this.resize(Math.max(1, this.index.size()));
    }

    /**
     * Adds the cue of a packet. It has three parts, each on a line of its own: the ID, which can be empty, the times with the settings behind them like in a file, and the text, which can have several lines.<br><br>
     *
     * When the cue is visible depends on the times of the packet. The start in the line only tells which time in the text is the start of the packet, because some containers change all timestamps in the text and others
     * don't. The end in the line doesn't matter.<br><br>
     *
     * Does nothing if the same packet was there before.
     *
     * @param time When the cue appears, in milliseconds.
     * @param duration In milliseconds. 0 if it's unknown, then the cue disappears when the next one starts.
     */
    public void addPacket(byte @NotNull [] packet, int offset, int size, long time, long duration) {
        if (size > (MAX_PACKET_DATA - this.dataSize)) return;
        if (this.knownPackets == null) this.knownPackets = new KnownPackets();
        if (!this.knownPackets.add(time, duration, packet, offset, size)) return;
        if ((this.dataSize + size) > this.data.length) this.data = Arrays.copyOf(this.data, Math.max(this.dataSize + size, EventIndex.grow(this.dataSize)));
        int start = this.dataSize;
        int end = copyLines(packet, offset, size, this.data, start);
        int timing = this.findLineEnd(start, end) + 1;
        if (timing > end) return;
        int timingEnd = this.findLineEnd(timing, end);
        TimestampReader times = new TimestampReader(decode(this.data, timing, timingEnd));
        if (!times.readTimings()) return;
        int cue = this.index.size();
        this.addCue(clampTime(time), clampTime(time + duration), duration <= 0L, ((timing - start) > 1) ? start : timing, timing, Math.min(timingEnd + 1, end), end);
        if (this.clockOffsets != null) this.clockOffsets[cue] = time - times.getStartTime();
        this.dataSize = end;
    }

    private int findLineEnd(int position, int end) {
        while ((position < end) && (this.data[position] != '\n')) position++;
        return position;
    }

    /**
     * How many cues there are. The ones that are never visible don't count.
     */
    public int size() {
        return this.index.size();
    }

    /**
     * The content of all style blocks, in the order of the file.
     */
    @NotNull
    public List<String> getStyleSheets() {
        return this.styleSheets;
    }

    /**
     * Finds all cues that are visible at a time, in the order in which they look for their place.
     *
     * @param time In milliseconds. Can go forward and back in any steps.
     * @return The same list as in the last call if nothing appears or disappears between the two times. A cue is the same object as long as it's visible.
     */
    @NotNull
    public List<VttCue> getActive(long time) {
        if ((time < this.validFrom) || (time >= this.validUntil)) this.update(time);
        return this.activeCues;
    }

    /**
     * When the next cue appears or disappears after a time, in milliseconds. {@link Long#MAX_VALUE} if nothing comes anymore, but new packets can change that.
     */
    public long getNextChange(long time) {
        if ((time < this.validFrom) || (time >= this.validUntil)) this.update(time);
        return this.validUntil;
    }

    private void update(long time) {
        this.index.find(time);
        this.validFrom = time;
        this.validUntil = this.index.getNextChange();
        int count = this.index.getFoundCount();
        boolean same = count == this.activeCues.size();
        for (int i = 0; same && (i < count); i++) same = this.findActive(this.index.getFound(i)) != null;
        if (same) return;
        List<VttCue> cues = new ArrayList<>(count);
        Map<Integer, VttCue> byNumber = new HashMap<>();
        for (int i = 0; i < count; i++) {
            int number = this.index.getFound(i);
            VttCue cue = this.findActive(number);
            if (cue == null) cue = this.readCue(number);
            cues.add(cue);
            byNumber.put(number, cue);
        }
        cues.sort(ORDER);
        this.activeCues = Collections.unmodifiableList(cues);
        this.activeByNumber = byNumber;
    }

    /**
     * @return NULL if the cue wasn't visible in the last search, or if it got shorter because another one starts before its end.
     */
    @Nullable
    private VttCue findActive(int number) {
        VttCue cue = this.activeByNumber.get(number);
        return ((cue != null) && (cue.getEndTime() == this.index.getEnd(number))) ? cue : null;
    }

    @NotNull
    private VttCue readCue(int number) {
        int id = this.ids[number];
        int timing = this.timings[number];
        TimestampReader times = new TimestampReader(decode(this.data, timing, this.findLineEnd(timing, this.ends[number])));
        times.readTimings();
        return new VttCue(number, this.index.getStart(number), this.index.getEnd(number), decode(this.data, id, Math.max(id, timing - 1)), CueSettings.parse(times.getRemainder(), this.regions), decode(this.data, this.texts[number], this.ends[number]), this.language, (this.clockOffsets != null) ? this.clockOffsets[number] : 0L, this.clockOffsets != null);
    }

}
