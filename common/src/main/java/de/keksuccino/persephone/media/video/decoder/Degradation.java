package de.keksuccino.persephone.media.video.decoder;

/**
 * How much quality a {@link VideoDecoder} gives up to be faster.
 */
public enum Degradation {

    /** Decode everything exactly like the specification of the codec says. */
    NONE,
    /** Leave out loop filters for frames that aren't used as reference. AV1 keeps its deblocking filter, because it has others that need more time. VP9 and VP8 only have a single one. */
    SKIP_FILTERS,
    /** Don't decode frames that aren't used as reference at all. They don't get returned as pictures then. */
    SKIP_FRAMES

}
