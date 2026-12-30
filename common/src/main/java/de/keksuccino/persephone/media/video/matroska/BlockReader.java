package de.keksuccino.persephone.media.video.matroska;

import de.keksuccino.persephone.media.video.VideoCodec;
import de.keksuccino.persephone.media.video.container.TrackType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.Arrays;

/**
 * Goes through the blocks of some tracks, one after the other in the order of the file, without reading their data. The hierarchy of the elements doesn't matter
 * for that: a cluster just sets the time for all blocks behind it. So clusters with an unknown size need no special care. After broken data it goes on at the next
 * cluster.<br>
 * When a read fails, {@link #next()} can get called again and tries the same block again.
 */
final class BlockReader {

    /** Enough for everything that normally is between the data of two blocks, like the start of a new cluster. */
    static final int MAX_HEADERS_SIZE = 256;
    private static final int MAX_BLOCK_HEADER_SIZE = 11;
    private static final int LACING_MASK = 0x06;
    private static final int KEY_FRAME_FLAG = 0x80;
    private static final int MAX_UNKNOWN_ELEMENTS = 4;
    /** The number of the additional data that the codec defines. All other ones are explained by the track. */
    private static final int CODEC_ADDITION = 1;

    private final EbmlReader reader;
    private final ClusterFinder clusters;
    private final TrackEntry[] tracks;
    /** NULL if there is no video, or if it has no hidden packets. */
    @Nullable
    private final VideoCodec hidingCodec;
    private final byte[] header = new byte[MAX_BLOCK_HEADER_SIZE];

    /** Position of the next element. */
    private long position;
    /** End of the current cluster, or {@link Long#MAX_VALUE} if it's unknown or already behind us. */
    private long clusterEnd = Long.MAX_VALUE;
    private long clusterPosition;
    private long clusterDataPosition;
    private long clusterTime;

    // The current block
    private long blockPosition;
    private TrackEntry track;
    private long time;
    private long duration;
    private long discardPaddingNanos;
    private boolean keyFrame;
    /** The element with all additional data. Both are 0 if there is none. */
    private long additionsPosition;
    private long additionsEnd;
    private int lacing;
    private long dataPosition;
    private int dataSize;

    /**
     * @param tracks The tracks to read. The blocks of all others get skipped.
     */
    BlockReader(@NotNull EbmlReader reader, @NotNull ClusterFinder clusters, @NotNull TrackEntry @NotNull ... tracks) {
        this.reader = reader;
        this.clusters = clusters;
        this.tracks = tracks;
        VideoCodec hidingCodec = null;
        for (TrackEntry track : tracks) {
            VideoCodec codec = track.getVideoCodec();
            if (codec != null && codec.hasHiddenPackets()) hidingCodec = codec;
        }
        this.hidingCodec = hidingCodec;
    }

    void moveTo(long clusterPosition) {
        this.position = clusterPosition;
        this.clusterEnd = Long.MAX_VALUE;
    }

    /**
     * Moves to a block whose place inside of its cluster is known, so {@link #next()} returns it.
     *
     * @param relativePosition Relative to the start of the data of the cluster.
     * @return FALSE if there is no cluster.
     */
    boolean moveToBlock(long clusterPosition, long relativePosition) throws IOException {
        // Several blocks in a row are often in the same cluster
        if (this.clusterPosition != clusterPosition || this.clusterDataPosition == 0) {
            if (!this.reader.readElement(clusterPosition, this.reader.getEnd()) || this.reader.getId() != ElementIds.CLUSTER || !this.enterCluster(clusterPosition)) return false;
        }
        this.position = this.clusterDataPosition + relativePosition;
        this.clusterEnd = Long.MAX_VALUE;
        return this.position > 0;
    }

    /**
     * Moves on to the next block of the tracks.
     *
     * @return FALSE at the end of the video.
     */
    boolean next() throws IOException {
        while (true) {
            long position = this.position;
            long end = this.reader.getEnd();
            if (position >= end) return false;
            if (position >= this.clusterEnd) this.clusterEnd = Long.MAX_VALUE;
            end = Math.min(end, this.clusterEnd);
            if (!this.reader.readElement(position, end)) {
                if (!this.skipBrokenData(position)) return false;
                continue;
            }
            int id = this.reader.getId();
            if (id == ElementIds.CLUSTER) {
                if (!this.enterCluster(position) && !this.skipBrokenData(position)) return false;
                continue;
            }
            // Another file is stored behind this one
            if (id == ElementIds.EBML || id == ElementIds.SEGMENT) return false;
            long size = this.reader.getDataSize();
            long data = this.reader.getDataPosition();
            long next = data + size;
            if (size == EbmlReader.UNKNOWN_SIZE || next > end || (!ElementIds.isKnown(id) && !this.leadsToKnownElement(next, end))) {
                if (!this.skipBrokenData(position)) return false;
                continue;
            }
            boolean found = (id == ElementIds.SIMPLE_BLOCK) ? this.readSimpleBlock(data, size) : (id == ElementIds.BLOCK_GROUP && this.readBlockGroup(data, next));
            this.position = next;
            if (found) {
                this.blockPosition = position;
                return true;
            }
        }
    }

    private boolean enterCluster(long position) throws IOException {
        long data = this.reader.getDataPosition();
        long end = (this.reader.getDataSize() == EbmlReader.UNKNOWN_SIZE) ? Long.MAX_VALUE : this.reader.getDataEnd();
        long time = this.clusters.readTime(position);
        if (time == ClusterFinder.NOT_FOUND) return false;
        this.clusterPosition = position;
        this.clusterDataPosition = data;
        this.clusterTime = time;
        this.clusterEnd = end;
        this.position = data;
        return true;
    }

    /**
     * Goes to the next cluster behind the position. Without one, the video ends here.
     */
    private boolean skipBrokenData(long position) throws IOException {
        long cluster = this.clusters.findFirst(position + 1, Long.MAX_VALUE);
        this.moveTo((cluster == ClusterFinder.NOT_FOUND) ? Long.MAX_VALUE : cluster);
        return cluster != ClusterFinder.NOT_FOUND;
    }

    /**
     * Broken data often looks like an unknown element. Skipping it like one could skip a large part of the video, so there has to be something known behind it.
     */
    private boolean leadsToKnownElement(long position, long end) throws IOException {
        for (int i = 0; i < MAX_UNKNOWN_ELEMENTS; i++) {
            if (position == end) return true;
            if (!this.reader.readElement(position, end)) return false;
            if (ElementIds.isKnown(this.reader.getId())) return true;
            if (this.reader.getDataSize() == EbmlReader.UNKNOWN_SIZE || this.reader.getDataEnd() > end) return false;
            position = this.reader.getDataEnd();
        }
        return false;
    }

    private boolean readSimpleBlock(long data, long size) throws IOException {
        if (!this.readBlockHeader(data, size)) return false;
        this.keyFrame = (this.header[EbmlReader.vintLength(this.header[0]) + 2] & KEY_FRAME_FLAG) != 0;
        this.duration = 0;
        this.discardPaddingNanos = 0;
        this.additionsPosition = 0;
        this.additionsEnd = 0;
        return true;
    }

    /**
     * Groups that aren't complete get left out, because nobody knows if their block is a key frame. The block nearly always comes first, so groups of other tracks end right after it.
     */
    private boolean readBlockGroup(long position, long end) throws IOException {
        boolean found = false;
        boolean keyFrame = true;
        long duration = 0;
        long discardPaddingNanos = 0;
        long additionsPosition = 0;
        long additionsEnd = 0;
        long child = position;
        while (this.reader.readChild(child, end)) {
            child = this.reader.getDataEnd();
            switch (this.reader.getId()) {
                case ElementIds.BLOCK -> {
                    found = this.readBlockHeader(this.reader.getDataPosition(), this.reader.getDataSize());
                    if (!found) return false;
                }
                case ElementIds.BLOCK_DURATION -> duration = this.reader.readUnsigned(0, 0, Integer.MAX_VALUE);
                case ElementIds.REFERENCE_BLOCK -> keyFrame = false;
                case ElementIds.DISCARD_PADDING -> discardPaddingNanos = this.reader.readSigned();
                case ElementIds.BLOCK_ADDITIONS -> {
                    additionsPosition = this.reader.getDataPosition();
                    additionsEnd = child;
                }
                default -> {}
            }
        }
        this.keyFrame = keyFrame;
        this.duration = duration;
        this.discardPaddingNanos = discardPaddingNanos;
        this.additionsPosition = additionsPosition;
        this.additionsEnd = additionsEnd;
        return found && child == end;
    }

    /**
     * Reads the start of a block (RFC 9559, section 10): the track number, the time relative to the cluster and the flags.
     *
     * @return FALSE if the block is broken or belongs to another track.
     */
    private boolean readBlockHeader(long data, long size) throws IOException {
        int length = this.reader.read(data, this.header, 0, (int) Math.min(MAX_BLOCK_HEADER_SIZE, size));
        if (length == 0) return false;
        int numberLength = EbmlReader.vintLength(this.header[0]);
        int headerSize = numberLength + 3;
        if (headerSize > length || size - headerSize > ContentEncoding.MAX_FRAME_SIZE) return false;
        TrackEntry track = this.findTrack(EbmlReader.readVint(this.header, 0, numberLength));
        if (track == null) return false;
        this.track = track;
        this.time = this.clusterTime + (short) (((this.header[numberLength] & 0xFF) << 8) | (this.header[numberLength + 1] & 0xFF));
        this.lacing = this.header[numberLength + 2] & LACING_MASK;
        this.dataPosition = data + headerSize;
        this.dataSize = (int) size - headerSize;
        return true;
    }

    @Nullable
    private TrackEntry findTrack(long number) {
        for (TrackEntry track : this.tracks) {
            if (track.getNumber() == number) return track;
        }
        return null;
    }

    /**
     * Reads the data of the current block. Returns NULL if the video ends in the middle of it.
     */
    byte @Nullable [] readData() throws IOException {
        return this.reader.readBytes(this.dataPosition, this.dataSize);
    }

    /**
     * Reads the additional data of the current block that belongs to its codec (RFC 9559, section 5.1.3.5.2). Returns NULL if there is none.
     */
    byte @Nullable [] readAddition() throws IOException {
        long position = this.additionsPosition;
        while (this.reader.readChild(position, this.additionsEnd)) {
            position = this.reader.getDataEnd();
            if (this.reader.getId() != ElementIds.BLOCK_MORE) continue;
            long id = CODEC_ADDITION;
            long dataPosition = 0;
            long dataSize = -1;
            long child = this.reader.getDataPosition();
            while (this.reader.readChild(child, position)) {
                child = this.reader.getDataEnd();
                if (this.reader.getId() == ElementIds.BLOCK_ADD_ID) id = this.reader.readUnsigned(CODEC_ADDITION, 0, Long.MAX_VALUE);
                if (this.reader.getId() != ElementIds.BLOCK_ADDITIONAL) continue;
                dataPosition = this.reader.getDataPosition();
                dataSize = this.reader.getDataSize();
            }
            if (id == CODEC_ADDITION && dataSize >= 0 && dataSize <= ContentEncoding.MAX_FRAME_SIZE) return this.reader.readBytes(dataPosition, (int) dataSize);
        }
        return null;
    }

    /**
     * If the current block is a video packet that doesn't show a picture, see {@link VideoCodec#isHidden(byte, byte)}, or one whose end is missing.
     */
    boolean isHidden() throws IOException {
        if ((this.hidingCodec == null) || !this.isVideo() || (this.lacing != FrameLacing.NONE) || (this.dataSize == 0)) return false;
        if (this.track.getEncoding().changesFrames()) return this.isEncodedFrameHidden();
        // In this order, because the first byte is normally in the buffer of the source already, and the last one brings the next block into it
        this.reader.read(this.dataPosition, this.header, 0, 1);
        if (this.reader.read(this.dataPosition + this.dataSize - 1, this.header, 1, 1) < 1) return true;
        return this.hidingCodec.isHidden(this.header[0], this.header[1]);
    }

    private boolean isEncodedFrameHidden() throws IOException {
        byte[] frame = this.readOnlyFrame();
        return (frame == null) || (frame.length == 0) || this.hidingCodec.isHidden(frame[0], frame[frame.length - 1]);
    }

    /**
     * Reads the frame of the current block like it was before the program that made the file compressed it. Returns NULL if it's broken or if the block has several frames.
     */
    byte @Nullable [] readOnlyFrame() throws IOException {
        return (this.lacing == FrameLacing.NONE) ? this.readFirstFrame() : null;
    }

    /**
     * Like {@link #readOnlyFrame()}, but if the block has several frames, this returns the first one.
     */
    byte @Nullable [] readFirstFrame() throws IOException {
        byte[] data = this.readData();
        int[] offsets = (data != null) ? FrameLacing.split(data, this.lacing) : null;
        if (offsets == null) return null;
        ContentEncoding encoding = this.track.getEncoding();
        if (encoding.changesFrames()) return encoding.decode(data, offsets[0], offsets[1] - offsets[0]);
        return (this.lacing == FrameLacing.NONE) ? data : Arrays.copyOfRange(data, offsets[0], offsets[1]);
    }

    @NotNull
    TrackEntry getTrack() {
        return this.track;
    }

    @NotNull
    TrackType getTrackType() {
        return this.track.getInfo().type();
    }

    boolean isVideo() {
        return this.getTrackType() == TrackType.VIDEO;
    }

    /**
     * Position of the element that contains the current block.
     */
    long getBlockPosition() {
        return this.blockPosition;
    }

    /**
     * Position of the cluster that contains the current block.
     */
    long getClusterPosition() {
        return this.clusterPosition;
    }

    /**
     * Size of the data of the current block in bytes.
     */
    int getDataSize() {
        return this.dataSize;
    }

    /**
     * Where the data of the current block ends in the file.
     */
    long getDataEnd() {
        return this.dataPosition + this.dataSize;
    }

    /**
     * Timestamp of the current block, in ticks of the segment.
     */
    long getTime() {
        return this.time;
    }

    /**
     * Duration of the current block in ticks of the segment, or 0 if the block doesn't have it.
     */
    long getDuration() {
        return this.duration;
    }

    long getDiscardPaddingNanos() {
        return this.discardPaddingNanos;
    }

    boolean isKeyFrame() {
        return this.keyFrame;
    }

    /**
     * How several frames are stored in the current block, see {@link FrameLacing}.
     */
    int getLacing() {
        return this.lacing;
    }

}
