package de.keksuccino.persephone.media.video.decoder;

/**
 * How much quality a {@link VideoDecoder} gives up to be faster.
 */
public enum Degradation {

    /** Decode everything exactly like the specification of the codec says. */
    NONE(false, false),
    /**
     * For pictures that nobody gets to see, like the ones between a key frame and the position to jump to. Frames that aren't used as reference don't get decoded, so they don't get returned as pictures. All others stay
     * exact, so this never changes the pictures that come later.
     */
    NOT_SHOWN(false, true),
    /**
     * Leave out loop filters where nobody notices it. That's always the case for frames that aren't used as reference. In AV1, most of the other frames only live for a short time too, because they fill the gaps between frames
     * that are far away from each other. The pictures aren't exact anymore then, see {@link de.keksuccino.persephone.media.video.decoder.frame.VideoFrame#exact}, but the errors stay small and don't add up. VP9 and VP8
     * use every frame for the next one, so there it's only for frames that aren't used as reference.
     */
    SKIP_FILTERS(true, false),
    /** Like {@link #SKIP_FILTERS}, and frames that aren't used as reference don't get decoded at all. They don't get returned as pictures then. */
    SKIP_FRAMES(true, true);

    private final boolean skippingFilters;
    private final boolean skippingFrames;

    Degradation(boolean skippingFilters, boolean skippingFrames) {
        this.skippingFilters = skippingFilters;
        this.skippingFrames = skippingFrames;
    }

    /**
     * If loop filters may be missing.
     */
    public boolean isSkippingFilters() {
        return this.skippingFilters;
    }

    /**
     * If frames may be missing that aren't used as reference.
     */
    public boolean isSkippingFrames() {
        return this.skippingFrames;
    }

}
