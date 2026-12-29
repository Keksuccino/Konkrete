package de.keksuccino.persephone.media.video.vp9.entropy;

/**
 * The binary trees of the symbols with more than two values (section 9.3.1 of the specification), in the format of {@link de.keksuccino.persephone.media.video.vpx.BoolDecoder#tree}. Two symbols are
 * missing here: the transform size, which {@link de.keksuccino.persephone.media.video.vp9.parse.TileParser} reads in a loop, and the tokens, which {@link CoefficientReader} has its own tree for.
 */
public final class SymbolTrees {

    public static final byte[] INTRA_MODE = {0, 2, -9, 4, -1, 6, 8, 12, -2, 10, -4, -5, -3, 14, -8, 16, -6, -7};
    public static final byte[] PARTITION = {0, 2, -1, 4, -2, -3};
    /** The symbols are the inter modes minus NEARESTMV. */
    public static final byte[] INTER_MODE = {-2, 2, 0, 4, -1, -3};
    public static final byte[] INTERP_FILTER = {0, 2, -1, -2};
    public static final byte[] SEGMENT_ID = {2, 4, 6, 8, 10, 12, 0, -1, -2, -3, -4, -5, -6, -7};
    public static final byte[] MV_JOINT = {0, 2, -1, 4, -2, -3};
    public static final byte[] MV_CLASS = {0, 2, -1, 4, 6, 8, -2, -3, 10, 12, -4, -5, -6, 14, 16, 18, -7, -8, -9, -10};
    public static final byte[] MV_FR = {0, 2, -1, 4, -2, -3};

    private SymbolTrees() {
    }

}
