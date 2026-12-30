package de.keksuccino.persephone.media.video.vp9.entropy;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Counts how often every symbol was read with every context (section 9.3.4 of the specification), for the adaptation of the probabilities after the frame. The contexts are the ones of
 * {@link Probabilities}, but a table has one entry per symbol instead of one per probability.
 */
public final class SymbolCounts {

    /** 10 symbols, contexts [4]. */
    public static final int Y_MODE = 0;
    /** 10 symbols, contexts [10]. */
    public static final int UV_MODE = 40;
    /** 4 symbols, contexts [16]. */
    public static final int PARTITION = 140;
    /** 3 symbols, contexts [4]. */
    public static final int INTERP_FILTER = 204;
    /** 4 symbols, contexts [7]. */
    public static final int INTER_MODE = 216;
    /** 2 symbols, contexts [4]. */
    public static final int IS_INTER = 244;
    /** 2 symbols, contexts [5]. */
    public static final int COMP_MODE = 252;
    /** 2 symbols, contexts [5][2]. */
    public static final int SINGLE_REF = 262;
    /** 2 symbols, contexts [5]. */
    public static final int COMP_REF = 282;
    /** 2 symbols, contexts [2]. */
    public static final int TX_8X8 = 292;
    /** 3 symbols, contexts [2]. */
    public static final int TX_16X16 = 296;
    /** 4 symbols, contexts [2]. */
    public static final int TX_32X32 = 302;
    /** 2 symbols, contexts [3]. */
    public static final int SKIP = 310;
    /** 4 symbols. */
    public static final int MV_JOINT = 316;

    // Components of motion vectors, like in Probabilities
    /** The two components of motion vectors. {@link Probabilities#MV_COMPONENTS} explains their parts. All MV constants below are relative to a component here too. */
    public static final int MV_COMPONENTS = 320;
    /** Number of counts per component. */
    public static final int MV_COMPONENT_SIZE = 51;
    /** 2 symbols. Relative to the component. */
    public static final int MV_SIGN = 0;
    /** 11 symbols. Relative to the component. */
    public static final int MV_CLASS = 2;
    /** 2 symbols. Relative to the component. */
    public static final int MV_CLASS0_BIT = 13;
    /** 2 symbols, contexts [number of the bit, 0 to 9]. Relative to the component. */
    public static final int MV_BITS = 15;
    /** 4 symbols, contexts [mv_class0_bit]. Relative to the component. */
    public static final int MV_CLASS0_FR = 35;
    /** 4 symbols. Relative to the component. */
    public static final int MV_FR = 43;
    /** 2 symbols. Relative to the component. */
    public static final int MV_CLASS0_HP = 47;
    /** 2 symbols. Relative to the component. */
    public static final int MV_HP = 49;

    private static final int LENGTH = MV_COMPONENTS + (2 * MV_COMPONENT_SIZE);

    // Entries of a context in the array of the coefficients
    static final int ZERO_TOKEN = 0;
    static final int ONE_TOKEN = 1;
    /** All tokens above ONE_TOKEN. */
    static final int TWO_TOKEN = 2;
    /** more_coefs was 0. Only together with {@link #CHECKED}. */
    static final int NO_MORE_COEFS = 3;
    /** Not a count: {@link CoefficientReader} has the three probabilities of the context here, right next to the counts that it changes. The first one is in the lowest bits. */
    static final int PROBABILITIES = 3;
    /** Gets added to the number of the token if more_coefs got read right before it. That's not the case after a ZERO_TOKEN. */
    static final int CHECKED = 4;
    static final int COEFFICIENT_SHIFT = 3;

    /** The counts of everything except for coefficients, at the indexes of the constants above. */
    public final int @NotNull [] values = new int[LENGTH];
    /** 8 entries for every context of {@link Probabilities#COEFFICIENTS}, at {@code context << COEFFICIENT_SHIFT}. */
    final int @NotNull [] coefficients = new int[Probabilities.COEFFICIENT_CONTEXTS << COEFFICIENT_SHIFT];

    /**
     * Sets all counts to 0 (clear_counts). This also deletes the probabilities that {@link CoefficientReader#startTile} stores in here, so always call it before that method.
     */
    public void clear() {
        Arrays.fill(this.values, 0);
        Arrays.fill(this.coefficients, 0);
    }

    /**
     * Adds the counts of a tile to the ones of the frame. Several threads can do that at the same time.
     */
    public synchronized void add(@NotNull SymbolCounts tile) {
        add(this.values, tile.values);
        add(this.coefficients, tile.coefficients);
    }

    private static void add(int[] target, int[] source) {
        for (int i = 0; i < target.length; i++) {
            target[i] += source[i];
        }
    }

}
