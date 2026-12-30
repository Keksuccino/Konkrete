package de.keksuccino.persephone.media.video.vp9;

import de.keksuccino.persephone.media.video.VideoFormatException;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.decoder.Degradation;
import de.keksuccino.persephone.media.video.decoder.MissingReferenceException;
import de.keksuccino.persephone.media.video.decoder.frame.FramePool;
import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import de.keksuccino.persephone.media.video.decoder.job.OutputPicture;
import de.keksuccino.persephone.media.video.decoder.job.RowCommandPool;
import de.keksuccino.persephone.media.video.decoder.job.ThreadedDecoder;
import de.keksuccino.persephone.media.video.vp9.frame.FrameHistory;
import de.keksuccino.persephone.media.video.vp9.frame.Vp9Frame;
import de.keksuccino.persephone.media.video.vp9.header.FrameHeader;
import de.keksuccino.persephone.media.video.vp9.header.FrameHeaderParser;
import de.keksuccino.persephone.media.video.vp9.header.Superframe;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Decodes VP9 video in pure Java. Only supports profile 0 (8-bit 4:2:0). All other videos throw a {@link VideoFormatException} at their first key frame.<br><br>
 *
 * Normally, {@link de.keksuccino.persephone.media.video.VideoDecoders#prepare} is the right way to get a decoder for a video file. It also takes care of the colors that only the file knows.<br><br>
 *
 * {@link de.keksuccino.persephone.media.video.decoder.VideoDecoder} has an example for the use. The decoder needs one whole packet of the file at a time. When it starts in the middle of a video,
 * there are normally no pictures until the next key frame, but also no exception. <b>Always close the decoder</b>, otherwise it keeps its memory and the shared worker threads until the game exits.
 */
public final class Vp9Decoder extends ThreadedDecoder<Vp9FrameJob> {

    private static final int ALL_SLOTS = 0xFF;
    /** Width and height of a superblock. */
    private static final int FRAME_ALIGNMENT = 64;
    /** How many ints a superblock row of a tile gets at first. That's enough for 9 of 10 rows of a normal 1080p video with 4 tile columns. */
    private static final int ROW_COMMANDS = 1 << 11;

    @NotNull
    private final FramePool<Vp9Frame> framePool;
    @NotNull
    private final ColorInfo fileColors;
    private final RowCommandPool commandPool = new RowCommandPool(ROW_COMMANDS);

    private final Superframe superframe = new Superframe();
    private final FrameHeaderParser headerParser = new FrameHeaderParser();
    private final FrameHistory history = new FrameHistory();
    /**
     * The reference slots: decoded frames that later frames can use as reference. The header of every frame tells which ones it uses, and which ones it replaces. Every slot holds its own reference to
     * its frame ({@link Vp9Frame#retain()}). A slot is NULL until a frame gets stored in it, and again after {@link #restart()} or after a frame that would have replaced it, but misses its own
     * reference frames.
     */
    private final Vp9Frame[] slots = new Vp9Frame[Vp9Constants.NUM_REF_FRAMES];
    /** Size of the last key frame. */
    private int videoWidth;
    private int videoHeight;
    /** The picture that the current packet shows. NULL if there is none yet. */
    @Nullable
    private OutputPicture output;

    /**
     * For videos without color information outside of the video data. If the file has some, use {@link #Vp9Decoder(ColorInfo)}.
     */
    public Vp9Decoder() {
        this(ColorInfo.UNKNOWN);
    }

    /**
     * For videos with color information in the file.
     *
     * @param fileColors The colors from the file. The video data only tells the matrix, so HDR videos can only get recognized with them. If both don't have the matrix,
     * {@link de.keksuccino.persephone.media.video.decoder.YuvMatrix} picks one by the size of the video.
     */
    public Vp9Decoder(@NotNull ColorInfo fileColors) {
        this(fileColors, MAX_PENDING_BYTES);
    }

    Vp9Decoder(@NotNull ColorInfo fileColors, long maxPendingBytes) {
        this(fileColors, maxPendingBytes, new FramePool<>(Vp9Frame::new, FRAME_ALIGNMENT));
    }

    private Vp9Decoder(@NotNull ColorInfo fileColors, long maxPendingBytes, @NotNull FramePool<Vp9Frame> framePool) {
        super("VP9", framePool, maxPendingBytes);
        this.framePool = framePool;
        this.fileColors = fileColors;
        this.start();
    }

    /**
     * Reads a packet, which is a frame or several of them (a superframe), and starts to decode them. A packet never has more than one picture:
     * <ul>
     *     <li>Hidden frames only get decoded because other frames use them as reference. Most superframes have hidden frames and a shown one at the end.</li>
     *     <li>If several frames are shown, they are layers of the same picture with different sizes, so only the last one becomes a picture.</li>
     *     <li>If the last one has to be left out, because its reference frames are missing or the computer is too slow, there is no picture at all.</li>
     * </ul>
     * If a frame is broken, the rest of the packet gets lost, but not a picture that came before it.
     */
    @Override
    protected void decode(byte @NotNull [] data, int offset, int size, long timestamp) throws VideoFormatException {
        try {
            this.superframe.parse(data, offset, size);
            for (int i = 0; i < this.superframe.getFrames(); i++) {
                this.readFrame(data, this.superframe.getOffset(i), this.superframe.getSize(i), timestamp);
            }
        } finally {
            OutputPicture output = this.output;
            this.output = null;
            if (output != null) this.addOutput(output);
        }
    }

    private void readFrame(byte[] data, int offset, int size, long timestamp) throws VideoFormatException {
        this.checkPendingPictures();
        try {
            FrameHeader header = this.headerParser.parse(data, offset, size, this.slots);
            if (header.showExistingFrame) {
                Vp9Frame frame = this.slots[header.frameToShowMapIdx];
                // An empty slot is the same case as a missing reference frame
                this.setOutput((frame != null) ? this.createOutput(frame, timestamp) : null);
            } else {
                this.startFrame(header, data, offset, offset + size, timestamp);
            }
        } catch (MissingReferenceException ex) {
            // This can only happen after starting in the middle of the video or after broken data, because key frames set all slots and probabilities. So the frame just gets dropped until the next
            // key frame comes. Everything that later frames would have taken over from it is missing too
            this.clearSlots(ex.getRefreshFrameFlags());
            this.history.clear();
            // The packet can have a smaller layer that isn't missing anything, but that's not the picture to show
            this.setOutput(null);
        }
    }

    private void startFrame(FrameHeader header, byte[] data, int start, int end, long timestamp) throws VideoFormatException {
        if (header.keyFrame && ((header.frameWidth != this.videoWidth) || (header.frameHeight != this.videoHeight))) {
            this.videoWidth = header.frameWidth;
            this.videoHeight = header.frameHeight;
            this.framePool.startSequence();
        }
        Vp9FrameJob job = this.takeJob();
        if (job == null) return;
        Vp9Frame picture = this.framePool.acquire(header.frameWidth, header.frameHeight, PixelFormat.YUV_420_8);
        picture.width = header.frameWidth;
        picture.height = header.frameHeight;
        picture.colors = header.colors.withMissingFrom(this.fileColors);
        Vp9Frame[] references = new Vp9Frame[Vp9Constants.REFS_PER_FRAME + 1];
        if (!header.frameIsIntra) {
            for (int i = 0; i < Vp9Constants.REFS_PER_FRAME; i++) {
                references[Vp9Constants.LAST_FRAME + i] = this.slots[header.refFrameIdx[i]];
                references[Vp9Constants.LAST_FRAME + i].retain();
            }
        }
        boolean unusedFrame = header.refreshFrameFlags == 0;
        Degradation degradation = this.getDegradation();
        job.start(header, picture, references);
        // Later frames can still need the probabilities, motion vectors and segment ids of a frame without pixels
        job.frame.parseOnly = unusedFrame && degradation.isSkippingFrames();
        job.frame.skipLoopFilter = unusedFrame && degradation.isSkippingFilters();
        if (job.frame.skipLoopFilter) picture.exact = false;
        try {
            job.setData(data, end);
            this.history.advance(job.frame);
        } catch (VideoFormatException ex) {
            this.discardJob(job);
            throw ex;
        }
        // Needs its own reference to the frame before the threads can finish it. But if something goes wrong until the job starts, nobody may wait for the picture
        OutputPicture output = (header.showFrame && !job.frame.parseOnly) ? this.createOutput(picture, timestamp) : null;
        this.updateSlots(header.refreshFrameFlags, picture);
        this.startJob(job, end - start);
        // Without its pixels, the packet has no picture, also not the one of a smaller layer
        if (header.showFrame) this.setOutput(output);
    }

    private OutputPicture createOutput(Vp9Frame frame, long timestamp) {
        return new OutputPicture(frame, frame.width, frame.height, timestamp, frame.colors, null);
    }

    private void setOutput(@Nullable OutputPicture output) {
        if (this.output != null) this.discardOutput(this.output);
        this.output = output;
    }

    /**
     * Stores a frame in all reference slots whose bit is set, and releases the frames that were in there (the reference frame update process, section 8.10 of the specification).
     *
     * @param slots One bit per slot, see {@link FrameHeader#refreshFrameFlags}.
     */
    private void updateSlots(int slots, Vp9Frame frame) {
        for (int i = 0; i < this.slots.length; i++) {
            if ((slots & (1 << i)) == 0) continue;
            Vp9Frame before = this.slots[i];
            frame.retain();
            this.slots[i] = frame;
            if (before != null) before.release();
        }
    }

    private void clearSlots(int slots) {
        for (int i = 0; i < this.slots.length; i++) {
            Vp9Frame before = this.slots[i];
            if (((slots & (1 << i)) == 0) || (before == null)) continue;
            this.slots[i] = null;
            before.release();
        }
    }

    @Override
    public void restart() {
        this.clearSlots(ALL_SLOTS);
        this.history.clear();
    }

    @Override
    @NotNull
    protected Vp9FrameJob createJob() {
        return new Vp9FrameJob(this, this.commandPool);
    }

}
