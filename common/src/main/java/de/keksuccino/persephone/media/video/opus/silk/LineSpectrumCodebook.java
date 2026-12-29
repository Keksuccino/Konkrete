package de.keksuccino.persephone.media.video.opus.silk;

import de.keksuccino.persephone.media.video.opus.FrequencyTable;
import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * Reads the normalized line spectral frequencies of a frame (LSFs, sections 4.2.7.5.1 to 4.2.7.5.4). They are rising numbers from 0 to 32767 (Q15) that describe the short-term prediction
 * filter.<br><br>
 *
 * Stage 1 is the index of a rough vector for all of them, stage 2 has a correction for every single one.
 */
final class LineSpectrumCodebook {

    /** The largest number of LSFs. */
    static final int MAX_ORDER = 16;
    static final LineSpectrumCodebook NARROW = new LineSpectrumCodebook(LineSpectrumTables.STAGE_1_NARROW, LineSpectrumTables.CODEBOOK_NARROW, LineSpectrumTables.STAGE_2_NARROW, LineSpectrumTables.STAGE_2_SELECTION_NARROW, LineSpectrumTables.PREDICTION_WEIGHTS_NARROW, LineSpectrumTables.PREDICTION_SELECTION_NARROW, 11796, LineSpectrumTables.MIN_SPACING_NARROW);
    static final LineSpectrumCodebook WIDE = new LineSpectrumCodebook(LineSpectrumTables.STAGE_1_WIDE, LineSpectrumTables.CODEBOOK_WIDE, LineSpectrumTables.STAGE_2_WIDE, LineSpectrumTables.STAGE_2_SELECTION_WIDE, LineSpectrumTables.PREDICTION_WEIGHTS_WIDE, LineSpectrumTables.PREDICTION_SELECTION_WIDE, 9830, LineSpectrumTables.MIN_SPACING_WIDE);

    /** The indices of stage 2 are stored with this offset. The first and the last value mean that there is more. */
    private static final int STAGE_2_OFFSET = 4;
    private static final int MAX_STABILIZATION_ROUNDS = 20;

    /** d_LPC, the number of LSFs, which is also the length of the prediction filter: 10 or 16. */
    final int order;
    private final FrequencyTable[] stage1;
    /** For every index of stage 1 and every coefficient: the probabilities in stage 2. */
    private final FrequencyTable[][] stage2;
    /** For every index of stage 1 and every coefficient except for the last one: the weight for the prediction from the next coefficient (Q8). */
    private final int[][] predictionWeights;
    /** For every index of stage 1: the rough vector (Q8). */
    private final int[][] vectors;
    /** For every index of stage 1 and every coefficient: the divisor for the corrections of stage 2 (Q9). */
    private final int[][] divisors;
    /** The size of one step in stage 2 (Q16). */
    private final int step;
    /** The smallest allowed difference between an LSF and the one before it (Q15). The last value is for the end of the range. */
    private final int[] minSpacing;

    private LineSpectrumCodebook(@NotNull FrequencyTable @NotNull [] stage1, int @NotNull [] @NotNull [] vectors, @NotNull FrequencyTable @NotNull [] stage2, @NotNull String @NotNull [] stage2Selection, int @NotNull [] @NotNull [] predictionWeights, @NotNull String @NotNull [] predictionSelection, int step, int @NotNull [] minSpacing) {
        this.order = vectors[0].length;
        this.stage1 = stage1;
        this.vectors = vectors;
        this.step = step;
        this.minSpacing = minSpacing;
        this.stage2 = new FrequencyTable[vectors.length][this.order];
        this.predictionWeights = new int[vectors.length][this.order - 1];
        this.divisors = new int[vectors.length][];
        // The letters of the tables go on from the narrow to the wide codebooks
        char firstCodebook = (this.order == MAX_ORDER) ? 'i' : 'a';
        char firstList = (this.order == MAX_ORDER) ? 'C' : 'A';
        for (int index = 0; index < vectors.length; index++) {
            for (int i = 0; i < this.order; i++) this.stage2[index][i] = stage2[stage2Selection[index].charAt(i) - firstCodebook];
            for (int i = 0; i < (this.order - 1); i++) this.predictionWeights[index][i] = predictionWeights[predictionSelection[index].charAt(i) - firstList][i];
            this.divisors[index] = createDivisors(vectors[index]);
        }
    }

    /**
     * The weights of section 4.2.7.5.3. Frequencies that are close to each other need more precise corrections.
     */
    private static int @NotNull [] createDivisors(int @NotNull [] vector) {
        int[] divisors = new int[vector.length];
        for (int i = 0; i < vector.length; i++) {
            int previous = (i > 0) ? vector[i - 1] : 0;
            int next = (i < (vector.length - 1)) ? vector[i + 1] : 256;
            int square = ((1024 / (vector[i] - previous)) + (1024 / (next - vector[i]))) << 16;
            int bits = 32 - Integer.numberOfLeadingZeros(square);
            int fraction = (square >> (bits - 8)) & 127;
            int root = (((bits & 1) != 0) ? 32768 : 46214) >> ((32 - bits) >> 1);
            divisors[i] = root + ((213 * fraction * root) >> 16);
        }
        return divisors;
    }

    /**
     * Reads the index of the rough vector for all LSFs (stage 1, section 4.2.7.5.1).
     */
    int readStage1(@NotNull RangeDecoder range, boolean voiced) {
        return this.stage1[voiced ? 1 : 0].read(range);
    }

    /**
     * Reads one correction for every LSF (stage 2, section 4.2.7.5.2). {@link #decode(int, int[], int[])} calculates the LSFs out of them.
     *
     * @param index What {@link #readStage1(RangeDecoder, boolean)} returned. The probabilities depend on it.
     * @param corrections Gets one value from -10 to 10 for every coefficient.
     */
    void readStage2(@NotNull RangeDecoder range, int index, int @NotNull [] corrections) {
        FrequencyTable[] tables = this.stage2[index];
        for (int i = 0; i < this.order; i++) {
            int correction = tables[i].read(range) - STAGE_2_OFFSET;
            if (correction == -STAGE_2_OFFSET) {
                correction -= LineSpectrumTables.STAGE_2_EXTENSION.read(range);
            } else if (correction == STAGE_2_OFFSET) {
                correction += LineSpectrumTables.STAGE_2_EXTENSION.read(range);
            }
            corrections[i] = correction;
        }
    }

    /**
     * Calculates the LSFs out of the values of both stages.
     */
    void decode(int index, int @NotNull [] corrections, int @NotNull [] frequencies) {
        int[] vector = this.vectors[index];
        int[] weights = this.predictionWeights[index];
        int[] divisors = this.divisors[index];
        int residual = 0;
        for (int i = this.order - 1; i >= 0; i--) {
            int prediction = (i < (this.order - 1)) ? ((residual * weights[i]) >> 8) : 0;
            residual = prediction + ((((corrections[i] << 10) - (Integer.signum(corrections[i]) * 102)) * this.step) >> 16);
            frequencies[i] = Math.min(Math.max((vector[i] << 7) + ((residual << 14) / divisors[i]), 0), Short.MAX_VALUE);
        }
        this.stabilize(frequencies);
    }

    /**
     * Makes sure that the LSFs keep the minimum distances to each other (section 4.2.7.5.4). The filter could become unstable without that.
     */
    private void stabilize(int @NotNull [] frequencies) {
        int order = this.order;
        int[] minSpacing = this.minSpacing;
        for (int round = 0; round < MAX_STABILIZATION_ROUNDS; round++) {
            int worst = 0;
            int smallestDifference = Integer.MAX_VALUE;
            for (int i = 0; i <= order; i++) {
                int frequency = (i < order) ? frequencies[i] : (1 << 15);
                int previous = (i > 0) ? frequencies[i - 1] : 0;
                int difference = frequency - previous - minSpacing[i];
                if (difference < smallestDifference) {
                    smallestDifference = difference;
                    worst = i;
                }
            }
            if (smallestDifference >= 0) return;
            if (worst == 0) {
                frequencies[0] = minSpacing[0];
            } else if (worst == order) {
                frequencies[order - 1] = (1 << 15) - minSpacing[order];
            } else {
                // Moves both to the same distance from their center, but only as far as the others still have enough space next to them
                int halfSpacing = minSpacing[worst] >> 1;
                int minCenter = halfSpacing;
                for (int i = 0; i < worst; i++) minCenter += minSpacing[i];
                int maxCenter = (1 << 15) - halfSpacing;
                for (int i = worst + 1; i <= order; i++) maxCenter -= minSpacing[i];
                int center = Math.max(Math.min((frequencies[worst - 1] + frequencies[worst] + 1) >> 1, maxCenter), minCenter);
                frequencies[worst - 1] = center - halfSpacing;
                frequencies[worst] = frequencies[worst - 1] + minSpacing[worst];
            }
        }
        this.enforceSpacing(frequencies);
    }

    /**
     * The fallback for LSFs that the small steps couldn't fix.
     */
    private void enforceSpacing(int @NotNull [] frequencies) {
        Arrays.sort(frequencies, 0, this.order);
        int limit = 0;
        for (int i = 0; i < this.order; i++) {
            // The limit is the one of 16-bit numbers (RFC 8251, section 7)
            frequencies[i] = Math.max(frequencies[i], Math.min(limit + this.minSpacing[i], Short.MAX_VALUE));
            limit = frequencies[i];
        }
        limit = 1 << 15;
        for (int i = this.order - 1; i >= 0; i--) {
            frequencies[i] = Math.min(frequencies[i], limit - this.minSpacing[i + 1]);
            limit = frequencies[i];
        }
    }

}
