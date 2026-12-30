package de.keksuccino.persephone.media.video.vp9.entropy;

import de.keksuccino.persephone.media.util.ByteAccess;
import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.parse.BlockCommands;
import de.keksuccino.persephone.media.video.vpx.BoolDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * Reads the coefficients of transform blocks (the tokens syntax in section 6.4.24 of the specification) and dequantizes them. One object per thread.<br><br>
 *
 * The coefficients of a block are stored in the order of {@link ScanTables}, and only up to the last one that isn't 0. Each of them consists of:
 * <ol>
 *     <li>more_coefs: if the block goes on at all. It's left out behind a coefficient that is 0, because the block would have ended before that one otherwise.</li>
 *     <li>The token: 0, 1, 2, 3, 4, or one of 6 categories for ranges of larger numbers.</li>
 *     <li>The extra bits, which tell the exact number in the range of a category.</li>
 *     <li>The sign, if it isn't 0.</li>
 * </ol>
 * The probabilities of the first two depend on the position, and on two neighbor coefficients that got read before. Only the rough size of the neighbors matters, which is called energy in
 * here.<br><br>
 *
 * Most of the time of the whole parser goes into {@link #read}, so it works on local copies of {@link BoolDecoder#window} and {@link BoolDecoder#range}. It must not call any method that the JIT
 * compiler doesn't inline: a call inside of a loop makes it keep all these variables in memory instead of registers.<br>
 * It also doesn't look for new data after every single bit. After such a check, there are always at least 23 unused bits in the window. The three decisions up to ONE_TOKEN shift it by up to 7 bits
 * each and the sign by 1, so one check per token is enough for them. Only the tree and the extra bits of larger tokens need more checks.
 */
public final class CoefficientReader {

    /**
     * pareto: the probabilities for the tokens above ONE_TOKEN. The format doesn't store them, they depend on the third probability of the context, which is the one for ONE_TOKEN. There are 8 of them
     * for every second value of that probability, starting with 1. The ones between them are the average of both neighbors.
     */
    private static final String PARETO = "" +
            "3 86 128 6 86 23 88 29 9 86 129 17 88 61 94 76 15 87 129 28 89 93 100 110 20 88 130 38 91 118 106 136 26 89 131 48 92 139 111 156 31 90 131 58 94 156 117 171 37 90 132 66 95 " +
            "171 122 184 42 91 132 75 97 183 127 194 47 92 133 83 98 193 132 202 52 93 133 90 100 201 137 208 57 94 134 98 101 208 142 214 62 94 135 105 103 214 146 218 66 95 135 111 104 " +
            "219 151 222 71 96 136 117 106 224 155 225 76 97 136 123 107 227 159 228 80 98 137 129 109 231 162 231 84 98 138 134 110 234 166 233 89 99 138 140 112 236 170 235 93 100 139 " +
            "145 113 238 173 236 97 101 140 149 115 240 176 238 101 102 140 154 116 242 179 239 105 103 141 158 118 243 182 240 109 104 141 162 119 244 185 241 113 104 142 166 120 245 187 " +
            "242 116 105 143 170 122 246 190 243 120 106 143 173 123 247 192 244 123 107 144 177 125 248 195 244 127 108 145 180 126 249 197 245 130 109 145 183 128 249 199 245 134 110 " +
            "146 186 129 250 201 246 137 111 147 189 131 251 203 246 140 112 147 192 132 251 205 247 143 113 148 194 133 251 207 247 146 114 149 197 135 252 208 248 149 115 149 199 136 " +
            "252 210 248 152 115 150 201 138 252 211 248 155 116 151 204 139 253 213 249 158 117 151 206 140 253 214 249 161 118 152 208 142 253 216 249 163 119 153 210 143 253 217 249 " +
            "166 120 153 212 144 254 218 250 168 121 154 213 146 254 220 250 171 122 155 215 147 254 221 250 173 123 155 217 148 254 222 250 176 124 156 218 150 254 223 250 178 125 157 " +
            "220 151 254 224 251 180 126 157 221 152 254 225 251 183 127 158 222 153 254 226 251 185 128 159 224 155 255 227 251 187 129 160 225 156 255 228 251 189 131 160 226 157 255 " +
            "228 251 191 132 161 227 159 255 229 251 193 133 162 228 160 255 230 252 195 134 163 230 161 255 231 252 197 135 163 231 162 255 231 252 199 136 164 232 163 255 232 252 201 " +
            "137 165 233 165 255 233 252 202 138 166 233 166 255 233 252 204 139 166 234 167 255 234 252 206 140 167 235 168 255 235 252 207 141 168 236 169 255 235 252 209 142 169 237 " +
            "171 255 236 252 210 144 169 237 172 255 236 252 212 145 170 238 173 255 237 252 214 146 171 239 174 255 237 253 215 147 172 240 175 255 238 253 216 148 173 240 176 255 238 " +
            "253 218 149 173 241 177 255 239 253 219 150 174 241 179 255 239 253 220 152 175 242 180 255 240 253 222 153 176 242 181 255 240 253 223 154 177 243 182 255 240 253 224 155 " +
            "178 244 183 255 241 253 225 156 178 244 184 255 241 253 226 158 179 244 185 255 242 253 228 159 180 245 186 255 242 253 229 160 181 245 187 255 242 253 230 161 182 246 188 " +
            "255 243 253 231 163 183 246 189 255 243 253 232 164 184 247 190 255 243 253 233 165 185 247 191 255 244 253 234 166 185 247 192 255 244 253 235 168 186 248 193 255 244 253 " +
            "236 169 187 248 194 255 244 253 236 170 188 248 195 255 245 253 237 171 189 249 196 255 245 254 238 173 190 249 197 255 245 254 239 174 191 249 198 255 245 254 240 175 192 " +
            "249 199 255 246 254 240 177 193 250 200 255 246 254 241 178 194 250 201 255 246 254 242 179 195 250 202 255 246 254 242 181 196 250 203 255 247 254 243 182 197 251 204 255 " +
            "247 254 244 184 198 251 205 255 247 254 244 185 199 251 206 255 247 254 245 186 200 251 207 255 247 254 246 188 201 252 207 255 248 254 246 189 202 252 208 255 248 254 247 " +
            "191 203 252 209 255 248 254 247 192 204 252 210 255 248 254 248 194 205 252 211 255 248 254 248 195 206 252 212 255 249 254 249 197 207 253 213 255 249 254 249 198 208 253 " +
            "214 255 249 254 250 200 210 253 215 255 249 254 250 201 211 253 215 255 249 254 250 203 212 253 216 255 249 254 251 204 213 253 217 255 250 254 251 206 214 254 218 255 250 " +
            "254 252 207 216 254 219 255 250 254 252 209 217 254 220 255 250 254 252 211 218 254 221 255 250 254 253 213 219 254 222 255 250 254 253 214 221 254 223 255 250 254 253 216 " +
            "222 254 224 255 251 254 253 218 224 254 225 255 251 254 254 220 225 254 225 255 251 254 254 222 227 255 226 255 251 254 254 224 228 255 227 255 251 254 254 226 230 255 228 " +
            "255 251 254 255 228 231 255 230 255 251 254 255 230 233 255 231 255 252 254 255 232 235 255 232 255 252 254 255 235 237 255 233 255 252 254 255 238 240 255 235 255 252 255 " +
            "255 241 243 255 236 255 252 254 255 246 247 255 239 255 253 255";
    /** The 8 probabilities of {@link #TOKEN_TREE}, with {@code third probability of the context - 1} as index. Every one has 8 bits, the first one is in the lowest byte. See {@link #PARETO}. */
    private static final long[] TOKEN_PROBABILITIES = createTokenProbabilities();
    /** The tree of the tokens above ONE_TOKEN, like in {@link SymbolTrees}. The symbols are the numbers of the tokens, starting with 2 for TWO_TOKEN. */
    private static final byte[] TOKEN_TREE = {2, 6, -2, 4, -3, -4, 8, 10, -5, -6, 12, 14, -7, -8, -9, -10};
    /** The smallest value of every token. */
    private static final byte[] TOKEN_VALUES = {0, 1, 2, 3, 4, 5, 7, 11, 19, 35, 67};
    /** The energy of every token, multiplied by 4: a rough size of the coefficient, which the contexts of later tokens depend on. {@link ScanTables} explains the factor. */
    private static final byte[] TOKEN_ENERGIES = {0, 4, 8, 12, 12, 16, 16, 20, 20, 20, 20};
    /**
     * Tokens from 5 on (DCT_VAL_CATEGORY1 to 6) have extra bits. That's where their probabilities start in {@link #EXTRA_BITS}, with {@code (bit depth - 8) / 2} as first index. Only the last token
     * depends on the bit depth: it has 14, 16 or 18 extra bits.
     */
    private static final byte[][] TOKEN_EXTRA_BITS = {{0, 0, 0, 0, 0, 1, 3, 6, 10, 15, 25}, {0, 0, 0, 0, 0, 1, 3, 6, 10, 15, 23}, {0, 0, 0, 0, 0, 1, 3, 6, 10, 15, 21}};
    /** The probabilities of the extra bits (cat_probs, and high_bit in front of the last category). A 0 is behind the last one of every category. */
    private static final short[] EXTRA_BITS = {0, 159, 0, 165, 145, 0, 173, 148, 140, 0, 176, 155, 140, 135, 0, 180, 157, 141, 134, 130, 0, 255, 255, 255, 255, 254, 254, 254, 252, 249, 243, 230, 196, 177, 153, 140, 133, 130, 129, 0};
    private static final int FIRST_CATEGORY = 5;
    private static final int ONE_ENERGY = 4;

    /** The energy of the tokens of the current transform block, by position. */
    private final byte[] energies = new byte[1024];
    /** The probabilities and counts of all contexts, see {@link SymbolCounts#coefficients}. */
    private int[] contexts;
    /** The part of {@link #TOKEN_EXTRA_BITS} for the bit depth of the frame. */
    private byte[] tokenExtraBits;
    private int endOfBlock;

    /**
     * Sets the probabilities and counts for the next blocks. Has to get called before the first tile of a tile column.
     *
     * @param counts Counts the tokens. Several threads must not use the same one. Call {@link SymbolCounts#clear()} before this and never after it, because the probabilities get stored in there too.
     * @param bitDepth 8, 10 or 12.
     */
    public void startTile(@NotNull FrameProbabilities probabilities, @NotNull SymbolCounts counts, int bitDepth) {
        byte[] values = probabilities.values;
        this.contexts = counts.coefficients;
        this.tokenExtraBits = TOKEN_EXTRA_BITS[(bitDepth - 8) >> 1];
        for (int i = 0; i < Probabilities.COEFFICIENT_CONTEXTS; i++) {
            int index = Probabilities.COEFFICIENTS + (i * 3);
            this.contexts[(i << SymbolCounts.COEFFICIENT_SHIFT) + SymbolCounts.PROBABILITIES] = (values[index] & 0xFF) | ((values[index + 1] & 0xFF) << 8) | ((values[index + 2] & 0xFF) << 16);
        }
    }

    /**
     * eob of the last transform block: the number of tokens that it had. It can be above 0 even if all coefficients are 0.
     */
    public int getEndOfBlock() {
        return this.endOfBlock;
    }

    /**
     * Reads a transform block and writes its coefficients in the format of the command stream, see {@link BlockCommands}.
     *
     * @param planeType 0 for luma, 1 for chroma.
     * @param refType 0 for intra blocks, 1 for inter blocks.
     * @param context Context of the first more_coefs, 0 to 2: how many of the blocks above and on the left have coefficients.
     * @param output Needs room for all coefficients of the block.
     * @return The number of coefficients that it wrote.
     */
    public int read(@NotNull BoolDecoder decoder, int txSize, int txType, int planeType, int refType, int context, int dcQuantizer, int acQuantizer, int @NotNull [] output, int index) {
        long[] scan = ScanTables.get(txSize, txType);
        int[] contexts = this.contexts;
        byte[] energies = this.energies;
        long range = decoder.range;
        long window = decoder.window;
        int start = index;
        int table = ((((txSize * 2) + planeType) * 2) + refType) * (Probabilities.CONTEXTS_PER_TABLE << SymbolCounts.COEFFICIENT_SHIFT);
        // Index of the first entry of the current context
        int slot = table + (context << SymbolCounts.COEFFICIENT_SHIFT);
        int denominatorShift = (txSize == Vp9Constants.TX_32X32) ? 1 : 0;
        int quantizer = dcQuantizer;
        int count = 0;
        long entry = scan[0];
        blocks:
        do {
            // more_coefs. The counter is where the next token gets counted
            int model = contexts[slot + SymbolCounts.PROBABILITIES];
            int counter = slot + SymbolCounts.CHECKED;
            long split = ((((range - BoolDecoder.ONE) >>> 8) * (model & 0xFF)) & BoolDecoder.VALUE_MASK) + BoolDecoder.ONE;
            if (window < split) {
                contexts[counter + SymbolCounts.NO_MORE_COEFS]++;
                int shift = Long.numberOfLeadingZeros(split) - 1;
                range = split << shift;
                window <<= shift;
                if ((int) window == 0) {
                    int marker = Long.numberOfTrailingZeros(window);
                    window = (window & (window - 1L)) | ((((long) (int) ByteAccess.BIG_ENDIAN_INTS.get(decoder.data, Math.min(decoder.position, decoder.end)) << 32) | BoolDecoder.MARKER) >>> (63 - marker));
                    decoder.position += 4;
                }
                break;
            }
            window -= split;
            range -= split;
            int shift = Long.numberOfLeadingZeros(range) - 1;
            range <<= shift;
            window <<= shift;
            // The first decision of token: ZERO_TOKEN or more. There is no more_coefs after a ZERO_TOKEN
            while (true) {
                split = ((((range - BoolDecoder.ONE) >>> 8) * ((model >>> 8) & 0xFF)) & BoolDecoder.VALUE_MASK) + BoolDecoder.ONE;
                if (window >= split) break;
                contexts[counter + SymbolCounts.ZERO_TOKEN]++;
                shift = Long.numberOfLeadingZeros(split) - 1;
                range = split << shift;
                window <<= shift;
                if ((int) window == 0) {
                    int marker = Long.numberOfTrailingZeros(window);
                    window = (window & (window - 1L)) | ((((long) (int) ByteAccess.BIG_ENDIAN_INTS.get(decoder.data, Math.min(decoder.position, decoder.end)) << 32) | BoolDecoder.MARKER) >>> (63 - marker));
                    decoder.position += 4;
                }
                energies[(int) entry & ScanTables.POSITION_MASK] = 0;
                quantizer = acQuantizer;
                if (++count >= scan.length) break blocks;
                entry = scan[count];
                slot = (table + (int) (entry >>> ScanTables.BAND_SHIFT) + energies[(int) (entry >> ScanTables.NEIGHBOR_1_SHIFT) & ScanTables.POSITION_MASK] + energies[(int) (entry >> ScanTables.NEIGHBOR_2_SHIFT) & ScanTables.POSITION_MASK]) & ScanTables.SLOT_MASK;
                model = contexts[slot + SymbolCounts.PROBABILITIES];
                counter = slot;
            }
            window -= split;
            range -= split;
            shift = Long.numberOfLeadingZeros(range) - 1;
            range <<= shift;
            window <<= shift;
            // The second decision: ONE_TOKEN or more
            int value = 1;
            int energy = ONE_ENERGY;
            split = ((((range - BoolDecoder.ONE) >>> 8) * (model >>> 16)) & BoolDecoder.VALUE_MASK) + BoolDecoder.ONE;
            if (window < split) {
                contexts[counter + SymbolCounts.ONE_TOKEN]++;
                range = split;
            } else {
                contexts[counter + SymbolCounts.TWO_TOKEN]++;
                window -= split;
                range -= split;
                long tokenProbabilities = TOKEN_PROBABILITIES[(model >>> 16) - 1];
                int node = 0;
                do {
                    shift = Long.numberOfLeadingZeros(range) - 1;
                    range <<= shift;
                    window <<= shift;
                    if ((int) window == 0) {
                        int marker = Long.numberOfTrailingZeros(window);
                        window = (window & (window - 1L)) | ((((long) (int) ByteAccess.BIG_ENDIAN_INTS.get(decoder.data, Math.min(decoder.position, decoder.end)) << 32) | BoolDecoder.MARKER) >>> (63 - marker));
                        decoder.position += 4;
                    }
                    // There are two entries per node in the tree, and 8 bits here
                    split = ((((range - BoolDecoder.ONE) >>> 8) * ((tokenProbabilities >>> (node << 2)) & 0xFFL)) & BoolDecoder.VALUE_MASK) + BoolDecoder.ONE;
                    if (window < split) {
                        range = split;
                        node = TOKEN_TREE[node];
                    } else {
                        window -= split;
                        range -= split;
                        node = TOKEN_TREE[node + 1];
                    }
                } while (node > 0);
                int token = -node;
                value = TOKEN_VALUES[token];
                energy = TOKEN_ENERGIES[token];
                if (token >= FIRST_CATEGORY) {
                    int extraBits = 0;
                    int extraBit = this.tokenExtraBits[token];
                    int probability = EXTRA_BITS[extraBit];
                    do {
                        shift = Long.numberOfLeadingZeros(range) - 1;
                        range <<= shift;
                        window <<= shift;
                        if ((int) window == 0) {
                            int marker = Long.numberOfTrailingZeros(window);
                            window = (window & (window - 1L)) | ((((long) (int) ByteAccess.BIG_ENDIAN_INTS.get(decoder.data, Math.min(decoder.position, decoder.end)) << 32) | BoolDecoder.MARKER) >>> (63 - marker));
                            decoder.position += 4;
                        }
                        split = ((((range - BoolDecoder.ONE) >>> 8) * probability) & BoolDecoder.VALUE_MASK) + BoolDecoder.ONE;
                        extraBits <<= 1;
                        if (window < split) {
                            range = split;
                        } else {
                            window -= split;
                            range -= split;
                            extraBits++;
                        }
                        probability = EXTRA_BITS[++extraBit];
                    } while (probability != 0);
                    value += extraBits;
                }
            }
            shift = Long.numberOfLeadingZeros(range) - 1;
            range <<= shift;
            window <<= shift;
            // sign_bit without branches, because nobody can predict it: mask is -1 if the bit is 0
            split = (((range - BoolDecoder.ONE) >>> 1) & BoolDecoder.VALUE_MASK) + BoolDecoder.ONE;
            window -= split;
            long mask = window >> 63;
            window += split & mask;
            range = (range - split) + (((split << 1) - range) & mask);
            int sign = ~(int) mask;
            shift = Long.numberOfLeadingZeros(range) - 1;
            range <<= shift;
            window <<= shift;
            if ((int) window == 0) {
                int marker = Long.numberOfTrailingZeros(window);
                window = (window & (window - 1L)) | ((((long) (int) ByteAccess.BIG_ENDIAN_INTS.get(decoder.data, Math.min(decoder.position, decoder.end)) << 32) | BoolDecoder.MARKER) >>> (63 - marker));
                decoder.position += 4;
            }
            int coefficient = (int) entry & ScanTables.POSITION_MASK;
            energies[coefficient] = (byte) energy;
            value = (value * quantizer) >> denominatorShift;
            output[index++] = (coefficient << BlockCommands.COEFFICIENT_POSITION_SHIFT) | (((value ^ sign) - sign) & BlockCommands.COEFFICIENT_VALUE_MASK);
            quantizer = acQuantizer;
            if (++count >= scan.length) break;
            entry = scan[count];
            slot = (table + (int) (entry >>> ScanTables.BAND_SHIFT) + energies[(int) (entry >> ScanTables.NEIGHBOR_1_SHIFT) & ScanTables.POSITION_MASK] + energies[(int) (entry >> ScanTables.NEIGHBOR_2_SHIFT) & ScanTables.POSITION_MASK]) & ScanTables.SLOT_MASK;
        } while (true);
        decoder.range = range;
        decoder.window = window;
        this.endOfBlock = count;
        return index - start;
    }

    private static long[] createTokenProbabilities() {
        byte[] pareto = DefaultProbabilities.parse(PARETO);
        long[] table = new long[255];
        for (int i = 0; i < table.length; i++) {
            int row = (i >> 1) * 8;
            // The last row has an even index, so it has no neighbor behind it
            int next = row + ((i & 1) * 8);
            for (int j = 7; j >= 0; j--) {
                table[i] = (table[i] << 8) | (((pareto[row + j] & 0xFF) + (pareto[next + j] & 0xFF)) >> 1);
            }
        }
        return table;
    }

}
