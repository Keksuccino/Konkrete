package de.keksuccino.persephone.media.video.vp9.entropy;

import org.jetbrains.annotations.NotNull;

/**
 * Moves probabilities towards what the frame really contained (section 8.4 of the specification). The new values depend on the counts and on the probabilities that the frame started with, not on
 * the ones that its compressed header set.
 */
public final class ProbabilityAdaptation {

    /**
     * How much the counts matter for everything except for coefficients, out of 256, with the number of counted symbols as index. All higher numbers use the last entry (count_to_update_factor:
     * MODE_MV_MAX_UPDATE_FACTOR * count / COUNT_SAT).
     */
    private static final int[] MODE_FACTORS = {0, 6, 12, 19, 25, 32, 38, 44, 51, 57, 64, 70, 76, 83, 89, 96, 102, 108, 115, 121, 128};
    private static final int COEF_COUNT_SAT = 24;
    private static final int COEF_MAX_UPDATE_FACTOR = 112;
    private static final int COEF_MAX_UPDATE_FACTOR_AFTER_KEY = 128;

    private final byte[] previous;
    private final byte[] target;
    private final SymbolCounts counts;

    /**
     * @param previous The probabilities that the frame started with.
     * @param target Has the probabilities of the frame, and gets the new ones. All that don't get adapted stay the way they are.
     */
    public ProbabilityAdaptation(@NotNull ProbabilityContext previous, @NotNull ProbabilityContext target, @NotNull SymbolCounts counts) {
        this.previous = previous.values;
        this.target = target.values;
        this.counts = counts;
    }

    /**
     * Adapts the probabilities of the coefficients (the coefficient probability adaptation process).
     *
     * @param afterKeyFrame If the frame isn't intra, and the frame before it was a key frame. The counts matter more then.
     */
    public void adaptCoefficients(boolean afterKeyFrame) {
        int maxFactor = afterKeyFrame ? COEF_MAX_UPDATE_FACTOR_AFTER_KEY : COEF_MAX_UPDATE_FACTOR;
        int[] counts = this.counts.coefficients;
        for (int context = 0; context < Probabilities.COEFFICIENT_CONTEXTS; context++) {
            int index = context << SymbolCounts.COEFFICIENT_SHIFT;
            int checked = index + SymbolCounts.CHECKED;
            int zero = counts[index + SymbolCounts.ZERO_TOKEN] + counts[checked + SymbolCounts.ZERO_TOKEN];
            int one = counts[index + SymbolCounts.ONE_TOKEN] + counts[checked + SymbolCounts.ONE_TOKEN];
            int two = counts[index + SymbolCounts.TWO_TOKEN] + counts[checked + SymbolCounts.TWO_TOKEN];
            int moreCoefs = counts[checked + SymbolCounts.ZERO_TOKEN] + counts[checked + SymbolCounts.ONE_TOKEN] + counts[checked + SymbolCounts.TWO_TOKEN];
            int probability = Probabilities.COEFFICIENTS + (context * 3);
            this.mergeCoefficient(probability, counts[checked + SymbolCounts.NO_MORE_COEFS], moreCoefs, maxFactor);
            this.mergeCoefficient(probability + 1, zero, one + two, maxFactor);
            this.mergeCoefficient(probability + 2, one, two, maxFactor);
        }
    }

    private void mergeCoefficient(int index, int count0, int count1, int maxFactor) {
        this.merge(index, count0, count1, (maxFactor * Math.min(count0 + count1, COEF_COUNT_SAT)) / COEF_COUNT_SAT);
    }

    /**
     * Adapts all other probabilities (the non coefficient probability adaptation process), only for frames that aren't intra.
     *
     * @param interpFilter If the blocks have their own interpolation filters (interp_filter is SWITCHABLE).
     * @param txSize If the blocks have their own transform sizes (tx_mode is TX_MODE_SELECT).
     * @param highPrecision If the motion vectors can have 1/8 pixels (allow_high_precision_mv).
     */
    public void adaptOthers(boolean interpFilter, boolean txSize, boolean highPrecision) {
        this.adaptBits(Probabilities.IS_INTER, SymbolCounts.IS_INTER, 4);
        this.adaptBits(Probabilities.COMP_MODE, SymbolCounts.COMP_MODE, 5);
        this.adaptBits(Probabilities.COMP_REF, SymbolCounts.COMP_REF, 5);
        this.adaptBits(Probabilities.SINGLE_REF, SymbolCounts.SINGLE_REF, 10);
        this.adaptTrees(SymbolTrees.INTER_MODE, Probabilities.INTER_MODE, SymbolCounts.INTER_MODE, 7);
        this.adaptTrees(SymbolTrees.INTRA_MODE, Probabilities.Y_MODE, SymbolCounts.Y_MODE, 4);
        this.adaptTrees(SymbolTrees.INTRA_MODE, Probabilities.UV_MODE, SymbolCounts.UV_MODE, 10);
        this.adaptTrees(SymbolTrees.PARTITION, Probabilities.PARTITION, SymbolCounts.PARTITION, 16);
        this.adaptBits(Probabilities.SKIP, SymbolCounts.SKIP, 3);
        if (interpFilter) this.adaptTrees(SymbolTrees.INTERP_FILTER, Probabilities.INTERP_FILTER, SymbolCounts.INTERP_FILTER, 4);
        if (txSize) this.adaptTxSizes();
        this.adaptMotionVectors(highPrecision);
    }

    /**
     * Every probability of tx_size decides between one size and all larger ones.
     */
    private void adaptTxSizes() {
        this.adaptBits(Probabilities.TX_8X8, SymbolCounts.TX_8X8, 2);
        int[] counts = this.counts.values;
        for (int context = 0; context < 2; context++) {
            int count = SymbolCounts.TX_16X16 + (context * 3);
            int probability = Probabilities.TX_16X16 + (context * 2);
            this.mergeMode(probability, counts[count], counts[count + 1] + counts[count + 2]);
            this.mergeMode(probability + 1, counts[count + 1], counts[count + 2]);
            count = SymbolCounts.TX_32X32 + (context * 4);
            probability = Probabilities.TX_32X32 + (context * 3);
            this.mergeMode(probability, counts[count], counts[count + 1] + counts[count + 2] + counts[count + 3]);
            this.mergeMode(probability + 1, counts[count + 1], counts[count + 2] + counts[count + 3]);
            this.mergeMode(probability + 2, counts[count + 2], counts[count + 3]);
        }
    }

    private void adaptMotionVectors(boolean highPrecision) {
        this.adaptTrees(SymbolTrees.MV_JOINT, Probabilities.MV_JOINT, SymbolCounts.MV_JOINT, 1);
        for (int component = 0; component < 2; component++) {
            int probability = Probabilities.MV_COMPONENTS + (component * Probabilities.MV_COMPONENT_SIZE);
            int count = SymbolCounts.MV_COMPONENTS + (component * SymbolCounts.MV_COMPONENT_SIZE);
            this.adaptBits(probability + Probabilities.MV_SIGN, count + SymbolCounts.MV_SIGN, 1);
            this.adaptTrees(SymbolTrees.MV_CLASS, probability + Probabilities.MV_CLASS, count + SymbolCounts.MV_CLASS, 1);
            this.adaptBits(probability + Probabilities.MV_CLASS0_BIT, count + SymbolCounts.MV_CLASS0_BIT, 1);
            this.adaptBits(probability + Probabilities.MV_BITS, count + SymbolCounts.MV_BITS, 10);
            this.adaptTrees(SymbolTrees.MV_FR, probability + Probabilities.MV_CLASS0_FR, count + SymbolCounts.MV_CLASS0_FR, 2);
            this.adaptTrees(SymbolTrees.MV_FR, probability + Probabilities.MV_FR, count + SymbolCounts.MV_FR, 1);
            if (highPrecision) {
                this.adaptBits(probability + Probabilities.MV_CLASS0_HP, count + SymbolCounts.MV_CLASS0_HP, 1);
                this.adaptBits(probability + Probabilities.MV_HP, count + SymbolCounts.MV_HP, 1);
            }
        }
    }

    private void adaptBits(int probabilities, int counts, int contexts) {
        for (int i = 0; i < contexts; i++) {
            this.mergeMode(probabilities + i, this.counts.values[counts + (i * 2)], this.counts.values[counts + (i * 2) + 1]);
        }
    }

    private void adaptTrees(byte[] tree, int probabilities, int counts, int contexts) {
        int nodes = tree.length >> 1;
        for (int i = 0; i < contexts; i++) {
            this.adaptTree(tree, 0, probabilities + (i * nodes), counts + (i * (nodes + 1)));
        }
    }

    /**
     * Adapts the probability of a node of a tree and of all nodes below it.
     *
     * @return How often the node was reached.
     */
    private int adaptTree(byte[] tree, int node, int probabilities, int counts) {
        int count0 = (tree[node] > 0) ? this.adaptTree(tree, tree[node], probabilities, counts) : this.counts.values[counts - tree[node]];
        int count1 = (tree[node + 1] > 0) ? this.adaptTree(tree, tree[node + 1], probabilities, counts) : this.counts.values[counts - tree[node + 1]];
        this.mergeMode(probabilities + (node >> 1), count0, count1);
        return count0 + count1;
    }

    private void mergeMode(int index, int count0, int count1) {
        this.merge(index, count0, count1, MODE_FACTORS[Math.min(count0 + count1, MODE_FACTORS.length - 1)]);
    }

    /**
     * Calculates a new probability (merge_prob): the average of the one that the frame started with, and of how often the decision really was 0 in the frame. The counts of a frame are always far
     * below the limit where the calculation needs 64 bits, except for the multiplication by 256.
     *
     * @param count0 How often the decision was 0.
     * @param count1 How often it was 1.
     * @param factor How much the counts matter for the average, out of 256. It gets larger with the number of counts, and is 0 without any.
     */
    private void merge(int index, int count0, int count1, int factor) {
        int total = count0 + count1;
        int probability = 128;
        if (total != 0) probability = Math.max(1, Math.min(255, (int) (((count0 * 256L) + (total >> 1)) / total)));
        this.target[index] = (byte) ((((this.previous[index] & 0xFF) * (256 - factor)) + (probability * factor) + 128) >> 8);
    }

}
