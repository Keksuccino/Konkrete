package de.keksuccino.persephone.media.video.mp4;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntUnaryOperator;
import java.util.function.ToIntFunction;

import static de.keksuccino.persephone.media.video.mp4.Mp4Writer.*;

/**
 * A track of a file from the {@link Mp4Writer}, with its samples and everything that the header tells about them.
 */
final class Mp4Track {

    /**
     * @param duration In ticks of the track.
     * @param timeOffset How much later than it gets decoded the sample is shown, in ticks of the track.
     */
    private record Sample(byte[] data, int duration, int timeOffset, boolean keyFrame) {
    }

    private final int number;
    private final String handler;
    private final int timeScale;
    private final byte[][] sampleEntries;
    private final List<Sample> samples = new ArrayList<>();
    /** Where the chunks of the samples in the header are, from the start of the media data on. */
    private final List<Long> chunkPositions = new ArrayList<>();
    private int samplesPerChunk = 1;
    private IntUnaryOperator chunkEntries = chunk -> 1;
    private int sizeBits = 32;
    private long startTime;
    private int flags = 1;
    private int shownWidth;
    private int shownHeight;
    private int alternateGroup;
    private int x;
    private int y;
    private String language = "und";
    private String handlerName = "";
    private byte[] trackBoxes = new byte[0];
    private byte[] mediaBoxes = new byte[0];

    /**
     * @param handler The type of the track, like "vide".
     * @param timeScale Ticks per second.
     * @param sampleEntries The codec, see {@link Mp4Writer#videoEntry} and {@link Mp4Writer#audioEntry}.
     */
    Mp4Track(int number, String handler, int timeScale, byte[]... sampleEntries) {
        this.number = number;
        this.handler = handler;
        this.timeScale = timeScale;
        this.sampleEntries = sampleEntries;
    }

    Mp4Track add(byte[] data, int duration, int timeOffset, boolean keyFrame) {
        this.samples.add(new Sample(data, duration, timeOffset, keyFrame));
        return this;
    }

    /**
     * Adds a key frame, or a sample of a track that only has these.
     */
    Mp4Track add(byte[] data, int duration) {
        return this.add(data, duration, 0, true);
    }

    /**
     * How many samples are next to each other in the file until the ones of the next track follow. Files with movie fragments have one chunk of every track in each of them.
     */
    Mp4Track samplesPerChunk(int samplesPerChunk) {
        this.samplesPerChunk = samplesPerChunk;
        return this;
    }

    /**
     * Sets which sample entry every chunk in the header uses, starting with 1.
     */
    Mp4Track chunkEntries(IntUnaryOperator entries) {
        this.chunkEntries = entries;
        return this;
    }

    /**
     * @param bits Bits per entry of the list of sample sizes: 4, 8, 16, 32 (the usual one), or 0 for a single size without a list.
     */
    Mp4Track sizeBits(int bits) {
        this.sizeBits = bits;
        return this;
    }

    /**
     * Only for movie fragments: when the first sample gets decoded, in ticks of the track.
     */
    Mp4Track startingAt(long time) {
        this.startTime = time;
        return this;
    }

    /**
     * @param flags The ones of the track header, 1 means enabled.
     * @param language Three letters.
     */
    Mp4Track info(int flags, String language, String handlerName) {
        this.flags = flags;
        this.language = language;
        this.handlerName = handlerName;
        return this;
    }

    /**
     * Sets the size that the track header wants the video to get shown with.
     */
    Mp4Track shownSize(int width, int height) {
        this.shownWidth = width;
        this.shownHeight = height;
        return this;
    }

    /**
     * Sets where the track header wants the top left corner of the track.
     */
    Mp4Track shownAt(int x, int y) {
        this.x = x;
        this.y = y;
        return this;
    }

    /**
     * @param group Players only choose one of all tracks with the same number. 0 is no group.
     */
    Mp4Track alternateGroup(int group) {
        this.alternateGroup = group;
        return this;
    }

    /**
     * Adds boxes to the track itself, like an edit list.
     */
    Mp4Track trackBoxes(byte[]... boxes) {
        this.trackBoxes = join(this.trackBoxes, join(boxes));
        return this;
    }

    /**
     * Adds boxes to the media of the track.
     */
    Mp4Track mediaBoxes(byte[]... boxes) {
        this.mediaBoxes = join(this.mediaBoxes, join(boxes));
        return this;
    }

    int number() {
        return this.number;
    }

    int chunkCount() {
        return (this.samples.size() + this.samplesPerChunk - 1) / this.samplesPerChunk;
    }

    /**
     * The samples of a chunk, or nothing if there is no such chunk.
     */
    private List<Sample> chunk(int chunk) {
        int start = Math.min(this.samples.size(), chunk * this.samplesPerChunk);
        return this.samples.subList(start, Math.min(this.samples.size(), start + this.samplesPerChunk));
    }

    byte[] chunkData(int chunk) {
        return join(this.chunk(chunk).stream().map(Sample::data).toArray(byte[][]::new));
    }

    /**
     * Sets where the chunks in the header are.
     *
     * @param positions From the start of the media data on.
     */
    void setChunkPositions(List<Long> positions) {
        this.chunkPositions.clear();
        this.chunkPositions.addAll(positions);
    }

    /**
     * When a chunk starts, in ticks of the track.
     */
    long chunkTime(int chunk) {
        return this.startTime + this.samples.stream().limit((long) chunk * this.samplesPerChunk).mapToLong(Sample::duration).sum();
    }

    /**
     * The whole "trak" box.
     *
     * @param chunks How many chunks are in the header. All others have to be in movie fragments.
     * @param dataPosition Where the media data starts in the file.
     * @param large If the boxes with positions and times have the version for large values.
     */
    byte[] trackBox(int chunks, long dataPosition, boolean large) {
        List<Sample> samples = this.samples.subList(0, Math.min(this.samples.size(), chunks * this.samplesPerChunk));
        int duration = samples.stream().mapToInt(Sample::duration).sum();
        int languageCode = 0;
        for (char letter : this.language.toCharArray()) languageCode = (languageCode << 5) | (letter - 0x60);
        byte[] header = fullBox("tkhd", large ? 1 : 0, this.flags, large ? longs(0, 0) : ints(0, 0), ints(this.number, 0), large ? longs(0) : ints(0), new byte[8], shorts(0, this.alternateGroup, 0, 0), ints(0x10000, 0, 0, 0, 0x10000, 0, this.x << 16, this.y << 16, 0x40000000), ints(this.shownWidth << 16, this.shownHeight << 16));
        byte[] mediaHeader = fullBox("mdhd", large ? 1 : 0, 0, large ? longs(0, 0) : ints(0, 0), ints(this.timeScale), large ? longs(duration) : ints(duration), shorts(languageCode, 0));
        byte[] handler = fullBox("hdlr", 0, 0, ints(0), text(this.handler), new byte[12], text(this.handlerName), new byte[1]);
        byte[] descriptions = fullBox("stsd", 0, 0, ints(this.sampleEntries.length), join(this.sampleEntries));
        byte[] table = box("stbl", descriptions, runs("stts", 0, samples, Sample::duration), this.timeOffsets(samples), this.chunkSizes(chunks), this.sizes(samples), this.positions(dataPosition, large), keyFrames(samples));
        return box("trak", header, this.trackBoxes, box("mdia", mediaHeader, handler, this.mediaBoxes, box("minf", table)));
    }

    /**
     * A table that has one entry for all samples in a row with the same value.
     */
    private static byte[] runs(String type, int version, List<Sample> samples, ToIntFunction<Sample> value) {
        List<byte[]> entries = new ArrayList<>();
        int start = 0;
        for (int i = 1; i <= samples.size(); i++) {
            if (i < samples.size() && value.applyAsInt(samples.get(i)) == value.applyAsInt(samples.get(start))) continue;
            entries.add(ints(i - start, value.applyAsInt(samples.get(start))));
            start = i;
        }
        return fullBox(type, version, 0, ints(entries.size()), join(entries.toArray(byte[][]::new)));
    }

    private byte[] timeOffsets(List<Sample> samples) {
        return samples.stream().allMatch(sample -> sample.timeOffset() == 0) ? new byte[0] : runs("ctts", 1, samples, Sample::timeOffset);
    }

    private byte[] chunkSizes(int chunks) {
        byte[][] entries = new byte[Math.min(chunks, this.chunkCount())][];
        for (int i = 0; i < entries.length; i++) entries[i] = ints(i + 1, this.chunk(i).size(), this.chunkEntries.applyAsInt(i));
        return fullBox("stsc", 0, 0, ints(entries.length), join(entries));
    }

    private byte[] sizes(List<Sample> samples) {
        IntUnaryOperator size = i -> (i < samples.size()) ? samples.get(i).data().length : 0;
        if (this.sizeBits == 0) return fullBox("stsz", 0, 0, ints(size.applyAsInt(0), samples.size()));
        byte[] list = new byte[(samples.size() * this.sizeBits + 7) / 8];
        for (int i = 0; i < list.length; i++) {
            int sample = i * 8 / this.sizeBits;
            // The part of the entry that belongs to this byte
            list[i] = (byte) ((this.sizeBits == 4) ? (size.applyAsInt(sample) << 4) | size.applyAsInt(sample + 1) : size.applyAsInt(sample) >> (this.sizeBits - 8 - i * 8 % this.sizeBits));
        }
        return (this.sizeBits == 32) ? fullBox("stsz", 0, 0, ints(0, samples.size()), list) : fullBox("stz2", 0, 0, ints(this.sizeBits, samples.size()), list);
    }

    private byte[] positions(long dataPosition, boolean large) {
        byte[][] entries = this.chunkPositions.stream().map(position -> large ? longs(dataPosition + position) : ints((int) (dataPosition + position))).toArray(byte[][]::new);
        return fullBox(large ? "co64" : "stco", 0, 0, ints(entries.length), join(entries));
    }

    private static byte[] keyFrames(List<Sample> samples) {
        if (samples.stream().allMatch(Sample::keyFrame)) return new byte[0];
        List<byte[]> numbers = new ArrayList<>();
        for (int i = 0; i < samples.size(); i++) {
            if (samples.get(i).keyFrame()) numbers.add(ints(i + 1));
        }
        return fullBox("stss", 0, 0, ints(numbers.size()), join(numbers.toArray(byte[][]::new)));
    }

    /**
     * The "traf" box for a chunk.
     *
     * @param dataOffset Where the data of the chunk starts, relative to the start of the movie fragment. -1 if it follows the data of the track before.
     * @param old If it's like the ones of old files: without a time, and only the first track of a movie fragment tells where its data is.
     */
    byte[] fragment(int chunk, int dataOffset, boolean old) {
        List<Sample> samples = this.chunk(chunk);
        byte[] header = fullBox("tfhd", 0, old ? 0 : 0x020000, ints(this.number));
        byte[] time = old ? new byte[0] : fullBox("tfdt", 1, 0, longs(this.chunkTime(chunk)));
        byte[][] entries = samples.stream().map(sample -> ints(sample.duration(), sample.data().length, sample.keyFrame() ? 0x02000000 : 0x01010000, sample.timeOffset())).toArray(byte[][]::new);
        boolean hasOffset = dataOffset >= 0;
        return box("traf", header, time, fullBox("trun", 1, hasOffset ? 0xF01 : 0xF00, ints(samples.size()), hasOffset ? ints(dataOffset) : new byte[0], join(entries)));
    }

}
