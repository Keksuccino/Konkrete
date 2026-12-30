package de.keksuccino.persephone.media.video.vp9.entropy;

/**
 * Where every adaptive probability of the VP9 specification lives inside the array of a {@link ProbabilityContext}. All of them are unsigned bytes from 1 to 255.<br>
 * For every table there is the index of its first probability. A table with N probabilities per symbol and the contexts {@code [A][B]} has the first probability for the contexts {@code a} and
 * {@code b} at {@code TABLE + (a * B + b) * N}.
 */
public final class Probabilities {

    /** intra_mode and sub_intra_mode, the luma modes of intra blocks in frames that aren't intra: 9 probabilities, contexts [size group 0 to 3]. */
    public static final int Y_MODE = 0;
    /** uv_mode, the chroma mode of intra blocks: 9 probabilities, contexts [y_mode]. */
    public static final int UV_MODE = 36;
    /** partition, how a square gets split into blocks: 3 probabilities, contexts [16]. */
    public static final int PARTITION = 126;
    /** interp_filter, the filter for motion vectors that point between pixels: 2 probabilities, contexts [4]. */
    public static final int INTERP_FILTER = 174;
    /** inter_mode, where the motion vector of a block comes from: 3 probabilities, contexts [7]. */
    public static final int INTER_MODE = 182;
    /** is_inter, if it's an inter block: contexts [4]. */
    public static final int IS_INTER = 203;
    /** comp_mode, if a block uses two reference frames: contexts [5]. */
    public static final int COMP_MODE = 207;
    /** single_ref_p1 and single_ref_p2, the reference frame of blocks with only one: contexts [5][2]. */
    public static final int SINGLE_REF = 212;
    /** comp_ref, the variable reference frame of blocks with two of them: contexts [5]. */
    public static final int COMP_REF = 222;
    /** tx_size with a maximum of TX_8X8: 1 probability, contexts [2]. */
    public static final int TX_8X8 = 227;
    /** tx_size with a maximum of TX_16X16: 2 probabilities, contexts [2]. */
    public static final int TX_16X16 = 229;
    /** tx_size with a maximum of TX_32X32: 3 probabilities, contexts [2]. */
    public static final int TX_32X32 = 233;
    /** skip, if a block has no coefficients: contexts [3]. */
    public static final int SKIP = 239;
    /** mv_joint, which components of a motion vector are different from the prediction: 3 probabilities. */
    public static final int MV_JOINT = 242;

    // Components of motion vectors: MV_COMPONENTS + (component * MV_COMPONENT_SIZE) + the index of the table. The first component is the row.
    /**
     * The two components of motion vectors, first the row and then the column. All MV constants below are relative to a component, so the first probability of a table is at
     * {@code MV_COMPONENTS + component * MV_COMPONENT_SIZE + MV_CLASS}, for example.<br><br>
     *
     * A component is the difference to the prediction in one direction. It's stored as a sign, a class, whole pixels, 1/4 pixels and 1/8 pixels. The class is the range of the number: class 0 has
     * everything up to 2 pixels, and every other class goes up to twice as many pixels as the one before.
     */
    public static final int MV_COMPONENTS = 245;
    /** Number of probabilities per component. */
    public static final int MV_COMPONENT_SIZE = 33;
    /** The sign: 1 probability. Relative to the component. */
    public static final int MV_SIGN = 0;
    /** The class: 10 probabilities. Relative to the component. */
    public static final int MV_CLASS = 1;
    /** The whole pixels of class 0, which are a single bit: 1 probability. Relative to the component. */
    public static final int MV_CLASS0_BIT = 11;
    /** The bits of the whole pixels of all other classes: contexts [number of the bit, 0 to 9]. Relative to the component. */
    public static final int MV_BITS = 12;
    /** The 1/4 pixels of class 0: 3 probabilities, contexts [mv_class0_bit]. Relative to the component. */
    public static final int MV_CLASS0_FR = 22;
    /** The 1/4 pixels of all other classes: 3 probabilities. Relative to the component. */
    public static final int MV_FR = 28;
    /** The last bit for 1/8 pixels of class 0 (high precision): 1 probability. Relative to the component. */
    public static final int MV_CLASS0_HP = 31;
    /** The last bit for 1/8 pixels of all other classes (high precision): 1 probability. Relative to the component. */
    public static final int MV_HP = 32;

    /**
     * more_coefs and token: 3 probabilities, contexts [transform size][luma or chroma][intra or inter][band][6]. They are for the decisions if there are more coefficients, if the coefficient isn't 0,
     * and if it's larger than 1. The probabilities for larger ones depend on the third one, see {@link CoefficientReader}.<br><br>
     *
     * A band is a range of positions in the scan order, see {@link ScanTables}. Band 0 only uses the first 3 of its 6 contexts.
     */
    public static final int COEFFICIENTS = 311;
    /** Number of contexts of {@link #COEFFICIENTS}. */
    public static final int COEFFICIENT_CONTEXTS = 4 * 2 * 2 * 6 * 6;
    /** Contexts per band, and per combination of transform size, plane type and reference type. */
    static final int CONTEXTS_PER_BAND = 6;
    static final int CONTEXTS_PER_TABLE = 6 * 6;

    /** Number of all probabilities. */
    public static final int LENGTH = COEFFICIENTS + (COEFFICIENT_CONTEXTS * 3);

    private Probabilities() {
    }

}
