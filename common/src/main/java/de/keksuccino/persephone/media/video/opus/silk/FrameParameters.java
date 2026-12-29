package de.keksuccino.persephone.media.video.opus.silk;

import de.keksuccino.persephone.media.video.opus.RangeDecoder;
import org.jetbrains.annotations.NotNull;

/**
 * Everything that a SILK frame says about its signal, except for the excitation (sections 4.2.7.3 to 4.2.7.7). One object belongs to one channel and gets reused for all of its frames, because some
 * values depend on the ones of the previous frame.
 */
final class FrameParameters {

    /** The signal types of table 10. */
    static final int INACTIVE = 0;
    static final int UNVOICED = 1;
    static final int VOICED = 2;
    /** The interpolation factor that means that the whole frame uses its own LSFs. */
    static final int NO_INTERPOLATION = 4;

    /** {@link #INACTIVE}, {@link #UNVOICED} or {@link #VOICED}. */
    int signalType;
    /** If the higher one of two offsets gets added to all values of the {@link Excitation}. The probabilities of their signs also depend on this. */
    boolean highOffset;
    /** If the first gain doesn't depend on the previous one. */
    boolean independentGain;
    /**
     * The gain of every subframe, but not as factor. The first value is an index from 0 to 63 if {@link #independentGain} is set. All others are steps relative to the gain before, and 4 stands for no
     * change. {@link SilkChannel} calculates the factors.
     */
    final int[] gains = new int[SilkDecoder.MAX_SUBFRAMES];
    /** The index of the rough vector for the LSFs (stage 1), see {@link LineSpectrumCodebook}. */
    int lineSpectrumIndex;
    /** The correction for every LSF (stage 2), see {@link LineSpectrumCodebook}. */
    final int[] lineSpectrumCorrections = new int[LineSpectrumCodebook.MAX_ORDER];
    /** How much the LSFs of the first half of the frame depend on the ones of this frame, and not on the previous ones (Q2). */
    int interpolationFactor;
    /** The primary pitch lag. It can be outside of the allowed range. */
    private int lag;
    /** The pitch lag of every subframe in samples. Only for voiced frames, like everything below. */
    final int[] lags = new int[SilkDecoder.MAX_SUBFRAMES];
    /** The 5 taps of the long-term prediction filter of every subframe (Q7). */
    final byte[][] filters = new byte[SilkDecoder.MAX_SUBFRAMES][];
    /** Factor for the history of the long-term prediction (Q14). */
    int historyScale;
    /** Start value of the random numbers that decide which values of the {@link Excitation} get the opposite sign, 0 to 3. */
    int seed;

    /**
     * @param active If the frame has the VAD flag or belongs to the redundant ones.
     * @param conditional If values depend on the previous frame. That frame has to be of the same type (LBRR or regular) and in the same Opus frame.
     * @param scaled If the frame has an LTP scaling parameter in case it's voiced.
     */
    void read(@NotNull RangeDecoder range, @NotNull Bandwidth bandwidth, int subframes, boolean active, boolean conditional, boolean scaled) {
        boolean relativeLag = conditional && (this.signalType == VOICED);
        int type = FrameTables.FRAME_TYPE[active ? 1 : 0].read(range);
        this.signalType = type >> 1;
        this.highOffset = (type & 1) != 0;
        this.independentGain = !conditional;
        this.gains[0] = conditional ? FrameTables.GAIN_DELTA.read(range) : ((FrameTables.GAIN_HIGH_BITS[this.signalType].read(range) << 3) | FrameTables.GAIN_LOW_BITS.read(range));
        for (int i = 1; i < subframes; i++) this.gains[i] = FrameTables.GAIN_DELTA.read(range);
        this.lineSpectrumIndex = bandwidth.lineSpectrumCodebook.readStage1(range, this.signalType == VOICED);
        bandwidth.lineSpectrumCodebook.readStage2(range, this.lineSpectrumIndex, this.lineSpectrumCorrections);
        this.interpolationFactor = (subframes == SilkDecoder.MAX_SUBFRAMES) ? LineSpectrumTables.INTERPOLATION_FACTOR.read(range) : NO_INTERPOLATION;
        if (this.signalType == VOICED) this.readLongTermPrediction(range, bandwidth, subframes, relativeLag, scaled);
        this.seed = FrameTables.SEED.read(range);
    }

    /**
     * Reads everything about the repeating parts of a voiced frame: the pitch lags, the filters and {@link #historyScale} (section 4.2.7.6).
     *
     * @param relativeLag If the pitch lag can be stored as difference to the last frame.
     * @param scaled If {@link #historyScale} is stored. Otherwise, it has its default.
     */
    private void readLongTermPrediction(@NotNull RangeDecoder range, @NotNull Bandwidth bandwidth, int subframes, boolean relativeLag, boolean scaled) {
        int delta = relativeLag ? FrameTables.LAG_DELTA.read(range) : 0;
        if (delta > 0) {
            this.lag += delta - 9;
        } else {
            this.lag = bandwidth.minLag + (FrameTables.LAG_HIGH_PART.read(range) * bandwidth.lagStep);
            this.lag += bandwidth.lagLowPart.read(range);
        }
        byte[] offsets = bandwidth.contourOffsets(subframes)[bandwidth.contour(subframes).read(range)];
        for (int i = 0; i < subframes; i++) this.lags[i] = Math.min(Math.max(this.lag + offsets[i], bandwidth.minLag), bandwidth.maxLag);
        int periodicity = FrameTables.PERIODICITY.read(range);
        for (int i = 0; i < subframes; i++) this.filters[i] = FrameTables.LTP_FILTER_TAPS[periodicity][FrameTables.LTP_FILTER[periodicity].read(range)];
        this.historyScale = FrameTables.LTP_SCALE_FACTORS[scaled ? FrameTables.LTP_SCALE.read(range) : 0];
    }

}
