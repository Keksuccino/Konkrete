package de.keksuccino.persephone.media.video.vp9.parse;

import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.header.CompressedHeader;
import org.jetbrains.annotations.NotNull;

/**
 * The contexts of the symbols that tell which reference frames a block uses: is_inter, comp_mode, comp_ref, single_ref_p1 and single_ref_p2 (section 9.3 of the specification). They only depend on the
 * reference frames of the blocks above and on the left, so all of them are in tables, with {@link BlockContexts#referenceIndex()} as index.
 */
final class ReferenceContexts {

    private static final int LAST = Vp9Constants.LAST_FRAME;
    private static final int GOLDEN = Vp9Constants.GOLDEN_FRAME;
    private static final int ALTREF = Vp9Constants.ALTREF_FRAME;

    static final byte[] IS_INTER = new byte[256];
    static final byte[] SINGLE_REF_P1 = new byte[256];
    static final byte[] SINGLE_REF_P2 = new byte[256];
    /** One table for every fixed reference frame and its sign bias, at {@code CompFixedRef * 2 + sign bias}. */
    private static final byte[][] COMP_MODE = new byte[8][256];
    private static final byte[][] COMP_REF = new byte[8][256];

    static {
        for (int index = 0; index < 256; index++) {
            int above = index & 15;
            int left = index >> 4;
            IS_INTER[index] = (byte) isInter(above, left);
            SINGLE_REF_P1[index] = (byte) singleRefP1(above, left);
            SINGLE_REF_P2[index] = (byte) singleRefP2(above, left);
            for (int fixedRef = LAST; fixedRef <= ALTREF; fixedRef++) {
                for (int signBias = 0; signBias < 2; signBias++) {
                    COMP_MODE[(fixedRef * 2) + signBias][index] = (byte) compMode(above, left, fixedRef);
                    COMP_REF[(fixedRef * 2) + signBias][index] = (byte) compRef(above, left, fixedRef, signBias);
                }
            }
        }
    }

    private ReferenceContexts() {
    }

    static byte @NotNull [] compMode(@NotNull CompressedHeader header, boolean fixedSignBias) {
        return COMP_MODE[(header.compFixedRef * 2) + (fixedSignBias ? 1 : 0)];
    }

    static byte @NotNull [] compRef(@NotNull CompressedHeader header, boolean fixedSignBias) {
        return COMP_REF[(header.compFixedRef * 2) + (fixedSignBias ? 1 : 0)];
    }

    // The parameters of the following methods are the reference frames of a block like in MotionVectorMap, or BlockContexts.NO_BLOCK

    private static boolean isAvailable(int refs) {
        return refs != BlockContexts.NO_BLOCK;
    }

    private static int first(int refs) {
        return refs & 3;
    }

    private static int second(int refs) {
        return refs >> 2;
    }

    private static boolean isIntra(int refs) {
        return first(refs) == Vp9Constants.INTRA_FRAME;
    }

    private static boolean isSingle(int refs) {
        return second(refs) == 0;
    }

    private static boolean uses(int refs, int refFrame) {
        return (first(refs) == refFrame) || (second(refs) == refFrame);
    }

    private static int isInter(int above, int left) {
        if (isAvailable(above) && isAvailable(left)) return (isIntra(above) && isIntra(left)) ? 3 : (isIntra(above) || isIntra(left)) ? 1 : 0;
        if (!isAvailable(above) && !isAvailable(left)) return 0;
        return isIntra(isAvailable(above) ? above : left) ? 2 : 0;
    }

    private static int compMode(int above, int left, int fixedRef) {
        if (isAvailable(above) && isAvailable(left)) {
            if (isSingle(above) && isSingle(left)) return ((first(above) == fixedRef) != (first(left) == fixedRef)) ? 1 : 0;
            if (isSingle(above)) return ((first(above) == fixedRef) || isIntra(above)) ? 3 : 2;
            if (isSingle(left)) return ((first(left) == fixedRef) || isIntra(left)) ? 3 : 2;
            return 4;
        }
        if (!isAvailable(above) && !isAvailable(left)) return 1;
        int edge = isAvailable(above) ? above : left;
        return !isSingle(edge) ? 3 : (first(edge) == fixedRef) ? 1 : 0;
    }

    private static int compRef(int above, int left, int fixedRef, int fixedSignBias) {
        int varRef0 = (fixedRef == LAST) ? GOLDEN : LAST;
        int varRef1 = (fixedRef == ALTREF) ? GOLDEN : ALTREF;
        // The variable reference frame of blocks with two of them. The fixed one is at the position of its sign bias.
        int variableAbove = (isSingle(above) || (fixedSignBias == 1)) ? first(above) : second(above);
        int variableLeft = (isSingle(left) || (fixedSignBias == 1)) ? first(left) : second(left);
        if (isAvailable(above) && isAvailable(left)) {
            if (isIntra(above) && isIntra(left)) return 2;
            if (isIntra(above) || isIntra(left)) return ((isIntra(above) ? variableLeft : variableAbove) == varRef1) ? 1 : 3;
            if ((variableAbove == variableLeft) && (variableAbove == varRef1)) return 0;
            if (isSingle(above) && isSingle(left)) {
                if (((variableAbove == fixedRef) && (variableLeft == varRef0)) || ((variableLeft == fixedRef) && (variableAbove == varRef0))) return 4;
                return (variableAbove == variableLeft) ? 3 : 1;
            }
            if (isSingle(above) || isSingle(left)) {
                int compound = isSingle(left) ? variableAbove : variableLeft;
                int single = isSingle(above) ? variableAbove : variableLeft;
                return (compound == varRef1) ? 1 : (single == varRef1) ? 2 : 4;
            }
            return (variableAbove == variableLeft) ? 4 : 2;
        }
        if (!isAvailable(above) && !isAvailable(left)) return 2;
        int edge = isAvailable(above) ? above : left;
        if (isIntra(edge)) return 2;
        if ((isAvailable(above) ? variableAbove : variableLeft) == varRef1) return 0;
        return isSingle(edge) ? 3 : 4;
    }

    private static int singleRefP1(int above, int left) {
        if (isAvailable(above) && isAvailable(left)) {
            if (isIntra(above) && isIntra(left)) return 2;
            if (isIntra(above) || isIntra(left)) return singleRefP1(isIntra(above) ? left : above);
            if (!isSingle(above) && !isSingle(left)) return (uses(above, LAST) || uses(left, LAST)) ? 2 : 1;
            if (!isSingle(above) || !isSingle(left)) {
                int single = isSingle(above) ? above : left;
                int compound = isSingle(above) ? left : above;
                return ((first(single) == LAST) ? 3 : 0) + (uses(compound, LAST) ? 1 : 0);
            }
            return ((first(above) == LAST) ? 2 : 0) + ((first(left) == LAST) ? 2 : 0);
        }
        if (!isAvailable(above) && !isAvailable(left)) return 2;
        int edge = isAvailable(above) ? above : left;
        return isIntra(edge) ? 2 : singleRefP1(edge);
    }

    /**
     * If only one of the neighbors is an inter block.
     */
    private static int singleRefP1(int inter) {
        if (isSingle(inter)) return (first(inter) == LAST) ? 4 : 0;
        return uses(inter, LAST) ? 2 : 1;
    }

    private static int singleRefP2(int above, int left) {
        if (isAvailable(above) && isAvailable(left)) {
            if (isIntra(above) && isIntra(left)) return 2;
            if (isIntra(above) || isIntra(left)) {
                int edge = isIntra(above) ? left : above;
                if (!isSingle(edge)) return uses(edge, GOLDEN) ? 3 : 1;
                return (first(edge) == LAST) ? 3 : (first(edge) == GOLDEN) ? 4 : 0;
            }
            if (!isSingle(above) && !isSingle(left)) return (above != left) ? 2 : uses(above, GOLDEN) ? 3 : 0;
            if (!isSingle(above) || !isSingle(left)) {
                int single = first(isSingle(above) ? above : left);
                int golden = uses(isSingle(above) ? left : above, GOLDEN) ? 1 : 0;
                return (single == GOLDEN) ? (3 + golden) : (single == ALTREF) ? golden : (1 + (2 * golden));
            }
            if ((first(above) == LAST) && (first(left) == LAST)) return 3;
            if ((first(above) == LAST) || (first(left) == LAST)) return (first((first(above) == LAST) ? left : above) == GOLDEN) ? 4 : 0;
            return ((first(above) == GOLDEN) ? 2 : 0) + ((first(left) == GOLDEN) ? 2 : 0);
        }
        if (!isAvailable(above) && !isAvailable(left)) return 2;
        int edge = isAvailable(above) ? above : left;
        if (isIntra(edge) || (isSingle(edge) && (first(edge) == LAST))) return 2;
        if (isSingle(edge)) return (first(edge) == GOLDEN) ? 4 : 0;
        return uses(edge, GOLDEN) ? 3 : 0;
    }

}
