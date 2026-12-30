package de.keksuccino.persephone.media.video.vp9.frame;

import de.keksuccino.persephone.media.video.decoder.Quantizers;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.entropy.FrameProbabilities;
import de.keksuccino.persephone.media.video.vp9.entropy.ProbabilityAdaptation;
import de.keksuccino.persephone.media.video.vp9.entropy.ProbabilityContext;
import de.keksuccino.persephone.media.video.vp9.entropy.SymbolCounts;
import de.keksuccino.persephone.media.video.vp9.filter.LoopFilterInfo;
import de.keksuccino.persephone.media.video.vp9.header.CompressedHeader;
import de.keksuccino.persephone.media.video.vp9.header.FrameHeader;
import de.keksuccino.persephone.media.video.vp9.parse.MotionVectorMap;
import de.keksuccino.persephone.media.video.vp9.parse.SegmentIdMap;
import de.keksuccino.persephone.media.video.vp9.recon.InterFrameInfo;
import de.keksuccino.persephone.media.video.vpx.BoolDecoder;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Everything that belongs to a frame while it gets decoded. The objects get reused for later frames, because they hold large arrays. The steps always have this order:
 * <ol>
 *     <li>{@code Vp9FrameJob} and {@code Vp9Decoder} set {@link #header}, {@link #picture}, {@link #references}, {@link #tiles}, {@link #parseOnly} and {@link #skipLoopFilter}.</li>
 *     <li>{@link FrameHistory#advance} sets everything that connects the frame with the ones before and after it.</li>
 *     <li>{@link #prepare} runs on one thread, as soon as the frame isn't {@link #isWaiting() waiting} anymore.</li>
 *     <li>Several threads parse the tiles and reconstruct the superblocks at the same time.</li>
 *     <li>{@link #finishParsing()} runs once after the last tile. The reconstruction can still go on in the meantime.</li>
 *     <li>{@link #release()} comes at the end, also if something failed.</li>
 * </ol>
 * After {@link #prepare}, threads may only write into the parts of the arrays that belong to their own tile or superblock, because nothing in here has a lock. The only exception is
 * {@link SymbolCounts#add}, which all threads can call.
 */
@ApiStatus.Internal
public final class DecodingFrame {

    @NotNull
    public final CompressedHeader compressedHeader = new CompressedHeader();
    @NotNull
    public final TileData tiles = new TileData();
    @NotNull
    public final FrameProbabilities probabilities = new FrameProbabilities();
    /** How often every symbol appeared, the sum of all tiles. The parsers count on their own first. */
    @NotNull
    public final SymbolCounts counts = new SymbolCounts();
    @NotNull
    public final InterFrameInfo inter = new InterFrameInfo();
    @NotNull
    public final LoopFilterInfo loopFilter = new LoopFilterInfo();

    public FrameHeader header;
    /** The frame that gets decoded. */
    public Vp9Frame picture;
    /** The reference frames, with the reference frame as index (LAST_FRAME = 1 to ALTREF_FRAME = 3). All of them are NULL for intra frames. */
    public final Vp9Frame[] references = new Vp9Frame[4];

    /**
     * If the frame only gets parsed and not reconstructed, because the computer is too slow for the video. Later frames can still need its probabilities, motion vectors and segment ids. The picture
     * has the pixels of an older frame then, so it must never get shown or used as reference.
     */
    public boolean parseOnly;
    /** If the loop filter gets left out to save time. */
    public boolean skipLoopFilter;

    // What the frame takes over from the frames before it, and what it produces for the ones after it. FrameHistory sets all of them, and release() gives them back.
    /** The probabilities that the frame starts with. */
    public ProbabilityContext initialProbabilities;
    /** The set of probabilities that the frame saves for later ones. NULL if it doesn't save any. */
    @Nullable
    public ProbabilityContext savedProbabilities;
    /** NULL if the frame doesn't use the ones of the last frame. */
    @Nullable
    public MotionVectorMap previousMotionVectors;
    /** The motion vectors of this frame, which the parser fills. NULL for intra frames. */
    @Nullable
    public MotionVectorMap motionVectors;
    /** NULL if the frame doesn't need them, or if all of them are 0. */
    @Nullable
    public SegmentIdMap previousSegmentIds;
    /** The new segment ids of this frame, which the parser fills. NULL if the frame doesn't have new ones. */
    @Nullable
    public SegmentIdMap segmentIds;
    /** If the frame right before this one was a key frame. Coefficients adapt faster then. */
    public boolean afterKeyFrame;

    /** The quantizers of every segment, at {@code segment id * 4}: DC and AC of luma, then DC and AC of chroma. */
    public final int[] quantizers = new int[Vp9Constants.MAX_SEGMENTS * 4];

    /**
     * The last row of pixels of every superblock row, like it was before the loop filter changed it. Intra prediction needs those pixels for the superblock row below, but the rows above
     * already get filtered in the meantime. Read it through {@link #bottomLineOffset(int, int)}.
     */
    public final byte[][] bottomLines = {new byte[0], new byte[0], new byte[0]};

    /**
     * If a frame before this one didn't get far enough yet, so the parser would miss something of it.
     */
    public boolean isWaiting() {
        return isPending(this.initialProbabilities) || isPending(this.previousMotionVectors) || isPending(this.previousSegmentIds);
    }

    private static boolean isPending(@Nullable ParsedState state) {
        return (state != null) && state.isPending();
    }

    /**
     * If a frame before this one failed, and its results are missing for that reason.
     */
    public boolean hasFailedState() {
        return isFailed(this.initialProbabilities) || isFailed(this.previousMotionVectors) || isFailed(this.previousSegmentIds);
    }

    private static boolean isFailed(@Nullable ParsedState state) {
        return (state != null) && state.isFailed();
    }

    /**
     * Sets up the frame for decoding, once it's not {@link #isWaiting() waiting} anymore. {@link #header}, {@link #picture}, {@link #references}, {@link #tiles} and the states have to be set.
     *
     * @param decoder Only gets used to read the compressed header, so any one is fine that isn't in use.
     */
    public void prepare(@NotNull BoolDecoder decoder) {
        this.probabilities.load(this.initialProbabilities);
        this.compressedHeader.parse(decoder, this.tiles.data, this.header, this.probabilities.values);
        if ((this.savedProbabilities != null) && this.header.hasFinalProbabilities()) {
            this.probabilities.save(this.savedProbabilities);
            this.savedProbabilities.finish();
        }
        this.counts.clear();
        int size = this.header.miRows * this.header.miCols;
        if (this.motionVectors != null) this.motionVectors.prepare(size);
        if (this.segmentIds != null) this.segmentIds.prepare(size);
        this.setQuantizers();
        for (int plane = 0; plane < 3; plane++) {
            int length = this.header.sb64Rows * this.picture.strides[plane];
            if (this.bottomLines[plane].length < length) this.bottomLines[plane] = new byte[length];
        }
        this.inter.prepare(this);
        this.loopFilter.prepare(this);
    }

    private void setQuantizers() {
        FrameHeader header = this.header;
        int bitDepth = header.format.bitDepth();
        for (int segment = 0; segment < Vp9Constants.MAX_SEGMENTS; segment++) {
            int qIndex = header.getQIndex(segment);
            this.quantizers[segment * 4] = Quantizers.dc(qIndex + header.deltaQYDc, bitDepth);
            this.quantizers[(segment * 4) + 1] = Quantizers.ac(qIndex, bitDepth);
            this.quantizers[(segment * 4) + 2] = Quantizers.dc(qIndex + header.deltaQUvDc, bitDepth);
            this.quantizers[(segment * 4) + 3] = Quantizers.ac(qIndex + header.deltaQUvAc, bitDepth);
        }
    }

    /**
     * Completes everything that later frames take over, after all tiles got parsed (refresh_probs of the specification).
     */
    public void finishParsing() {
        FrameHeader header = this.header;
        ProbabilityContext saved = this.savedProbabilities;
        if ((saved != null) && !header.hasFinalProbabilities()) {
            this.probabilities.save(saved);
            ProbabilityAdaptation adaptation = new ProbabilityAdaptation(this.initialProbabilities, saved, this.counts);
            adaptation.adaptCoefficients(this.afterKeyFrame && !header.frameIsIntra);
            if (!header.frameIsIntra) adaptation.adaptOthers(header.interpFilter == Vp9Constants.SWITCHABLE, this.compressedHeader.txMode == Vp9Constants.TX_MODE_SELECT, header.allowHighPrecisionMv);
            saved.finish();
        }
        if (this.motionVectors != null) this.motionVectors.finish();
        if (this.segmentIds != null) this.segmentIds.finish();
    }

    /**
     * Gives back everything that doesn't belong to the object itself. Always has to get called at the end, also if the frame failed or never got decoded. The frames that wait for its results get to
     * know it then, otherwise they would wait forever.
     */
    public void release() {
        this.inter.clearPictures();
        this.picture = null;
        this.tiles.data = null;
        end(this.savedProbabilities);
        end(this.motionVectors);
        end(this.segmentIds);
        this.initialProbabilities = ParsedState.replace(this.initialProbabilities, null);
        this.savedProbabilities = ParsedState.replace(this.savedProbabilities, null);
        this.previousMotionVectors = ParsedState.replace(this.previousMotionVectors, null);
        this.motionVectors = ParsedState.replace(this.motionVectors, null);
        this.previousSegmentIds = ParsedState.replace(this.previousSegmentIds, null);
        this.segmentIds = ParsedState.replace(this.segmentIds, null);
    }

    private static void end(@Nullable ParsedState state) {
        if (state != null) state.end();
    }

    /**
     * Index of the first pixel of the saved last row of a superblock row in {@link #bottomLines}.
     */
    public int bottomLineOffset(int plane, int superblockRow) {
        return (superblockRow * this.picture.strides[plane]) + Vp9Frame.ORIGIN;
    }

}
