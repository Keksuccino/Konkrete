package de.keksuccino.persephone.media.video.decoder.grain;

import de.keksuccino.persephone.media.video.decoder.frame.PixelFormat;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The film grain of one plane: its noise, how strong it is, and which values the pixels can have afterwards.
 */
final class PlaneGrain {

    /** The seeds of the planes have to be different, otherwise all of them would have the same noise. */
    private static final int[] SEED_MASKS = {0, 0xB524, 0x49D8};

    @NotNull
    final GrainStrength strength;
    @NotNull
    final NoiseRows noise;
    @NotNull
    private final GrainTemplate template;
    private final int plane;
    private final int extraBits;
    /** If the plane has grain. Everything else means nothing without it. */
    boolean active;
    /** How many bits {@code strength * noise} gets shifted right. */
    int scalingShift;
    /** The range of the pixels with noise. */
    int min;
    int max;
    /** If the strength depends on a mix of the luma and the chroma pixels, see {@link #mix}. Otherwise, it only depends on luma. */
    boolean mixed;
    private int lumaFactor;
    private int chromaFactor;
    private int offset;

    PlaneGrain(@NotNull PixelFormat format, int plane) {
        this.plane = plane;
        this.extraBits = format.bitDepth() - 8;
        this.strength = new GrainStrength(format.bitDepth());
        this.template = new GrainTemplate(format, plane);
        this.noise = new NoiseRows(this.template, format, plane);
    }

    /**
     * Generates the noise of the plane for a picture.
     *
     * @param width Width of the picture in luma pixels.
     * @param identityMatrix If the planes are green, blue and red.
     * @param luma The luma plane, which has to be prepared already. NULL for the luma plane itself.
     */
    void prepare(@NotNull FilmGrainParams params, int width, boolean identityMatrix, @Nullable PlaneGrain luma) {
        boolean fromLuma = (luma != null) && params.chromaScalingFromLuma;
        int points = switch (fromLuma ? 0 : this.plane) {
            case 0 -> params.numYPoints;
            case 1 -> params.numCbPoints;
            default -> params.numCrPoints;
        };
        // With the function of the luma plane, chroma counts as a plane with grain even if there are no points. Then nothing gets added, but the pixels still get limited to their range
        this.active = fromLuma || (points > 0);
        if (!this.active) return;
        switch (fromLuma ? 0 : this.plane) {
            case 0 -> this.strength.prepare(points, params.pointYValue, params.pointYScaling);
            case 1 -> this.strength.prepare(points, params.pointCbValue, params.pointCbScaling);
            default -> this.strength.prepare(points, params.pointCrValue, params.pointCrScaling);
        }
        int[] coefficients = switch (this.plane) {
            case 0 -> params.arCoeffsY;
            case 1 -> params.arCoeffsCb;
            default -> params.arCoeffsCr;
        };
        this.template.generate(params, params.grainSeed ^ SEED_MASKS[this.plane], coefficients, ((luma != null) && luma.active) ? luma.template : null);
        this.noise.start(params.grainSeed, width, params.overlapFlag);
        this.scalingShift = params.grainScaling;
        this.min = params.clipToRestrictedRange ? (16 << this.extraBits) : 0;
        this.max = params.clipToRestrictedRange ? (((luma == null) || identityMatrix) ? (235 << this.extraBits) : (240 << this.extraBits)) : ((256 << this.extraBits) - 1);
        this.setFactors(params, (luma != null) && !fromLuma);
    }

    private void setFactors(FilmGrainParams params, boolean own) {
        boolean cb = this.plane == 1;
        this.lumaFactor = own ? ((cb ? params.cbLumaMult : params.crLumaMult) - 128) : 64;
        this.chromaFactor = own ? ((cb ? params.cbMult : params.crMult) - 128) : 0;
        this.offset = own ? (((cb ? params.cbOffset : params.crOffset) - 256) << this.extraBits) : 0;
        this.mixed = (this.lumaFactor != 64) || (this.chromaFactor != 0) || (this.offset != 0);
    }

    /**
     * The value that the strength of a chroma pixel gets looked up with.
     *
     * @param luma The luma value at the same place.
     * @param chroma The chroma pixel itself.
     * @param max The largest value of a pixel.
     */
    int mix(int luma, int chroma, int max) {
        return Math.max(0, Math.min(max, (((luma * this.lumaFactor) + (chroma * this.chromaFactor)) >> 6) + this.offset));
    }

}
