package de.keksuccino.persephone.media.video.vp9.entropy;

import org.jetbrains.annotations.NotNull;

/**
 * The probabilities that the tiles of a frame use. The tiles don't change them.
 */
public final class FrameProbabilities {

    /** All probabilities, see {@link Probabilities}. */
    public final byte @NotNull [] values = new byte[Probabilities.LENGTH];

    /**
     * load_probs: starts with saved probabilities. The compressed header changes some of {@link #values} afterwards.
     */
    public void load(@NotNull ProbabilityContext context) {
        System.arraycopy(context.values, 0, this.values, 0, Probabilities.LENGTH);
    }

    /**
     * save_probs. The caller has to publish the context.
     */
    public void save(@NotNull ProbabilityContext context) {
        System.arraycopy(this.values, 0, context.values, 0, Probabilities.LENGTH);
    }

}
