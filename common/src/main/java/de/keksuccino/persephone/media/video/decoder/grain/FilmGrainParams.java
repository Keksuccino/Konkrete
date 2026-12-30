package de.keksuccino.persephone.media.video.decoder.grain;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;

/**
 * The film grain parameters of a frame (section 5.9.30 of the specification). Film grain is the noise of the original video. It's very hard to compress, so the encoder can
 * remove it, and the decoder adds similar noise to the finished pictures. Reference frames never get any.<br><br>
 *
 * If {@link #applyGrain} is false, all other fields mean nothing. The fields have the names of the syntax elements. <b>Some of them still have the offset that they have in
 * the bitstream</b>, their Javadocs mention it.
 */
@ApiStatus.Internal
public final class FilmGrainParams {

    /** If the picture gets film grain. All other fields mean nothing if it's false. */
    public boolean applyGrain;
    public int grainSeed;
    /** How many entries of {@link #pointYValue} and {@link #pointYScaling} are valid, 0 to 14. With 0, the luma plane gets no grain. */
    public int numYPoints;
    /**
     * The points of the function that tells how strong the grain of a luma pixel is: pixels with the value {@code pointYValue[i]} have the strength {@code pointYScaling[i]}.
     * The points always have values from 0 to 255, also for video with more than 8 bits.
     * The values are in ascending order, and there are straight lines between the points.
     */
    public final int[] pointYValue = new int[16];
    public final int[] pointYScaling = new int[16];
    /** If the chroma planes use the points of the luma plane. Their own points, multipliers and offsets mean nothing then. */
    public boolean chromaScalingFromLuma;
    /**
     * How many entries of {@link #pointCbValue} and {@link #pointCbScaling} are valid, 0 to 10. With 0, the plane gets no grain, unless {@link #chromaScalingFromLuma} is
     * true.
     */
    public int numCbPoints;
    public final int[] pointCbValue = new int[16];
    public final int[] pointCbScaling = new int[16];
    /**
     * How many entries of {@link #pointCrValue} and {@link #pointCrScaling} are valid, 0 to 10. With 0, the plane gets no grain, unless {@link #chromaScalingFromLuma} is
     * true.
     */
    public int numCrPoints;
    public final int[] pointCrValue = new int[16];
    public final int[] pointCrScaling = new int[16];
    /** How many bits the scaled grain gets shifted right, 8 to 11 (grain_scaling_minus_8 + 8). */
    public int grainScaling;
    /**
     * How far the filter that turns random numbers into grain reaches, 0 to 3 samples to the left, to the right and up. It also decides how many of the filter coefficients
     * are used.
     */
    public int arCoeffLag;
    /** The filter coefficients of the luma plane, already without the offset of 128 that they have in the bitstream. */
    public final int[] arCoeffsY = new int[24];
    /**
     * The filter coefficients of the Cb plane, already without the offset of 128 that they have in the bitstream. If the luma plane has grain, the last used one is the factor
     * of the luma grain.
     */
    public final int[] arCoeffsCb = new int[25];
    /**
     * The filter coefficients of the Cr plane, already without the offset of 128 that they have in the bitstream. If the luma plane has grain, the last used one is the factor
     * of the luma grain.
     */
    public final int[] arCoeffsCr = new int[25];
    /** How many bits the results of the filter get shifted right, 6 to 9 (ar_coeff_shift_minus_6 + 6). */
    public int arCoeffShift;
    /** How many additional bits the random numbers get shifted right, 0 to 3. Higher values make the grain weaker. */
    public int grainScaleShift;
    /** The factor of the Cb pixel in the value that the strength of its grain gets looked up with. <b>Still has its offset of 128</b>, so 128 stands for 0. */
    public int cbMult;
    /** The factor of the luma pixels in the value that the strength of the Cb grain gets looked up with. <b>Still has its offset of 128</b>, so 128 stands for 0. */
    public int cbLumaMult;
    /** What gets added to the value that the strength of the Cb grain gets looked up with. <b>Still has its offset of 256</b>, so 256 stands for 0. */
    public int cbOffset;
    /** The factor of the Cr pixel in the value that the strength of its grain gets looked up with. <b>Still has its offset of 128</b>, so 128 stands for 0. */
    public int crMult;
    /** The factor of the luma pixels in the value that the strength of the Cr grain gets looked up with. <b>Still has its offset of 128</b>, so 128 stands for 0. */
    public int crLumaMult;
    /** What gets added to the value that the strength of the Cr grain gets looked up with. <b>Still has its offset of 256</b>, so 256 stands for 0. */
    public int crOffset;
    /** If the grain of neighboring blocks gets blended at their edges, so nobody sees the edges. */
    public boolean overlapFlag;
    /** If the pixels stay inside of the limited range after adding the grain (16 to 235 for luma and 16 to 240 for chroma with 8 bits), instead of using all values. */
    public boolean clipToRestrictedRange;

    /**
     * Returns a copy that shares nothing with this object. Frames can take over the parameters of a reference frame, but with another grain seed, so every frame needs its own
     * object.
     */
    @NotNull
    public FilmGrainParams copy() {
        FilmGrainParams copy = new FilmGrainParams();
        copy.applyGrain = this.applyGrain;
        copy.grainSeed = this.grainSeed;
        copy.numYPoints = this.numYPoints;
        copy.chromaScalingFromLuma = this.chromaScalingFromLuma;
        copy.numCbPoints = this.numCbPoints;
        copy.numCrPoints = this.numCrPoints;
        copy.grainScaling = this.grainScaling;
        copy.arCoeffLag = this.arCoeffLag;
        copy.arCoeffShift = this.arCoeffShift;
        copy.grainScaleShift = this.grainScaleShift;
        copy.cbMult = this.cbMult;
        copy.cbLumaMult = this.cbLumaMult;
        copy.cbOffset = this.cbOffset;
        copy.crMult = this.crMult;
        copy.crLumaMult = this.crLumaMult;
        copy.crOffset = this.crOffset;
        copy.overlapFlag = this.overlapFlag;
        copy.clipToRestrictedRange = this.clipToRestrictedRange;
        copyArray(this.pointYValue, copy.pointYValue);
        copyArray(this.pointYScaling, copy.pointYScaling);
        copyArray(this.pointCbValue, copy.pointCbValue);
        copyArray(this.pointCbScaling, copy.pointCbScaling);
        copyArray(this.pointCrValue, copy.pointCrValue);
        copyArray(this.pointCrScaling, copy.pointCrScaling);
        copyArray(this.arCoeffsY, copy.arCoeffsY);
        copyArray(this.arCoeffsCb, copy.arCoeffsCb);
        copyArray(this.arCoeffsCr, copy.arCoeffsCr);
        return copy;
    }

    private static void copyArray(int @NotNull [] source, int @NotNull [] target) {
        System.arraycopy(source, 0, target, 0, source.length);
    }

}
