package de.keksuccino.persephone.media.video.vp9.entropy;

/**
 * Where every adaptive probability of the VP9 specification lives inside the array of a {@link ProbabilityContext}. All of them are unsigned bytes from 1 to 255.<br>
 * For every table there is the index of its first probability. A table with N probabilities per symbol and the contexts {@code [A][B]} has the first probability for the contexts {@code a} and
 * {@code b} at {@code TABLE + (a * B + b) * N}.
 */
public final class Probabilities {

    /** default_intra_mode of inter frames and sub_intra_mode: 9 probabilities, contexts [size group 0 to 3]. */
    public static final int Y_MODE = 0;
    /** uv_mode: 9 probabilities, contexts [y_mode]. */
    public static final int UV_MODE = 36;
    /** partition: 3 probabilities, contexts [16]. */
    public static final int PARTITION = 126;
    /** interp_filter: 2 probabilities, contexts [4]. */
    public static final int INTERP_FILTER = 174;
    /** inter_mode: 3 probabilities, contexts [7]. */
    public static final int INTER_MODE = 182;
    /** is_inter: contexts [4]. */
    public static final int IS_INTER = 203;
    /** comp_mode: contexts [5]. */
    public static final int COMP_MODE = 207;
    /** single_ref_p1 and single_ref_p2: contexts [5][2]. */
    public static final int SINGLE_REF = 212;
    /** comp_ref: contexts [5]. */
    public static final int COMP_REF = 222;
    /** tx_size with a maximum of TX_8X8: 1 probability, contexts [2]. */
    public static final int TX_8X8 = 227;
    /** tx_size with a maximum of TX_16X16: 2 probabilities, contexts [2]. */
    public static final int TX_16X16 = 229;
    /** tx_size with a maximum of TX_32X32: 3 probabilities, contexts [2]. */
    public static final int TX_32X32 = 233;
    /** skip: contexts [3]. */
    public static final int SKIP = 239;
    /** mv_joint: 3 probabilities. */
    public static final int MV_JOINT = 242;

    // Components of motion vectors: MV_COMPONENTS + (component * MV_COMPONENT_SIZE) + the index of the table. The first component is the row.
    public static final int MV_COMPONENTS = 245;
    public static final int MV_COMPONENT_SIZE = 33;
    public static final int MV_SIGN = 0;
    /** 10 probabilities. */
    public static final int MV_CLASS = 1;
    public static final int MV_CLASS0_BIT = 11;
    /** Contexts [number of the bit, 0 to 9]. */
    public static final int MV_BITS = 12;
    /** 3 probabilities, contexts [mv_class0_bit]. */
    public static final int MV_CLASS0_FR = 22;
    /** 3 probabilities. */
    public static final int MV_FR = 28;
    public static final int MV_CLASS0_HP = 31;
    public static final int MV_HP = 32;

    /** more_coefs and token: 3 probabilities, contexts [transform size][luma or chroma][intra or inter][band][6]. Band 0 only uses the first 3 of its 6 contexts. */
    public static final int COEFFICIENTS = 311;
    /** Number of contexts of {@link #COEFFICIENTS}. */
    public static final int COEFFICIENT_CONTEXTS = 4 * 2 * 2 * 6 * 6;
    /** Contexts per band, and per combination of transform size, plane type and reference type. */
    static final int CONTEXTS_PER_BAND = 6;
    static final int CONTEXTS_PER_TABLE = 6 * 6;

    public static final int LENGTH = COEFFICIENTS + (COEFFICIENT_CONTEXTS * 3);

    private Probabilities() {
    }

}
