package de.keksuccino.persephone.media.video.vp9.entropy;

import org.jetbrains.annotations.NotNull;

/**
 * The probabilities that the tiles of a frame use. The tiles don't change them.
 */
public final class FrameProbabilities {

    /** All probabilities, see {@link Probabilities}. */
    public final byte @NotNull [] values = new byte[Probabilities.LENGTH];

    /**
     * Copies the saved probabilities that the frame starts with (load_probs). The compressed header changes some of {@link #values} afterwards.
     */
    public void load(@NotNull ProbabilityContext context) {
        System.arraycopy(context.values, 0, this.values, 0, Probabilities.LENGTH);
    }

    /**
     * Copies the probabilities into a saved set, which later frames can start with (save_probs). The caller has to call {@link ProbabilityContext#finish()} once the content is final, so after the
     * adaptation if there is one. Without that call, the frames that need the set can't get decoded.
     */
    public void save(@NotNull ProbabilityContext context) {
        System.arraycopy(this.values, 0, context.values, 0, Probabilities.LENGTH);
    }

}
