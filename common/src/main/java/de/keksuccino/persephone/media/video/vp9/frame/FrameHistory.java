package de.keksuccino.persephone.media.video.vp9.frame;

import de.keksuccino.persephone.media.video.decoder.MissingReferenceException;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.entropy.ProbabilityContext;
import de.keksuccino.persephone.media.video.vp9.header.FrameHeader;
import de.keksuccino.persephone.media.video.vp9.parse.MotionVectorMap;
import de.keksuccino.persephone.media.video.vp9.parse.SegmentIdMap;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a frame takes over from the frames that came before it in the video data, apart from its reference frames. Belongs to the thread that uses the decoder. It hands the objects to the frames
 * long before their content is known, see {@link ParsedState}.
 */
@ApiStatus.Internal
public final class FrameHistory {

    private final StatePool<ProbabilityContext> probabilityPool = new StatePool<>(ProbabilityContext::new);
    private final StatePool<MotionVectorMap> motionVectorPool = new StatePool<>(MotionVectorMap::new);
    private final StatePool<SegmentIdMap> segmentIdPool = new StatePool<>(SegmentIdMap::new);

    /** The 4 saved sets of probabilities (frame contexts), which frames start with and replace. NULL if they aren't known, after a start in the middle of the video or after broken data. */
    private final ProbabilityContext[] frameContexts = new ProbabilityContext[Vp9Constants.FRAME_CONTEXTS];
    /** NULL if the last frame was an intra frame, which has no motion vectors, or if there was no frame yet. */
    @Nullable
    private MotionVectorMap motionVectors;
    /** The segment ids of the last frame with segmentation. NULL if all of them are 0. */
    @Nullable
    private SegmentIdMap segmentIds;
    // Of the last frame. Showing an existing frame again changes nothing here
    private int lastWidth;
    private int lastHeight;
    private boolean lastShowFrame;
    private boolean lastKeyFrame;

    /**
     * Forgets everything, for example after a jump to another position of the video. After that, {@link #advance} throws a {@link MissingReferenceException} until a frame comes that resets its
     * probabilities to the default values. All key frames do that, but not all other intra frames.
     */
    public void clear() {
        for (int i = 0; i < this.frameContexts.length; i++) {
            this.frameContexts[i] = ParsedState.replace(this.frameContexts[i], null);
        }
        this.motionVectors = ParsedState.replace(this.motionVectors, null);
        this.segmentIds = ParsedState.replace(this.segmentIds, null);
    }

    /**
     * Gives a frame everything that it takes over, and remembers what the frames after it can take over from it. Has to get called once for every new frame, in the order of the data. That also counts
     * for hidden frames and for the ones without pixels ({@link DecodingFrame#parseOnly}), but not for showing an existing frame again.<br><br>
     *
     * The frames after it wait until this one has filled its objects. So {@link DecodingFrame#release()} has to get called afterwards in any case, even if the frame never gets decoded.
     *
     * @param frame Its header has to be set. It gets its own references to all objects.
     * @throws MissingReferenceException If the frame needs probabilities that aren't known. It didn't get any objects then, and {@link #clear()} has to follow, because the frames after it can't get
     * anything from it either.
     */
    public void advance(@NotNull DecodingFrame frame) throws MissingReferenceException {
        FrameHeader header = frame.header;
        for (int i = 0; i < this.frameContexts.length; i++) {
            if (((header.resetFrameContexts >> i) & 1) != 0) this.frameContexts[i] = ParsedState.replace(this.frameContexts[i], ProbabilityContext.DEFAULTS);
        }
        ProbabilityContext probabilities = this.frameContexts[header.frameContextIdx];
        if (probabilities == null) throw new MissingReferenceException("VP9", header.refreshFrameFlags);
        boolean sameSize = (header.frameWidth == this.lastWidth) && (header.frameHeight == this.lastHeight);
        frame.initialProbabilities = ParsedState.replace(null, probabilities);
        frame.savedProbabilities = null;
        if (header.refreshFrameContext) {
            frame.savedProbabilities = this.probabilityPool.acquire();
            this.frameContexts[header.frameContextIdx] = ParsedState.replace(probabilities, frame.savedProbabilities);
        }
        this.advanceMotionVectors(frame, sameSize);
        this.advanceSegmentIds(frame, sameSize);
        frame.afterKeyFrame = this.lastKeyFrame;
        this.lastWidth = header.frameWidth;
        this.lastHeight = header.frameHeight;
        this.lastShowFrame = header.showFrame;
        this.lastKeyFrame = header.keyFrame;
    }

    private void advanceMotionVectors(DecodingFrame frame, boolean sameSize) {
        FrameHeader header = frame.header;
        // UsePrevFrameMvs
        boolean usePrevious = !header.isIndependent() && sameSize && this.lastShowFrame;
        frame.previousMotionVectors = ParsedState.replace(null, usePrevious ? this.motionVectors : null);
        frame.motionVectors = header.frameIsIntra ? null : this.motionVectorPool.acquire();
        this.motionVectors = ParsedState.replace(this.motionVectors, frame.motionVectors);
    }

    /**
     * Frames with segmentation that don't update the map keep the segment ids of the last map, so they just hand on the old object. Frames without segmentation don't change it either.
     */
    private void advanceSegmentIds(DecodingFrame frame, boolean sameSize) {
        FrameHeader header = frame.header;
        if (header.isIndependent() || !sameSize) this.segmentIds = ParsedState.replace(this.segmentIds, null);
        boolean usePrevious = header.segmentationEnabled && (!header.segmentationUpdateMap || header.segmentationTemporalUpdate);
        frame.previousSegmentIds = ParsedState.replace(null, usePrevious ? this.segmentIds : null);
        frame.segmentIds = null;
        if (header.segmentationEnabled && header.segmentationUpdateMap) {
            frame.segmentIds = this.segmentIdPool.acquire();
            this.segmentIds = ParsedState.replace(this.segmentIds, frame.segmentIds);
        }
    }

}
