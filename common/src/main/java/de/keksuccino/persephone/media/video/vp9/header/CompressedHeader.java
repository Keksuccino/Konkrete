package de.keksuccino.persephone.media.video.vp9.header;

import de.keksuccino.persephone.media.video.vp9.Vp9Constants;
import de.keksuccino.persephone.media.video.vp9.entropy.DefaultProbabilities;
import de.keksuccino.persephone.media.video.vp9.entropy.Probabilities;
import de.keksuccino.persephone.media.video.vpx.BoolDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * The compressed header of a frame (section 6.3 of the specification): how the frame uses transform sizes and reference frames, and changes of its probabilities. It can only get read once the
 * probabilities that the frame starts with are known. The object gets reused for other frames.
 */
public final class CompressedHeader {

    /** The probability that a value stays the same, for diff_update_prob and update_mv_prob. It's this high because most of them do, so that needs nearly no data. */
    private static final int UPDATE_PROB = 252;
    /**
     * inv_map_table: turns the code of a changed probability into the size of its step, see {@link #diffUpdateProbs}. The first 20 codes are some of the shortest ones, so they have coarse steps over
     * the whole range. All steps between them follow after that.
     */
    private static final byte[] INV_MAP_TABLE = DefaultProbabilities.parse("" +
            "7 20 33 46 59 72 85 98 111 124 137 150 163 176 189 202 215 228 241 254 1 2 3 4 5 6 8 9 10 11 12 13 14 15 16 17 18 19 21 22 23 24 25 26 27 28 29 30 31 32 34 35 36 37 38 " +
            "39 40 41 42 43 44 45 47 48 49 50 51 52 53 54 55 56 57 58 60 61 62 63 64 65 66 67 68 69 70 71 73 74 75 76 77 78 79 80 81 82 83 84 86 87 88 89 90 91 92 93 94 95 96 97 99 " +
            "100 101 102 103 104 105 106 107 108 109 110 112 113 114 115 116 117 118 119 120 121 122 123 125 126 127 128 129 130 131 132 133 134 135 136 138 139 140 141 142 143 144 " +
            "145 146 147 148 149 151 152 153 154 155 156 157 158 159 160 161 162 164 165 166 167 168 169 170 171 172 173 174 175 177 178 179 180 181 182 183 184 185 186 187 188 190 " +
            "191 192 193 194 195 196 197 198 199 200 201 203 204 205 206 207 208 209 210 211 212 213 214 216 217 218 219 220 221 222 223 224 225 226 227 229 230 231 232 233 234 235 " +
            "236 237 238 239 240 242 243 244 245 246 247 248 249 250 251 252 253 253");
    private static final int MAX_PROB = 255;

    /**
     * tx_mode, the transform sizes of the frame: 0 to 3 is the largest one that its blocks use, from {@link Vp9Constants#TX_4X4} to {@link Vp9Constants#TX_32X32}. With
     * {@link Vp9Constants#TX_MODE_SELECT}, the blocks have their own size in the data.
     */
    public int txMode;
    /**
     * reference_mode, how many reference frames inter blocks use: one ({@link Vp9Constants#SINGLE_REFERENCE}), two ({@link Vp9Constants#COMPOUND_REFERENCE}), or every block decides
     * ({@link Vp9Constants#REFERENCE_MODE_SELECT}).
     */
    public int referenceMode;
    /**
     * CompFixedRef and CompVarRef: the reference frames for blocks with two of them. One is always the fixed one, the other one is one of the two others. Not valid for intra frames, they still have
     * the values of an older frame then.
     */
    public int compFixedRef;
    public int compVarRef0;
    public int compVarRef1;

    private BoolDecoder decoder;
    private byte[] probabilities;

    /**
     * Reads the header. Afterwards, the array has the final probabilities for all tiles of the frame.
     *
     * @param decoder Gets started with the data of the header.
     * @param data The array with the whole packet. The {@link FrameHeader} knows where the compressed header is.
     * @param probabilities The probabilities that the frame starts with, see {@link Probabilities}. They get changed.
     * @throws IllegalStateException If the header is broken. It isn't a {@link de.keksuccino.persephone.media.video.VideoFormatException} because this runs on a worker thread. The user of the decoder
     * gets one with the next data.
     */
    public void parse(@NotNull BoolDecoder decoder, byte @NotNull [] data, @NotNull FrameHeader header, byte @NotNull [] probabilities) {
        this.decoder = decoder;
        this.probabilities = probabilities;
        decoder.start(data, header.compressedHeaderOffset, header.compressedHeaderSize);
        if (decoder.flag()) throw new IllegalStateException("VP9 compressed header has no valid marker");
        this.readTxMode(header);
        this.readCoefProbs();
        this.diffUpdateProbs(Probabilities.SKIP, 3);
        this.referenceMode = Vp9Constants.SINGLE_REFERENCE;
        if (!header.frameIsIntra) {
            this.diffUpdateProbs(Probabilities.INTER_MODE, 21);
            if (header.interpFilter == Vp9Constants.SWITCHABLE) this.diffUpdateProbs(Probabilities.INTERP_FILTER, 8);
            this.diffUpdateProbs(Probabilities.IS_INTER, 4);
            this.setupCompoundReferences(header);
            this.readReferenceMode(header);
            this.diffUpdateProbs(Probabilities.Y_MODE, 36);
            this.diffUpdateProbs(Probabilities.PARTITION, 48);
            this.readMvProbs(header.allowHighPrecisionMv);
        }
        if (decoder.isOverrun()) throw new IllegalStateException("VP9 compressed header ends too early");
        this.decoder = null;
        this.probabilities = null;
    }

    /** Reads the transform sizes of the frame, and the changes of their probabilities (read_tx_mode and tx_mode_probs). */
    private void readTxMode(FrameHeader header) {
        if (header.lossless) {
            this.txMode = Vp9Constants.ONLY_4X4;
            return;
        }
        this.txMode = this.decoder.literal(2);
        if (this.txMode == Vp9Constants.ALLOW_32X32) this.txMode += this.decoder.bit();
        if (this.txMode != Vp9Constants.TX_MODE_SELECT) return;
        this.diffUpdateProbs(Probabilities.TX_8X8, 2);
        this.diffUpdateProbs(Probabilities.TX_16X16, 4);
        this.diffUpdateProbs(Probabilities.TX_32X32, 6);
    }

    private void readCoefProbs() {
        int maxTxSize = Math.min(this.txMode, Vp9Constants.TX_32X32);
        int index = Probabilities.COEFFICIENTS;
        for (int txSize = 0; txSize <= maxTxSize; txSize++) {
            boolean update = this.decoder.flag();
            // Plane type and reference type
            for (int i = 0; i < 4; i++) {
                for (int band = 0; band < 6; band++) {
                    if (update) this.diffUpdateProbs(index, (band == 0) ? 9 : 18);
                    index += 18;
                }
            }
        }
    }

    /**
     * Finds out which reference frames blocks with two of them combine (setup_compound_reference_mode). The fixed reference frame is the one that is in another direction than the others.
     */
    private void setupCompoundReferences(FrameHeader header) {
        boolean[] signBias = header.refFrameSignBias;
        if (signBias[Vp9Constants.LAST_FRAME] == signBias[Vp9Constants.GOLDEN_FRAME]) {
            this.compFixedRef = Vp9Constants.ALTREF_FRAME;
            this.compVarRef0 = Vp9Constants.LAST_FRAME;
            this.compVarRef1 = Vp9Constants.GOLDEN_FRAME;
        } else if (signBias[Vp9Constants.LAST_FRAME] == signBias[Vp9Constants.ALTREF_FRAME]) {
            this.compFixedRef = Vp9Constants.GOLDEN_FRAME;
            this.compVarRef0 = Vp9Constants.LAST_FRAME;
            this.compVarRef1 = Vp9Constants.ALTREF_FRAME;
        } else {
            this.compFixedRef = Vp9Constants.LAST_FRAME;
            this.compVarRef0 = Vp9Constants.GOLDEN_FRAME;
            this.compVarRef1 = Vp9Constants.ALTREF_FRAME;
        }
    }

    /** Reads if blocks can use two reference frames, and the changes of the probabilities for that (frame_reference_mode and frame_reference_mode_probs). */
    private void readReferenceMode(FrameHeader header) {
        boolean[] signBias = header.refFrameSignBias;
        boolean compoundAllowed = (signBias[Vp9Constants.GOLDEN_FRAME] != signBias[Vp9Constants.LAST_FRAME]) || (signBias[Vp9Constants.ALTREF_FRAME] != signBias[Vp9Constants.LAST_FRAME]);
        if (compoundAllowed && this.decoder.flag()) this.referenceMode = this.decoder.flag() ? Vp9Constants.REFERENCE_MODE_SELECT : Vp9Constants.COMPOUND_REFERENCE;
        if (this.referenceMode == Vp9Constants.REFERENCE_MODE_SELECT) this.diffUpdateProbs(Probabilities.COMP_MODE, 5);
        if (this.referenceMode != Vp9Constants.COMPOUND_REFERENCE) this.diffUpdateProbs(Probabilities.SINGLE_REF, 10);
        if (this.referenceMode != Vp9Constants.SINGLE_REFERENCE) this.diffUpdateProbs(Probabilities.COMP_REF, 5);
    }

    /** Reads the changes of the probabilities for motion vectors (mv_probs). */
    private void readMvProbs(boolean highPrecision) {
        this.updateMvProbs(Probabilities.MV_JOINT, 3);
        // MV_SIGN, MV_CLASS, MV_CLASS0_BIT and MV_BITS
        for (int i = 0; i < 2; i++) {
            this.updateMvProbs(Probabilities.MV_COMPONENTS + (i * Probabilities.MV_COMPONENT_SIZE), Probabilities.MV_CLASS0_FR);
        }
        for (int i = 0; i < 2; i++) {
            this.updateMvProbs(Probabilities.MV_COMPONENTS + (i * Probabilities.MV_COMPONENT_SIZE) + Probabilities.MV_CLASS0_FR, 9);
        }
        if (!highPrecision) return;
        for (int i = 0; i < 2; i++) {
            this.updateMvProbs(Probabilities.MV_COMPONENTS + (i * Probabilities.MV_COMPONENT_SIZE) + Probabilities.MV_CLASS0_HP, 2);
        }
    }

    /**
     * Reads the changes of some probabilities for motion vectors (update_mv_prob). Unlike {@link #diffUpdateProbs}, the data has the new values, without their lowest bit. That one is always 1.
     */
    private void updateMvProbs(int index, int count) {
        for (int i = index; i < (index + count); i++) {
            if (this.decoder.flag(UPDATE_PROB)) this.probabilities[i] = (byte) ((this.decoder.literal(7) << 1) | 1);
        }
    }

    /**
     * Reads the changes of some probabilities (diff_update_prob). For every one of them, there is a bit that tells if it changes. If it does, {@link #readTermSubexp()} reads a code,
     * {@link #INV_MAP_TABLE} turns it into the size of a step, and {@link #inverseRemap} applies the step to the old value.
     */
    private void diffUpdateProbs(int index, int count) {
        for (int i = index; i < (index + count); i++) {
            if (this.decoder.flag(UPDATE_PROB)) this.probabilities[i] = (byte) inverseRemap(this.readTermSubexp(), this.probabilities[i] & 0xFF);
        }
    }

    /** Reads a code from 0 to 254, where small ones need fewer bits (decode_term_subexp). */
    private int readTermSubexp() {
        if (!this.decoder.flag()) return this.decoder.literal(4);
        if (!this.decoder.flag()) return this.decoder.literal(4) + 16;
        if (!this.decoder.flag()) return this.decoder.literal(5) + 32;
        int value = this.decoder.literal(7);
        if (value < 65) return value + 64;
        return (value << 1) - 1 + this.decoder.bit();
    }

    /**
     * Calculates the new value of a changed probability, always 1 to 255 (inv_remap_prob). For old values above 128, everything is mirrored, so the steps always fit into the range.
     *
     * @param delta The code from {@link #readTermSubexp()}.
     * @param probability The old value.
     */
    private static int inverseRemap(int delta, int probability) {
        int value = INV_MAP_TABLE[delta] & 0xFF;
        int m = probability - 1;
        if ((m << 1) <= MAX_PROB) return 1 + inverseRecenter(value, m);
        return MAX_PROB - inverseRecenter(value, MAX_PROB - 1 - m);
    }

    /**
     * Goes away from a number in small steps, alternately to both sides (inv_recenter_nonneg): 1 is one below it, 2 is one above it, 3 is two below it, and so on. Once there is nothing left below it,
     * the step itself is the result.
     *
     * @param value The step.
     * @param m The number, at least 0.
     */
    private static int inverseRecenter(int value, int m) {
        if (value > (2 * m)) return value;
        return ((value & 1) != 0) ? (m - ((value + 1) >> 1)) : (m + (value >> 1));
    }

}
