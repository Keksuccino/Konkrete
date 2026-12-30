package de.keksuccino.persephone.media.video.av1;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.av1.frame.Av1Frame;
import de.keksuccino.persephone.media.video.av1.header.FrameHeader;
import de.keksuccino.persephone.media.video.av1.header.FrameHeaderParser;
import de.keksuccino.persephone.media.video.av1.header.MetadataParser;
import de.keksuccino.persephone.media.video.av1.header.ObuParser;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeader;
import de.keksuccino.persephone.media.video.av1.header.SequenceHeaderParser;
import de.keksuccino.persephone.media.video.av1.header.TileGroupHeader;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.container.HdrMetadata;
import de.keksuccino.persephone.media.video.decoder.Degradation;
import de.keksuccino.persephone.media.video.decoder.MissingReferenceException;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.grain.FilmGrainParams;
import de.keksuccino.persephone.media.video.decoder.job.OutputPicture;
import de.keksuccino.persephone.media.video.decoder.job.RowCommandPool;
import de.keksuccino.persephone.media.video.decoder.job.ThreadedDecoder;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decodes AV1 video in pure Java. For video files, {@link de.keksuccino.persephone.media.video.VideoDecoders#prepare} creates this decoder with the right parameters, and also refuses
 * videos that aren't supported. Only use the class directly for AV1 packets that don't come from a file that Persephone reads. {@link de.keksuccino.persephone.media.video.decoder.VideoDecoder}
 * explains how a decoder gets used.<br><br>
 *
 * It supports videos with 8, 10 and 12 bits per channel and all chroma formats: 4:2:0, 4:2:2, 4:4:4 (also with RGB instead of YUV) and without colors (monochrome). The pictures have the format of the video, see
 * {@link de.keksuccino.persephone.media.video.decoder.frame.PixelFormat}. For everything that isn't supported, {@link #submit(byte[], int, int, long)} throws a {@link VideoFormatException}.<br><br>
 *
 * <b>Always close the decoder.</b> Otherwise, it keeps its memory and the worker threads of all decoders until the game exits.
 */
public final class Av1Decoder extends ThreadedDecoder<Av1FrameJob> {

    private static final int ALL_SLOTS = 0xFF;
    /** Width and height of the largest superblock. */
    private static final int FRAME_ALIGNMENT = 128;

    // Steps that frames can leave out, see skippedSteps
    static final int DEBLOCKING = 1;
    static final int CDEF = 1 << 1;
    static final int LOOP_RESTORATION = 1 << 2;
    static final int FILM_GRAIN = 1 << 3;

    @NotNull
    private final FramePool<Av1Frame> framePool;
    @NotNull
    private final ColorInfo fileColors;

    /**
     * The steps that all frames leave out, a combination of the constants above. It's always 0 when videos get played. This is only for finding out which step has a bug: the pictures have to be the same as the
     * ones of another decoder that leaves out the same steps. It has to be set before the first packet.
     */
    int skippedSteps;

    private final FrameHeaderParser headerParser = new FrameHeaderParser();
    private final TileGroupHeader tileGroup = new TileGroupHeader();
    @Nullable
    private SequenceHeader sequence;
    private VideoColors colors = VideoColors.UNKNOWN;
    /**
     * The frames that later frames can use as reference. They can still be in the works. The header of every frame tells which slots it uses ({@code ref_frame_idx}), and which ones
     * it gets put into afterwards ({@code refresh_frame_flags}). Slots without a frame are NULL.<br>
     * Every slot holds a reference to its frame, so only change them with {@link #updateSlots} and {@link #clearSlots}, which release the old frames.
     */
    private final Av1Frame[] slots = new Av1Frame[Av1Constants.NUM_REF_FRAMES];
    /** The headers of the frames in {@link #slots}, with the same index. */
    private final FrameHeader[] slotHeaders = new FrameHeader[Av1Constants.NUM_REF_FRAMES];
    /**
     * If the decoder didn't see a complete start of the video yet, because it just started, moved to another position or found broken data. Frames whose reference frames are
     * missing get dropped then.
     */
    private boolean starting = true;
    /** The header of the frame whose tile groups come next, NULL if there is none. */
    @Nullable
    private FrameHeader currentHeader;
    /** The job for {@link #currentHeader}, NULL if the frame gets dropped. */
    @Nullable
    private Av1FrameJob currentJob;
    private int currentTiles;
    private int currentDataSize;
    private final FramePyramid pyramid = new FramePyramid();

    private final RowCommandPool commandPool = new RowCommandPool(1 << 14);

    /**
     * Creates a decoder for video data that has a sequence header in front of its first frame. That's the general information about the video, like its size and color format. Without
     * one, {@link #submit(byte[], int, int, long)} throws a {@link VideoFormatException}.<br>
     * Use {@link #Av1Decoder(SequenceHeader, ColorInfo)} for video files, because they can have the sequence header outside of the video data.
     */
    public Av1Decoder() {
        this(null, ColorInfo.UNKNOWN);
    }

    /**
     * Creates a decoder for the video track of a file.
     *
     * @param sequence The sequence header from the codec private data of the video file, see {@link SequenceHeaderParser#parseCodecPrivate(byte[])}. WebM files may leave out sequence
     *                 headers in the video data that are the same as this one. With NULL, the video data needs one in front of its first frame.
     * @param fileColors The colors that the video file tells, or {@link ColorInfo#UNKNOWN}. They only get used for what the video data doesn't tell.
     */
    public Av1Decoder(@Nullable SequenceHeader sequence, @NotNull ColorInfo fileColors) {
        this(sequence, fileColors, MAX_PENDING_BYTES);
    }

    Av1Decoder(@Nullable SequenceHeader sequence, @NotNull ColorInfo fileColors, long maxPendingBytes) {
        this(sequence, fileColors, maxPendingBytes, new FramePool<>(Av1Frame::new, FRAME_ALIGNMENT));
    }

    private Av1Decoder(@Nullable SequenceHeader sequence, @NotNull ColorInfo fileColors, long maxPendingBytes, @NotNull FramePool<Av1Frame> framePool) {
        super("AV1", framePool, maxPendingBytes);
        this.framePool = framePool;
        this.fileColors = fileColors;
        if (sequence != null) this.useSequence(sequence);
        this.start();
    }

    private void useSequence(SequenceHeader sequence) {
        this.sequence = sequence;
        this.colors = sequence.getColors().withMissingFrom(this.fileColors);
    }

    /**
     * Reads the headers of all frames in a packet and hands the frames to the worker threads, which decode the pixels later. A packet normally has one temporal unit. That's
     * everything for one point in time: a picture that gets shown, and any number of hidden frames that later frames need as reference.
     */
    @Override
    protected void decode(byte @NotNull [] data, int offset, int size, long timestamp) throws VideoFormatException {
        ObuParser obus = new ObuParser(data, offset, size);
        LayerSelection layers = new LayerSelection();
        try {
            while (obus.next((this.sequence != null) ? this.sequence.operatingPointIdc[0] : 0)) {
                int position = obus.getPayloadOffset();
                int length = obus.getPayloadSize();
                switch (obus.getType()) {
                    // Packets have one temporal unit and no delimiter most of the time, but nothing forbids more of them
                    case ObuParser.OBU_TEMPORAL_DELIMITER -> layers.finishTemporalUnit();
                    case ObuParser.OBU_SEQUENCE_HEADER -> this.setSequence(SequenceHeaderParser.parse(data, position, length));
                    case ObuParser.OBU_METADATA -> this.setHdrMetadata(MetadataParser.parse(data, position, length, this.colors.hdrMetadata()));
                    case ObuParser.OBU_FRAME_HEADER, ObuParser.OBU_FRAME -> {
                        // A frame header can get repeated before the last tile group of its frame
                        if (this.currentHeader != null) continue;
                        this.readFrameHeader(data, position, length, obus, timestamp, layers);
                        if (obus.getType() == ObuParser.OBU_FRAME) this.readTileGroup(data, this.headerParser.getEndOffset(), position + length, timestamp, layers);
                    }
                    case ObuParser.OBU_TILE_GROUP -> this.readTileGroup(data, position, position + length, timestamp, layers);
                    default -> {
                    }
                }
            }
            if (this.currentHeader != null) throw new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "AV1 frame has missing tiles");
        } finally {
            layers.finishTemporalUnit();
        }
    }

    private void setSequence(SequenceHeader sequence) {
        if ((this.sequence != null) && this.sequence.isSameSequence(sequence)) return;
        // Another coded video sequence starts, which has to begin with a key frame. A frame that still misses tiles belongs to the old one, and its format could be wrong for everything that comes now
        this.restart();
        this.useSequence(sequence);
        this.framePool.startSequence();
    }

    /**
     * The values count for all frames that come after them, until the next sequence starts. Files repeat them at every key frame.
     */
    private void setHdrMetadata(HdrMetadata metadata) {
        if (!metadata.equals(this.colors.hdrMetadata())) this.colors = this.colors.withHdrMetadata(metadata);
    }

    private void readFrameHeader(byte[] data, int position, int length, ObuParser obus, long timestamp, LayerSelection layers) throws VideoFormatException {
        SequenceHeader sequence = this.sequence;
        if (sequence == null) throw new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "AV1 sequence header is missing");
        this.checkPendingPictures();
        FrameHeader header;
        try {
            header = this.headerParser.parse(data, position, length, sequence, this.slotHeaders, obus.getTemporalId(), obus.getSpatialId());
        } catch (MissingReferenceException ex) {
            if (!this.starting) throw ex;
            // The frame belongs to the part of the video before this position. The frames it would have replaced can't get used by later frames anymore.
            this.clearSlots(ex.getRefreshFrameFlags());
            return;
        }
        if (header.showExistingFrame) {
            this.showExistingFrame(header, timestamp, layers);
            return;
        }
        this.currentHeader = header;
        this.currentTiles = 0;
        this.currentJob = null;
        this.currentDataSize = 0;
        boolean unusedFrame = header.refreshFrameFlags == 0;
        boolean inLowerLayers = this.pyramid.isInLowerLayers(header);
        Degradation degradation = this.getDegradation();
        if (unusedFrame && degradation.isSkippingFrames()) return;
        Av1Frame[] references = new Av1Frame[Av1Constants.TOTAL_REFS_PER_FRAME];
        if (!header.frameIsIntra) {
            for (int i = 0; i < Av1Constants.REFS_PER_FRAME; i++) {
                references[i + 1] = this.slots[header.refFrameIdx[i]];
            }
        }
        Av1FrameJob job = this.takeJob();
        if (job == null) return;
        for (Av1Frame reference : references) {
            if (reference != null) reference.retain();
        }
        Av1Frame picture = this.framePool.acquire(header.upscaledWidth, header.frameHeight, sequence.getPixelFormat());
        picture.header = header;
        int degradedSteps = 0;
        if (degradation.isSkippingFilters()) {
            // Most pixels of the lower layers come from frames of the top layers, which have all filters. So there are only a few edges of blocks to hide. Everywhere else, they would be visible right away without deblocking.
            if (inLowerLayers) degradedSteps = DEBLOCKING | CDEF | LOOP_RESTORATION;
            else if (unusedFrame) degradedSteps = CDEF | LOOP_RESTORATION;
        }
        job.start(header, picture, references, this.skippedSteps | degradedSteps);
        if (degradedSteps != 0) picture.exact = false;
        this.currentJob = job;
    }

    private void readTileGroup(byte[] data, int position, int end, long timestamp, LayerSelection layers) throws VideoFormatException {
        FrameHeader header = this.currentHeader;
        if (header == null) return;
        this.tileGroup.parse(data, position, end - position, header, this.currentTiles);
        this.currentTiles = this.tileGroup.tgEnd + 1;
        this.currentDataSize += end - position;
        if (this.currentJob != null) this.currentJob.setTiles(data, this.tileGroup);
        if (this.currentTiles < (header.tileCols * header.tileRows)) return;
        Av1FrameJob job = this.currentJob;
        this.currentHeader = null;
        this.currentJob = null;
        if (job != null) this.startFrame(job, header, timestamp, layers);
    }

    /**
     * Hands a complete frame to the worker threads, updates the reference slots (section 7.20 of the specification) and shows the frame.
     */
    private void startFrame(Av1FrameJob job, FrameHeader header, long timestamp, LayerSelection layers) {
        Av1Frame picture = job.frame.picture;
        // Needs its own reference to the frame before the threads can finish it. But if something goes wrong until the job starts, nobody may wait for the picture
        OutputPicture output = header.showFrame ? this.createOutput(picture, header, header, timestamp) : null;
        this.updateSlots(header.refreshFrameFlags, picture, header);
        if ((header.frameType == Av1Constants.KEY_FRAME) && header.showFrame) this.starting = false;
        this.startJob(job, this.currentDataSize);
        if (output != null) layers.select(output);
    }

    private void showExistingFrame(FrameHeader header, long timestamp, LayerSelection layers) {
        Av1Frame frame = this.slots[header.frameToShowMapIdx];
        FrameHeader frameHeader = this.slotHeaders[header.frameToShowMapIdx];
        layers.select(this.createOutput(frame, frameHeader, header, timestamp));
        if (frameHeader.frameType == Av1Constants.KEY_FRAME) {
            this.updateSlots(ALL_SLOTS, frame, frameHeader);
            this.starting = false;
        }
    }

    /**
     * @param frameHeader The header of the frame that gets shown.
     * @param header The header that shows it, which has the film grain.
     */
    private OutputPicture createOutput(Av1Frame frame, FrameHeader frameHeader, FrameHeader header, long timestamp) {
        boolean hasGrain = frameHeader.sequence.filmGrainParamsPresent && header.filmGrain.applyGrain && ((this.skippedSteps & FILM_GRAIN) == 0);
        FilmGrainParams grain = hasGrain ? header.filmGrain : null;
        return new OutputPicture(frame, frameHeader.upscaledWidth, frameHeader.frameHeight, timestamp, this.colors, grain);
    }

    private void updateSlots(int slots, Av1Frame frame, FrameHeader header) {
        for (int i = 0; i < this.slots.length; i++) {
            if ((slots & (1 << i)) == 0) continue;
            Av1Frame before = this.slots[i];
            frame.retain();
            this.slots[i] = frame;
            this.slotHeaders[i] = header;
            if (before != null) before.release();
        }
    }

    private void clearSlots(int slots) {
        for (int i = 0; i < this.slots.length; i++) {
            if ((slots & (1 << i)) == 0) continue;
            Av1Frame before = this.slots[i];
            this.slots[i] = null;
            this.slotHeaders[i] = null;
            if (before != null) before.release();
        }
    }

    @Override
    public void restart() {
        this.clearSlots(ALL_SLOTS);
        this.starting = true;
        this.currentHeader = null;
        Av1FrameJob job = this.currentJob;
        this.currentJob = null;
        if (job != null) this.discardJob(job);
    }

    @Override
    @NotNull
    protected Av1FrameJob createJob() {
        return new Av1FrameJob(this, this.commandPool);
    }

    /**
     * Videos with several spatial layers have one picture per layer in every temporal unit. Only the one of the highest layer gets shown (section 7.18.1 of the specification).
     */
    private final class LayerSelection {

        @Nullable
        private OutputPicture output;

        private void select(OutputPicture output) {
            boolean hasLayers = (Av1Decoder.this.sequence.operatingPointIdc[0] >> 9) != 0;
            if (hasLayers && (this.output != null)) {
                Av1Decoder.this.discardOutput(this.output);
            } else {
                this.finishTemporalUnit();
            }
            this.output = output;
        }

        private void finishTemporalUnit() {
            if (this.output != null) Av1Decoder.this.addOutput(this.output);
            this.output = null;
        }

    }

}
