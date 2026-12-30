package de.keksuccino.persephone.media.video.vp8;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.job.OutputPicture;
import de.keksuccino.persephone.media.video.decoder.job.RowCommandPool;
import de.keksuccino.persephone.media.video.decoder.job.ThreadedDecoder;
import de.keksuccino.persephone.media.video.vp8.frame.DecodingFrame;
import de.keksuccino.persephone.media.video.vp8.frame.Vp8Frame;
import de.keksuccino.persephone.media.video.vp8.header.FrameHeader;
import de.keksuccino.persephone.media.video.vp8.header.FrameHeaderParser;
import de.keksuccino.persephone.media.video.vp8.parse.ModeParser;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decodes VP8 video (RFC 6386) in pure Java, see {@link de.keksuccino.persephone.media.video.decoder.VideoDecoder} for how to use it.
 * {@link de.keksuccino.persephone.media.video.VideoDecoders#prepare} normally creates it, and also takes care of the colors.<br><br>
 *
 * Every packet is exactly one frame without any headers of the file format, like the packets of WebM files.
 */
public final class Vp8Decoder extends ThreadedDecoder<Vp8FrameJob> {

    /** Width and height of a macroblock. */
    private static final int FRAME_ALIGNMENT = 16;
    /** Initial number of ints for the commands of a row of macroblocks. Most rows of normal videos need less, even in Full HD. */
    private static final int ROW_COMMANDS = 1 << 11;
    /** The range of {@link ColorInfo} for pixels that use all values from 0 to 255. */
    private static final int FULL_RANGE = 2;

    @NotNull
    private final FramePool<Vp8Frame> framePool;
    @NotNull
    private final VideoColors colors;
    private final FrameHeaderParser headerParser = new FrameHeaderParser();
    /** Only for frames that get left out. */
    private final ModeParser modeParser = new ModeParser();
    private final RowCommandPool commandPool = new RowCommandPool(ROW_COMMANDS);

    /** The reference frames in the format of {@link DecodingFrame#references}, so the first one is the last frame that updated the segment map. It's NULL if all segment ids are 0. */
    private final Vp8Frame[] references = new Vp8Frame[Vp8Constants.REFERENCE_FRAMES];
    private int width;
    private int height;
    /** If no key frame came yet, because the decoder just started, moved to another position or found broken data. All other frames get dropped then. */
    private boolean starting = true;

    /**
     * For videos whose colors nobody knows. They get guessed from the height of every single picture then.
     */
    public Vp8Decoder() {
        this(ColorInfo.UNKNOWN);
    }

    /**
     * @param fileColors The colors that the video file tells. The video data has no information about them.
     */
    public Vp8Decoder(@NotNull ColorInfo fileColors) {
        this(fileColors, MAX_PENDING_BYTES);
    }

    Vp8Decoder(@NotNull ColorInfo fileColors, long maxPendingBytes) {
        this(fileColors, maxPendingBytes, new FramePool<>(Vp8Frame::new, FRAME_ALIGNMENT));
    }

    private Vp8Decoder(@NotNull ColorInfo fileColors, long maxPendingBytes, @NotNull FramePool<Vp8Frame> framePool) {
        super("VP8", framePool, maxPendingBytes);
        this.framePool = framePool;
        VideoColors unknown = VideoColors.UNKNOWN.withMissingFrom(fileColors);
        this.colors = new VideoColors(unknown.primaries(), unknown.transferCharacteristics(), unknown.matrixCoefficients(), fileColors.range() == FULL_RANGE, false, unknown.chromaPosition(), unknown.hdrMetadata());
        this.start();
    }

    /**
     * Reads the data of a frame, which is what a packet has.
     */
    @Override
    protected void decode(byte @NotNull [] data, int offset, int size, long timestamp) throws VideoFormatException {
        if (size == 0) return;
        boolean keyFrame = FrameHeaderParser.isKeyFrame(data, offset);
        // The frame belongs to the part of the video before this position
        if (this.starting && !keyFrame) return;
        this.checkPendingPictures();
        FrameHeader header = this.headerParser.parse(data, offset, size);
        if (keyFrame) this.startKeyFrame(header);
        if (!header.isReference() && this.getDegradation().isSkippingFrames()) {
            this.skipFrame(header);
        } else {
            this.startFrame(header, data, size, timestamp);
        }
    }

    private void startKeyFrame(FrameHeader header) {
        this.starting = false;
        // All segment ids are 0 again
        this.setReference(DecodingFrame.SEGMENT_MAP, null);
        if ((header.width == this.width) && (header.height == this.height)) return;
        this.width = header.width;
        this.height = header.height;
        this.framePool.startSequence();
    }

    private void startFrame(FrameHeader header, byte[] data, int size, long timestamp) {
        Vp8FrameJob job = this.takeJob();
        if (job == null) return;
        Vp8Frame picture = this.framePool.acquire(header.width, header.height, PixelFormat.YUV_420_8);
        DecodingFrame frame = job.frame;
        frame.header = header;
        frame.picture = picture;
        frame.filtered = (header.filterLevel != 0) && (header.isReference() || !this.getDegradation().isSkippingFilters());
        frame.probabilities.copyFrom(this.headerParser.getProbabilities());
        frame.modes = this.headerParser.exchangeDecoder(frame.modes);
        boolean exact = frame.filtered || (header.filterLevel == 0);
        for (int i = 0; i < this.references.length; i++) {
            Vp8Frame reference = this.references[i];
            boolean needed = (i == DecodingFrame.SEGMENT_MAP) ? (header.segmentationEnabled && !header.updateSegmentMap) : !header.keyFrame;
            if ((reference == null) || !needed) continue;
            reference.retain();
            frame.references[i] = reference;
            // Segment maps are always exact, only the pixels of their frame can be wrong. The job can't tell them apart, so its result gets replaced below
            if ((i != DecodingFrame.SEGMENT_MAP) && !reference.exact) exact = false;
        }
        job.start(data);
        picture.exact = exact;
        // Needs its own reference to the frame before the threads can finish it. But if something goes wrong until the job starts, nobody may wait for the picture
        OutputPicture output = header.showFrame ? new OutputPicture(picture, header.width, header.height, timestamp, this.colors, null) : null;
        this.updateReferences(header, picture);
        this.startJob(job, size);
        if (output != null) this.addOutput(output);
    }

    /**
     * Leaves out a frame that no other frame uses as a reference. Later frames can still use its segment map.
     */
    private void skipFrame(FrameHeader header) {
        if (!header.updateSegmentMap) {
            this.updateReferences(header, null);
            return;
        }
        Vp8Frame picture = this.framePool.acquire(header.width, header.height, PixelFormat.YUV_420_8);
        picture.prepareSegmentIds(header.mbRows * header.mbCols);
        this.modeParser.startFrame(header, this.headerParser.getDecoder(), this.headerParser.getProbabilities(), picture.segmentIds);
        this.modeParser.parseAll();
        picture.parsed = true;
        this.updateReferences(header, picture);
        picture.release();
    }

    /**
     * Replaces the reference frames after a frame (section 9.7 of RFC 6386).
     */
    private void updateReferences(FrameHeader header, @Nullable Vp8Frame picture) {
        // The order matters if both frames get copied
        if (header.copyToAltref != Vp8Constants.INTRA_FRAME) this.setReference(Vp8Constants.ALTREF_FRAME, this.references[header.copyToAltref]);
        if (header.copyToGolden != Vp8Constants.INTRA_FRAME) this.setReference(Vp8Constants.GOLDEN_FRAME, this.references[header.copyToGolden]);
        if (header.refreshGolden) this.setReference(Vp8Constants.GOLDEN_FRAME, picture);
        if (header.refreshAltref) this.setReference(Vp8Constants.ALTREF_FRAME, picture);
        if (header.refreshLast) this.setReference(Vp8Constants.LAST_FRAME, picture);
        if (header.updateSegmentMap) this.setReference(DecodingFrame.SEGMENT_MAP, picture);
    }

    private void setReference(int index, @Nullable Vp8Frame frame) {
        Vp8Frame before = this.references[index];
        if (frame != null) frame.retain();
        this.references[index] = frame;
        if (before != null) before.release();
    }

    @Override
    public void restart() {
        for (int i = 0; i < this.references.length; i++) this.setReference(i, null);
        this.starting = true;
    }

    @Override
    @NotNull
    protected Vp8FrameJob createJob() {
        return new Vp8FrameJob(this, this.commandPool);
    }

}
