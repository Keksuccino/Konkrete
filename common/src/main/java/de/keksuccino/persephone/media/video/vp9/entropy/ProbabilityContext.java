package de.keksuccino.persephone.media.video.vp9.entropy;

import de.keksuccino.persephone.media.video.vp9.frame.ParsedState;
import de.keksuccino.persephone.media.video.vp9.frame.StatePool;
import org.jetbrains.annotations.NotNull;

/**
 * A saved set of probabilities that frames start with, one of the four frame contexts of the specification. See {@link Probabilities} for the layout.
 */
public final class ProbabilityContext extends ParsedState {

    /** The default values, which are always ready. */
    public static final ProbabilityContext DEFAULTS = new ProbabilityContext(DefaultProbabilities.create());

    final byte @NotNull [] values;

    public ProbabilityContext(@NotNull StatePool<ProbabilityContext> pool) {
        super(pool);
        this.values = new byte[Probabilities.LENGTH];
    }

    private ProbabilityContext(byte[] values) {
        super(null);
        this.values = values;
    }

}
