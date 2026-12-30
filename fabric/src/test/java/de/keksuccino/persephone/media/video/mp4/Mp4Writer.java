package de.keksuccino.persephone.media.video.mp4;

import de.keksuccino.persephone.media.video.VideoCodec;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;

/**
 * Builds small MP4 files for tests. Every method returns the bytes of one box or of a part of it, and files are boxes inside of boxes. The samples come from {@link Mp4Track}.
 */
public final class Mp4Writer {

    /** Ticks per second of the movie, which edit lists use. The tracks for {@link #VIDEO} have the same. */
    static final int TIME_SCALE = 1000;
    static final int VIDEO = 1;
    static final int AUDIO = 2;
    static final int WIDTH = 64;
    static final int HEIGHT = 36;
    static final int OPUS_RATE = 48000;

    static final byte[] NOTHING = new byte[0];

    /**
     * The ways a file can store its samples. All of them give the same packets in the same order.
     */
    enum Layout {

        HEADER_FIRST,
        HEADER_LAST,
        /** With 64-bit sizes, positions and times. */
        LARGE,
        /** The media data goes on up to the end of the file. */
        UNKNOWN_SIZE,
        FRAGMENTS,
        /** With a list of all fragments at the start. */
        FRAGMENTS_WITH_SEGMENT_INDEX,
        /** With a list of all key frames at the end. */
        FRAGMENTS_WITH_KEY_FRAME_INDEX,
        /** Without times, and only the first track of a fragment tells where its data is. */
        OLD_FRAGMENTS,
        /** The first half of the samples is in the header. */
        HEADER_AND_FRAGMENTS;

        boolean isFragmented() {
            return this.compareTo(FRAGMENTS) >= 0;
        }

    }

    private Mp4Writer() {
    }

    /**
     * A complete video file without sound, which has one picture per packet.
     *
     * @param times The time of every packet in milliseconds. The first one has to be 0.
     * @param frameMillis Duration of the last packet.
     */
    public static byte[] videoFile(VideoCodec codec, List<byte[]> packets, IntUnaryOperator times, int frameMillis, IntPredicate keyFrames) {
        return file(Layout.HEADER_FIRST, videoTrack(codec, packets, times, frameMillis, keyFrames));
    }

    /**
     * Like {@link #videoFile}, but with an edit list that only plays a part of the video. All packets are still in the file.
     *
     * @param startMillis The time of the packets that the video starts at.
     */
    public static byte[] cutVideoFile(VideoCodec codec, List<byte[]> packets, IntUnaryOperator times, int frameMillis, IntPredicate keyFrames, int startMillis, int durationMillis) {
        return file(Layout.HEADER_FIRST, videoTrack(codec, packets, times, frameMillis, keyFrames).trackBoxes(edits(durationMillis, startMillis)));
    }

    private static Mp4Track videoTrack(VideoCodec codec, List<byte[]> packets, IntUnaryOperator times, int frameMillis, IntPredicate keyFrames) {
        String type = switch (codec) {
            case AV1 -> "av01";
            case VP9 -> "vp09";
            case VP8 -> "vp08";
        };
        Mp4Track track = new Mp4Track(VIDEO, "vide", TIME_SCALE, videoEntry(type));
        for (int i = 0; i < packets.size(); i++) {
            int duration = (i < packets.size() - 1) ? times.applyAsInt(i + 1) - times.applyAsInt(i) : frameMillis;
            track.add(packets.get(i), duration, 0, keyFrames.test(i));
        }
        return track;
    }

    /**
     * A file whose chunks take turns: first the first one of every track, then the second one of every track, and so on.
     */
    static byte[] file(Layout layout, Mp4Track... tracks) {
        return file(layout, NOTHING, tracks);
    }

    /**
     * @param movieBoxes Boxes to add to the movie itself, behind its tracks.
     */
    static byte[] file(Layout layout, byte[] movieBoxes, Mp4Track... tracks) {
        int chunks = Arrays.stream(tracks).mapToInt(Mp4Track::chunkCount).max().orElse(0);
        int headerChunks = !layout.isFragmented() ? chunks : (layout == Layout.HEADER_AND_FRAGMENTS) ? chunks / 2 : 0;
        byte[] media = media(headerChunks, tracks);
        int mediaStart = fileType().length;
        return switch (layout) {
            case HEADER_LAST -> join(fileType(), box("mdat", media), movie(headerChunks, mediaStart + 8, false, movieBoxes, tracks));
            case LARGE -> join(fileType(), ints(1), text("mdat"), longs(media.length + 16), media, movie(headerChunks, mediaStart + 16, true, movieBoxes, tracks));
            case UNKNOWN_SIZE -> {
                mediaStart += movie(headerChunks, 0, false, movieBoxes, tracks).length;
                yield join(fileType(), movie(headerChunks, mediaStart + 8, false, movieBoxes, tracks), ints(0), text("mdat"), media);
            }
            default -> {
                byte[] defaults = join(movieBoxes, layout.isFragmented() ? fragmentDefaults(tracks) : NOTHING);
                mediaStart += movie(headerChunks, 0, false, defaults, tracks).length;
                byte[] start = join(fileType(), movie(headerChunks, mediaStart + 8, false, defaults, tracks), (media.length > 0) ? box("mdat", media) : NOTHING);
                yield layout.isFragmented() ? join(start, fragments(layout, start.length, headerChunks, chunks, tracks)) : start;
            }
        };
    }

    /**
     * The start of a file whose samples are all in movie fragments.
     */
    static byte[] fragmentedStart(Mp4Track... tracks) {
        return join(fileType(), movie(0, 0, false, fragmentDefaults(tracks), tracks));
    }

    private static byte[] fragmentDefaults(Mp4Track... tracks) {
        return box("mvex", join(Arrays.stream(tracks).map(track -> fullBox("trex", 0, 0, ints(track.number(), 1, 0, 0, 0))).toArray(byte[][]::new)));
    }

    /**
     * Joins the chunks that belong to the header and tells the tracks where they are.
     */
    private static byte[] media(int chunks, Mp4Track... tracks) {
        ByteArrayOutputStream media = new ByteArrayOutputStream();
        List<List<Long>> positions = Arrays.stream(tracks).map(track -> (List<Long>) new ArrayList<Long>()).toList();
        for (int chunk = 0; chunk < chunks; chunk++) {
            for (int i = 0; i < tracks.length; i++) {
                if (chunk >= tracks[i].chunkCount()) continue;
                positions.get(i).add((long) media.size());
                media.writeBytes(tracks[i].chunkData(chunk));
            }
        }
        for (int i = 0; i < tracks.length; i++) tracks[i].setChunkPositions(positions.get(i));
        return media.toByteArray();
    }

    /**
     * All movie fragments and their index. The time scale of the first track has to be the one of the movie.
     */
    private static byte[] fragments(Layout layout, int position, int firstChunk, int chunks, Mp4Track... tracks) {
        List<byte[]> fragments = new ArrayList<>();
        List<byte[]> segments = new ArrayList<>();
        List<byte[]> keyFrames = new ArrayList<>();
        for (int chunk = firstChunk; chunk < chunks; chunk++) {
            byte[] fragment = fragment(chunk, layout == Layout.OLD_FRAGMENTS, tracks);
            segments.add(ints(fragment.length, (int) (tracks[0].chunkTime(chunk + 1) - tracks[0].chunkTime(chunk)), 0));
            keyFrames.add(join(ints((int) tracks[0].chunkTime(chunk), position), new byte[]{1, 1, 1}));
            position += fragment.length;
            fragments.add(fragment);
        }
        byte[] data = join(fragments.toArray(byte[][]::new));
        return switch (layout) {
            case FRAGMENTS_WITH_SEGMENT_INDEX -> join(fullBox("sidx", 0, 0, ints(tracks[0].number(), TIME_SCALE, 0, 0), shorts(0, segments.size()), join(segments.toArray(byte[][]::new))), data);
            case FRAGMENTS_WITH_KEY_FRAME_INDEX -> {
                byte[] table = fullBox("tfra", 0, 0, ints(tracks[0].number(), 0, keyFrames.size()), join(keyFrames.toArray(byte[][]::new)));
                yield join(data, box("mfra", table, fullBox("mfro", 0, 0, ints(table.length + 24))));
            }
            default -> data;
        };
    }

    /**
     * A movie fragment with one chunk of every track, and its media data.
     *
     * @param old See {@link Mp4Track#fragment}.
     */
    static byte[] fragment(int chunk, boolean old, Mp4Track... tracks) {
        byte[] header = NOTHING;
        // The first round only finds out how large the box is
        for (int round = 0; round < 2; round++) {
            int dataOffset = header.length + 8;
            ByteArrayOutputStream boxes = new ByteArrayOutputStream();
            boxes.writeBytes(fullBox("mfhd", 0, 0, ints(chunk + 1)));
            boolean first = true;
            for (Mp4Track track : tracks) {
                if (chunk < track.chunkCount()) {
                    boxes.writeBytes(track.fragment(chunk, (old && !first) ? -1 : dataOffset, old));
                    first = false;
                }
                dataOffset += track.chunkData(chunk).length;
            }
            header = box("moof", boxes.toByteArray());
        }
        return join(header, box("mdat", Arrays.stream(tracks).map(track -> track.chunkData(chunk)).toArray(byte[][]::new)));
    }

    static byte[] fileType() {
        return box("ftyp", text("isom"), ints(0), text("isom"));
    }

    private static byte[] movie(int chunks, long mediaStart, boolean large, byte[] defaults, Mp4Track... tracks) {
        return box("moov", movieHeader(), join(Arrays.stream(tracks).map(track -> track.trackBox(chunks, mediaStart, large)).toArray(byte[][]::new)), defaults);
    }

    static byte[] movieHeader() {
        return fullBox("mvhd", 0, 0, ints(0, 0, TIME_SCALE, 0), new byte[80]);
    }

    /**
     * An edit list.
     *
     * @param edits Two numbers for every edit: its duration in milliseconds, and where it starts in the track, in ticks of the track. -1 means that nothing gets played.
     */
    static byte[] edits(int... edits) {
        byte[][] entries = new byte[edits.length / 2][];
        for (int i = 0; i < entries.length; i++) entries[i] = ints(edits[i * 2], edits[i * 2 + 1], 0x10000);
        return box("edts", fullBox("elst", 0, 0, ints(entries.length), join(entries)));
    }

    /**
     * @param boxes The setup data of the codec and other settings.
     */
    static byte[] videoEntry(String type, byte[]... boxes) {
        return box(type, new byte[6], shorts(1), new byte[16], shorts(WIDTH, HEIGHT), ints(0x480000, 0x480000, 0), shorts(1), new byte[32], shorts(24, 0xFFFF), join(boxes));
    }

    static byte[] audioEntry(String type, int channels, int sampleRate, byte[]... boxes) {
        return box(type, new byte[6], shorts(1), new byte[8], shorts(channels, 16, 0, 0), ints(sampleRate << 16), join(boxes));
    }

    /**
     * @param preSkip How many samples of the start aren't real.
     */
    static byte[] opusEntry(int channels, int preSkip) {
        return audioEntry("Opus", channels, OPUS_RATE, box("dOps", new byte[]{0, (byte) channels}, shorts(preSkip), ints(OPUS_RATE), shorts(0), new byte[1]));
    }

    /**
     * The "esds" box for codecs without a sample entry of their own.
     */
    static byte[] elementaryStream(int objectType, byte[] setupData) {
        byte[] config = descriptor(4, new byte[]{(byte) objectType, 0x15}, new byte[11], (setupData.length > 0) ? descriptor(5, setupData) : NOTHING);
        return fullBox("esds", 0, 0, descriptor(3, new byte[3], config, descriptor(6, new byte[]{2})));
    }

    private static byte[] descriptor(int tag, byte[]... content) {
        byte[] data = join(content);
        // Many programs always use four bytes for the size
        return join(new byte[]{(byte) tag, (byte) (0x80 | (data.length >> 21)), (byte) (0x80 | (data.length >> 14)), (byte) (0x80 | (data.length >> 7)), (byte) (data.length & 0x7F)}, data);
    }

    static byte[] box(String type, byte[]... children) {
        byte[] data = join(children);
        return join(ints(data.length + 8), text(type), data);
    }

    /**
     * A box that starts with a version and flags.
     */
    static byte[] fullBox(String type, int version, int flags, byte[]... children) {
        return box(type, ints((version << 24) | flags), join(children));
    }

    static byte[] shorts(int... values) {
        ByteBuffer buffer = ByteBuffer.allocate(values.length * 2);
        for (int value : values) buffer.putShort((short) value);
        return buffer.array();
    }

    static byte[] ints(int... values) {
        ByteBuffer buffer = ByteBuffer.allocate(values.length * 4);
        for (int value : values) buffer.putInt(value);
        return buffer.array();
    }

    static byte[] longs(long... values) {
        ByteBuffer buffer = ByteBuffer.allocate(values.length * 8);
        for (long value : values) buffer.putLong(value);
        return buffer.array();
    }

    static byte[] text(String text) {
        return text.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Bytes that are different for every seed. AV1 packets can't start like this, so only the file tells which ones are key frames.
     */
    static byte[] data(int size, int seed) {
        byte[] data = new byte[size];
        for (int i = 1; i < size; i++) data[i] = (byte) (i * 31 + seed * 7 + (seed >> 8));
        data[0] = (byte) 0x80;
        return data;
    }

    /**
     * Like {@link #data}, but the first byte says that it's an Opus packet with 20 ms of stereo sound.
     */
    static byte[] opusPacket(int size, int seed) {
        byte[] data = data(size, seed);
        data[0] = (byte) 0xFC;
        return data;
    }

    static byte[] join(byte[]... parts) {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        for (byte[] part : parts) result.writeBytes(part);
        return result.toByteArray();
    }

}
