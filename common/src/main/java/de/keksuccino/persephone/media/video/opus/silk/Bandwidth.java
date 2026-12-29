package de.keksuccino.persephone.media.video.opus.silk;

import de.keksuccino.persephone.media.video.opus.FrequencyTable;
import org.jetbrains.annotations.NotNull;

/**
 * The internal sample rates, and everything that depends on them.
 */
enum Bandwidth {

    /** 8 kHz. */
    NARROW(8, 0, LineSpectrumCodebook.NARROW, FrameTables.LAG_LOW_PART_NARROW, FrameTables.CONTOUR_NARROW_10_MS, FrameTables.CONTOUR_OFFSETS_NARROW_10_MS, FrameTables.CONTOUR_NARROW_20_MS, FrameTables.CONTOUR_OFFSETS_NARROW_20_MS),
    /** 12 kHz. */
    MEDIUM(12, 4, LineSpectrumCodebook.NARROW, FrameTables.LAG_LOW_PART_MEDIUM, FrameTables.CONTOUR_10_MS, FrameTables.CONTOUR_OFFSETS_10_MS, FrameTables.CONTOUR_20_MS, FrameTables.CONTOUR_OFFSETS_20_MS),
    /** 16 kHz. */
    WIDE(16, 7, LineSpectrumCodebook.WIDE, FrameTables.LAG_LOW_PART_WIDE, FrameTables.CONTOUR_10_MS, FrameTables.CONTOUR_OFFSETS_10_MS, FrameTables.CONTOUR_20_MS, FrameTables.CONTOUR_OFFSETS_20_MS);

    /** Samples per millisecond. */
    final int kilohertz;
    /** Samples in the 5 ms of a subframe. */
    final int subframeLength;
    /** Samples that the {@link Resampler} has to add to its own delay. */
    final int resamplerDelay;
    final LineSpectrumCodebook lineSpectrumCodebook;
    /** The range of the pitch lags and the step of their high part (table 30). */
    final int minLag;
    final int maxLag;
    final int lagStep;
    final FrequencyTable lagLowPart;
    private final FrequencyTable shortContour;
    private final byte[][] shortContourOffsets;
    private final FrequencyTable longContour;
    private final byte[][] longContourOffsets;

    Bandwidth(int kilohertz, int resamplerDelay, @NotNull LineSpectrumCodebook lineSpectrumCodebook, @NotNull FrequencyTable lagLowPart, @NotNull FrequencyTable shortContour, byte @NotNull [] @NotNull [] shortContourOffsets, @NotNull FrequencyTable longContour, byte @NotNull [] @NotNull [] longContourOffsets) {
        this.kilohertz = kilohertz;
        this.subframeLength = 5 * kilohertz;
        this.resamplerDelay = resamplerDelay;
        this.lineSpectrumCodebook = lineSpectrumCodebook;
        this.minLag = 2 * kilohertz;
        this.maxLag = 18 * kilohertz;
        this.lagStep = kilohertz / 2;
        this.lagLowPart = lagLowPart;
        this.shortContour = shortContour;
        this.shortContourOffsets = shortContourOffsets;
        this.longContour = longContour;
        this.longContourOffsets = longContourOffsets;
    }

    /**
     * The probabilities of the contours (table 32). A contour tells how the pitch changes within a frame, and its number is a row in {@link #contourOffsets(int)}.
     *
     * @param subframes 2 or 4.
     */
    @NotNull
    FrequencyTable contour(int subframes) {
        return (subframes == SilkDecoder.MAX_SUBFRAMES) ? this.longContour : this.shortContour;
    }

    /**
     * For every contour, the differences between the pitch lag of the frame and the ones of its subframes (tables 33 to 36).
     *
     * @param subframes 2 or 4.
     */
    byte @NotNull [] @NotNull [] contourOffsets(int subframes) {
        return (subframes == SilkDecoder.MAX_SUBFRAMES) ? this.longContourOffsets : this.shortContourOffsets;
    }

    @NotNull
    static Bandwidth of(int sampleRate) {
        return switch (sampleRate) {
            case 8000 -> NARROW;
            case 12000 -> MEDIUM;
            case 16000 -> WIDE;
            default -> throw new IllegalArgumentException("Sample rate " + sampleRate);
        };
    }

}
