package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.IntUnaryOperator;

/**
 * Builds small Matroska files for tests. Every method returns the bytes of one element, and files are elements inside of elements.
 */
public final class MatroskaWriter {

    static final int VIDEO = 1;
    static final int AUDIO = 2;
    static final int SUBTITLES = 17;

    private MatroskaWriter() {
    }

    /**
     * A complete video file without sound, which has one picture per packet.
     *
     * @param transferCharacteristics The transfer function of the colors, see {@link ColorInfo}.
     */
    public static byte[] videoFile(List<byte[]> packets, int frameMillis, IntPredicate keyFrames, int transferCharacteristics) {
        return videoFile(VideoCodec.AV1, packets, i -> i * frameMillis, frameMillis, keyFrames, transferCharacteristics);
    }

    /**
     * @param times The time of every packet in milliseconds.
     */
    public static byte[] videoFile(VideoCodec codec, List<byte[]> packets, IntUnaryOperator times, int frameMillis, IntPredicate keyFrames, int transferCharacteristics) {
        byte[] colors = element(ElementIds.VIDEO, element(ElementIds.COLOUR, number(ElementIds.TRANSFER_CHARACTERISTICS, transferCharacteristics)));
        List<byte[]> segment = new ArrayList<>();
        segment.add(element(ElementIds.TRACKS, track(VIDEO, 1, "V_" + codec.getDisplayName(), colors, number(ElementIds.DEFAULT_DURATION, frameMillis * 1_000_000L))));
        for (int i = 0; i < packets.size(); i++) {
            segment.add(cluster(times.applyAsInt(i), simpleBlock(VIDEO, 0, keyFrames.test(i), packets.get(i))));
        }
        return file(segment.toArray(byte[][]::new));
    }

    /**
     * A video with one large picture and one audio packet behind it, so a download has everything else long before the audio.
     */
    public static byte[] videoFileWithLateAudio(String audioCodecId, byte[] audioPacket) {
        return file(element(ElementIds.TRACKS, track(VIDEO, 1, "V_AV1"), track(AUDIO, 2, audioCodecId)), cluster(0, simpleBlock(VIDEO, 0, true, data(5000, 1)), simpleBlock(AUDIO, 0, true, audioPacket)));
    }

    /**
     * A video with one picture for every event and two subtitle tracks with the numbers 17 and 18. Both have the same events, but the ones of the second track end with a 2.
     *
     * @param codecId The codec of the subtitles.
     * @param eventMillis The time between two events, and how long each one is visible.
     * @param attachmentsAtEnd If the attachments come behind the video, where a download gets them last.
     * @param attachments See {@link #attachment(String, String, byte[])}.
     */
    public static byte[] subtitledVideoFile(String codecId, byte[] codecPrivate, List<byte[]> events, int eventMillis, boolean attachmentsAtEnd, byte[]... attachments) {
        byte[] tracks = element(ElementIds.TRACKS, track(VIDEO, 1, "V_VP8"), track(SUBTITLES, SUBTITLES, codecId, element(ElementIds.CODEC_PRIVATE, codecPrivate)), track(SUBTITLES + 1, SUBTITLES, codecId, element(ElementIds.CODEC_PRIVATE, codecPrivate)));
        List<byte[]> clusters = new ArrayList<>();
        for (int i = 0; i < events.size(); i++) {
            byte[] event = events.get(i);
            clusters.add(cluster((long) i * eventMillis, simpleBlock(VIDEO, 0, true, data(100, i)), blockGroup(SUBTITLES, 0, eventMillis, event), blockGroup(SUBTITLES + 1, 0, eventMillis, join(event, new byte[]{'2'}))));
        }
        byte[] video = join(clusters.toArray(byte[][]::new));
        byte[] files = element(ElementIds.ATTACHMENTS, attachments);
        if (!attachmentsAtEnd) return file(tracks, files, video);
        int seekHeadSize = seekHead(ElementIds.ATTACHMENTS, 0L).length;
        return file(seekHead(ElementIds.ATTACHMENTS, seekHeadSize + tracks.length + video.length), tracks, video, files);
    }

    /**
     * A file inside of the video file.
     */
    public static byte[] attachment(String name, String mimeType, byte[] data) {
        return element(ElementIds.ATTACHED_FILE, element(ElementIds.FILE_NAME, name.getBytes(StandardCharsets.UTF_8)), text(ElementIds.FILE_MEDIA_TYPE, mimeType), element(ElementIds.FILE_DATA, data));
    }

    static byte[] file(byte[]... segment) {
        return join(header("webm"), element(ElementIds.SEGMENT, segment));
    }

    static byte[] element(int id, byte[]... children) {
        byte[] data = join(children);
        return join(id(id), size(data.length), data);
    }

    /**
     * Only the ID and the size, always with 8 bytes for the size.
     */
    static byte[] elementHead(int id, long size) {
        return join(id(id), ByteBuffer.allocate(8).putLong(size | 1L << 56).array());
    }

    static byte[] unknownSizeElement(int id, byte[]... children) {
        return join(id(id), new byte[]{0x01, -1, -1, -1, -1, -1, -1, -1}, join(children));
    }

    static byte[] number(int id, long value) {
        int length = Math.max(1, (71 - Long.numberOfLeadingZeros(value)) / 8);
        byte[] data = new byte[length];
        for (int i = 0; i < length; i++) {
            data[i] = (byte) (value >>> (8 * (length - 1 - i)));
        }
        return element(id, data);
    }

    static byte[] decimal(int id, double value) {
        return element(id, ByteBuffer.allocate(8).putDouble(value).array());
    }

    static byte[] text(int id, String value) {
        return element(id, value.getBytes(StandardCharsets.US_ASCII));
    }

    static byte[] header(String docType) {
        return element(ElementIds.EBML, text(ElementIds.DOC_TYPE, docType));
    }

    static byte[] info(double durationTicks) {
        return element(ElementIds.INFO, number(ElementIds.TIMESTAMP_SCALE, 1_000_000), (durationTicks > 0) ? decimal(ElementIds.DURATION, durationTicks) : new byte[0]);
    }

    static byte[] track(int number, int type, String codecId, byte[]... more) {
        return element(ElementIds.TRACK_ENTRY, number(ElementIds.TRACK_NUMBER, number), number(0x73C5, number), number(ElementIds.TRACK_TYPE, type), text(ElementIds.CODEC_ID, codecId), join(more));
    }

    /**
     * AV1 video as track 1 and Vorbis audio as track 2.
     */
    static byte[] tracks() {
        return element(ElementIds.TRACKS,
                track(VIDEO, 1, "V_AV1", element(ElementIds.VIDEO, number(ElementIds.PIXEL_WIDTH, 64), number(ElementIds.PIXEL_HEIGHT, 36))),
                track(AUDIO, 2, "A_VORBIS", element(ElementIds.CODEC_PRIVATE, new byte[]{1, 2, 3}), element(ElementIds.AUDIO, decimal(ElementIds.SAMPLING_FREQUENCY, 48000), number(ElementIds.CHANNELS, 2))));
    }

    static byte[] cluster(long time, byte[]... blocks) {
        return element(ElementIds.CLUSTER, number(ElementIds.TIMESTAMP, time), join(blocks));
    }

    /**
     * The payload of a SimpleBlock or Block element.
     */
    static byte[] block(int track, int time, int flags, byte[] data) {
        return join(new byte[]{(byte) (0x80 | track), (byte) (time >> 8), (byte) time, (byte) flags}, data);
    }

    static byte[] simpleBlock(int track, int time, boolean keyFrame, byte[] data) {
        return element(ElementIds.SIMPLE_BLOCK, block(track, time, keyFrame ? 0x80 : 0, data));
    }

    /**
     * A block with a duration, like the ones of subtitles.
     */
    static byte[] blockGroup(int track, int time, int duration, byte[] data) {
        return element(ElementIds.BLOCK_GROUP, element(ElementIds.BLOCK, block(track, time, 0, data)), number(ElementIds.BLOCK_DURATION, duration));
    }

    /**
     * Several frames in one block with Xiph lacing.
     */
    static byte[] lacedBlock(int track, int time, List<byte[]> frames) {
        ByteArrayOutputStream sizes = new ByteArrayOutputStream();
        sizes.write(frames.size() - 1);
        for (byte[] frame : frames.subList(0, frames.size() - 1)) {
            for (int i = 0; i < frame.length / 255; i++) sizes.write(255);
            sizes.write(frame.length % 255);
        }
        return element(ElementIds.SIMPLE_BLOCK, block(track, time, 0x82, join(sizes.toByteArray(), join(frames.toArray(byte[][]::new)))));
    }

    /**
     * A track setting that says that all frames went through a compression. Zlib has no settings.
     */
    static byte[] compression(int algorithm, int scope, byte[] settings) {
        byte[] compression = element(ElementIds.CONTENT_COMPRESSION, number(ElementIds.CONTENT_COMPRESSION_ALGORITHM, algorithm), (settings.length > 0) ? element(ElementIds.CONTENT_COMPRESSION_SETTINGS, settings) : settings);
        return element(ElementIds.CONTENT_ENCODINGS, element(ElementIds.CONTENT_ENCODING, number(ElementIds.CONTENT_ENCODING_SCOPE, scope), compression));
    }

    /**
     * A cue that also tells where the block is and how long it's visible.
     *
     * @param relativePosition Relative to the start of the data of the cluster.
     */
    static byte[] blockCue(long time, int track, long segmentPosition, long relativePosition, long duration) {
        return element(ElementIds.CUE_POINT, number(ElementIds.CUE_TIME, time), element(ElementIds.CUE_TRACK_POSITIONS, number(ElementIds.CUE_TRACK, track), position(ElementIds.CUE_CLUSTER_POSITION, segmentPosition),
                position(ElementIds.CUE_RELATIVE_POSITION, relativePosition), (duration > 0) ? number(ElementIds.CUE_DURATION, duration) : new byte[0]));
    }

    static byte[] cue(long time, int track, long segmentPosition) {
        return element(ElementIds.CUE_POINT, number(ElementIds.CUE_TIME, time), element(ElementIds.CUE_TRACK_POSITIONS, number(ElementIds.CUE_TRACK, track), position(ElementIds.CUE_CLUSTER_POSITION, segmentPosition)));
    }

    static byte[] seekHead(int id, long segmentPosition) {
        return element(ElementIds.SEEK_HEAD, element(ElementIds.SEEK, element(ElementIds.SEEK_ID, id(id)), position(ElementIds.SEEK_POSITION, segmentPosition)));
    }

    /**
     * Always has the same size, so the positions of other elements don't depend on the value.
     */
    private static byte[] position(int id, long segmentPosition) {
        return element(id, ByteBuffer.allocate(8).putLong(segmentPosition).array());
    }

    /**
     * Bytes that are different for every seed.
     */
    static byte[] data(int size, int seed) {
        return fill(size, i -> i * 31 + seed * 7 + (seed >> 8));
    }

    private static byte[] fill(int size, IntUnaryOperator values) {
        byte[] data = new byte[size];
        for (int i = 0; i < size; i++) {
            data[i] = (byte) values.applyAsInt(i);
        }
        return data;
    }

    static byte[] join(byte[]... parts) {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            result.writeBytes(part);
        }
        return result.toByteArray();
    }

    private static byte[] id(int id) {
        int length = (39 - Integer.numberOfLeadingZeros(id)) / 8;
        return fill(length, i -> id >>> (8 * (length - 1 - i)));
    }

    private static byte[] size(int size) {
        return (size < 127) ? new byte[]{(byte) (0x80 | size)} : ByteBuffer.allocate(5).put((byte) 0x08).putInt(size).array();
    }

}
