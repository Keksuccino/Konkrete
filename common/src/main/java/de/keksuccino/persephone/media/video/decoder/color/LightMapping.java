package de.keksuccino.persephone.media.video.decoder.color;

import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.container.HdrMetadata;
import de.keksuccino.persephone.media.video.decoder.VideoColors;
import de.keksuccino.persephone.media.video.decoder.YuvMatrix;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The numbers for showing videos on a normal screen whose colors are made for a better one: HDR videos, and videos with more saturated colors (BT.2020 and P3).<br><br>
 *
 * The values in a video aren't proportional to light, so nothing can get mixed or scaled correctly with them. That's why these steps come after {@link YuvMatrix}. {@link LightRowConverter} has them for the CPU, and
 * {@code video.fsh} for the GPU:
 * <ol>
 *     <li><b>Light:</b> {@link #toLight(double)} turns every color channel into linear light, and {@link #lightMatrix} mixes the red, green and blue of the video from the ones of the screen. White of a normal
 *     video is 1 then. In HDR videos, that's a brightness of 203 cd/m², which is the white of paper or of a menu (BT.2408). Everything brighter is a highlight, like the sun, lamps and reflections.</li>
 *     <li><b>Colors that the screen can't show:</b> they have channels below 0. Cutting them off would turn everything saturated into the same color. So channels below {@link #gamutEdge} times the brightest
 *     channel get squeezed: {@code edge * edge / (2 * edge - channel)}. That meets the unchanged part without a corner and never gets to 0. Pure red, green or blue of a normal screen only changes by a barely visible
 *     amount.</li>
 *     <li><b>Values for the screen:</b> {@code light ^ (1 / gamma)}.</li>
 *     <li><b>Highlights</b> (only HDR): the brightest channel goes through a curve, and the others get scaled by the same factor, so the hue stays exactly the same. Up to {@link #KNEE}, the curve changes nothing. That's
 *     the part that looks the same in the normal version of a video. Everything above rolls off softly, and reaches 1 at the brightest pixel of the video. With {@code x = (value - KNEE) / (1 - KNEE)}, squared, it's
 *     {@code KNEE + (1 - KNEE) * sqrt(x * (1 + x * highlightScale) / (1 + x))}. White of paper gets about 0.88. The brighter something is, the more white gets mixed in: {@code (1 - factor)²}. Otherwise, the inside of
 *     colored lamps would be a flat area.</li>
 * </ol>
 * The curve depends on the brightest pixel of the whole video only a little, and not at all on the current picture. So wrong information in the file does no harm, and the brightness never pumps or flickers.
 */
public final class LightMapping {

    /** How values turn into light. */
    public enum Transfer {

        /** Normal videos: {@code value ^ gamma}. */
        GAMMA,
        /** {@link ColorInfo#TRANSFER_PQ}. */
        PQ,
        /** {@link ColorInfo#TRANSFER_HLG}. This gives the light in front of the camera. After {@link #lightMatrix}, it has to get multiplied with {@code brightness ^ HLG_EXPONENT * HLG_PEAK} for the light of the screen. */
        HLG

    }

    /** Where the curve for highlights starts, as value for the screen. */
    public static final float KNEE = 0.6F;
    /** HLG with a value of 1 is this much brighter than white: 1000 cd/m². That's the screen that BT.2100 defines HLG for. */
    public static final float HLG_PEAK = 1000.0F / 203.0F;
    /** See {@link Transfer#HLG}. */
    public static final float HLG_EXPONENT = 0.2F;

    // Primaries of ITU-T H.273, together with the ones in ColorInfo
    private static final int PRIMARIES_DCI_P3 = 11;
    private static final int PRIMARIES_DISPLAY_P3 = 12;

    /** Brightness of white in HDR videos (BT.2408), in cd/m². */
    private static final double WHITE = 203.0D;
    /** The largest brightness that PQ can store, in cd/m². */
    private static final double PQ_PEAK = 10000.0D;
    /** The brightest pixel of videos that don't tell it. Most of them are made with 1000 or 4000 cd/m². */
    private static final float DEFAULT_PEAK = 1000.0F;
    /** Videos without any highlights still get a curve for this peak, because everything above it would lose its details if the value isn't exact. */
    private static final float MIN_PEAK = 400.0F;
    /** No HDR screen is darker than this, and nobody makes HDR videos that are. So smaller values are mistakes, for example in the unit, and say nothing about the video. */
    private static final float MIN_PLAUSIBLE_PEAK = 100.0F;

    /** What studio screens use for normal videos (BT.1886). */
    private static final float GAMMA_VIDEO = 2.4F;
    /** For sRGB and old NTSC videos. */
    private static final float GAMMA_COMPUTER = 2.2F;
    private static final int TRANSFER_GAMMA_22 = 4;
    private static final int TRANSFER_SRGB = 13;

    private static final float GAMUT_EDGE_HDR = 0.01F;
    /** Most videos with BT.2020 but without HDR only have the colors of normal screens, so they should stay as exact as possible. */
    private static final float GAMUT_EDGE_SDR = 0.004F;

    // PQ, value 16 in table 3 of H.273
    private static final double PQ_C1 = 107.0D / 128.0D;
    private static final double PQ_C2 = 2413.0D / 128.0D;
    private static final double PQ_C3 = 2392.0D / 128.0D;
    private static final double PQ_M = 2523.0D / 32.0D;
    private static final double PQ_N = 1305.0D / 8192.0D;
    // HLG, value 18 in table 3 of H.273
    private static final double HLG_A = 0.17883277D;
    private static final double HLG_B = 0.28466892D;
    private static final double HLG_C = 0.55991073D;

    /** ICtCp stores the light of three kinds of cells in the eye instead of red, green and blue (equations 14 to 16 of H.273). */
    private static final double[] BT_2020_TO_CELLS = {1688 / 4096.0D, 2146 / 4096.0D, 262 / 4096.0D, 683 / 4096.0D, 2951 / 4096.0D, 462 / 4096.0D, 99 / 4096.0D, 309 / 4096.0D, 3688 / 4096.0D};

    @NotNull
    public final Transfer transfer;
    /** The exponent for step 3, and for {@link Transfer#GAMMA}. */
    public final float gamma;
    /** Turns light of the video into light of the screen, see {@link ColorMatrices} for the order of the numbers. */
    public final double @NotNull [] lightMatrix;
    /** See step 2. */
    public final float gamutEdge;
    /** See step 4. */
    public final float highlightScale;
    /** If the video needs {@link ConstantLuminance} in front of step 1. */
    public final boolean constantLuminance;

    private LightMapping(@NotNull VideoColors colors, @NotNull ColorPrimaries primaries) {
        this.transfer = getTransfer(colors.transferCharacteristics());
        boolean computer = (colors.transferCharacteristics() == TRANSFER_SRGB) || (colors.transferCharacteristics() == TRANSFER_GAMMA_22);
        this.gamma = computer ? GAMMA_COMPUTER : GAMMA_VIDEO;
        this.gamutEdge = colors.isHdr() ? GAMUT_EDGE_HDR : GAMUT_EDGE_SDR;
        double peak = getPeak(colors.hdrMetadata(), this.transfer) / WHITE;
        double end = (Math.pow(peak, 1.0D / this.gamma) - KNEE) / (1.0D - KNEE);
        this.highlightScale = (float) Math.pow(end, -4.0D);
        this.constantLuminance = isConstantLuminance(colors);
        double[] matrix = primaries.convertTo(ColorPrimaries.BT_709);
        if (colors.matrixCoefficients() == ColorInfo.MATRIX_ICTCP) matrix = ColorMatrices.chain(ColorMatrices.invert(BT_2020_TO_CELLS), matrix);
        double scale = (this.transfer == Transfer.PQ) ? (PQ_PEAK / WHITE) : 1.0D;
        for (int i = 0; i < matrix.length; i++) matrix[i] *= scale;
        this.lightMatrix = matrix;
    }

    /**
     * @return NULL if the video has the colors of normal screens. Then the result of {@link YuvMatrix} is everything that's needed.
     */
    @Nullable
    public static LightMapping create(@NotNull VideoColors colors) {
        ColorPrimaries primaries = getPrimaries(colors);
        if ((primaries == ColorPrimaries.BT_709) && !colors.isHdr() && !isConstantLuminance(colors)) return null;
        return new LightMapping(colors, primaries);
    }

    /**
     * Only BT.2020 and P3 are different enough from normal screens. Nobody sees the difference to the primaries of SD videos: the colors of a color chart change by a CIEDE2000 of 1 on average. All others are nearly
     * always wrong information in the file.
     */
    @NotNull
    private static ColorPrimaries getPrimaries(VideoColors colors) {
        return switch (colors.primaries()) {
            case ColorInfo.PRIMARIES_BT_2020 -> ColorPrimaries.BT_2020;
            // DCI-P3 is for cinemas and has a greenish white. A screen shows it with its own white, so it's the same as Display P3
            case PRIMARIES_DCI_P3, PRIMARIES_DISPLAY_P3 -> ColorPrimaries.DISPLAY_P3;
            case VideoColors.UNSPECIFIED -> colors.isBt2020() ? ColorPrimaries.BT_2020 : ColorPrimaries.BT_709;
            default -> ColorPrimaries.BT_709;
        };
    }

    /**
     * Constant luminance only exists for normal videos. {@link YuvMatrix} handles HDR videos like all others with BT.2020.
     */
    private static boolean isConstantLuminance(VideoColors colors) {
        return (colors.matrixCoefficients() == ColorInfo.MATRIX_BT_2020_CONSTANT) && !colors.isHdr();
    }

    private static Transfer getTransfer(int transferCharacteristics) {
        return switch (transferCharacteristics) {
            case ColorInfo.TRANSFER_PQ -> Transfer.PQ;
            case ColorInfo.TRANSFER_HLG -> Transfer.HLG;
            default -> Transfer.GAMMA;
        };
    }

    /**
     * How bright the video gets, in cd/m². The person who made the video didn't see anything above the peak of the screen, so the smaller value counts.
     */
    private static double getPeak(HdrMetadata metadata, Transfer transfer) {
        if (transfer == Transfer.HLG) return HLG_PEAK * WHITE;
        float display = (metadata.displayPeak() >= MIN_PLAUSIBLE_PEAK) ? metadata.displayPeak() : Float.MAX_VALUE;
        float content = (metadata.contentPeak() >= MIN_PLAUSIBLE_PEAK) ? metadata.contentPeak() : Float.MAX_VALUE;
        float peak = Math.min(display, content);
        return (peak == Float.MAX_VALUE) ? DEFAULT_PEAK : Math.max(MIN_PEAK, Math.min(PQ_PEAK, peak));
    }

    /**
     * Turns a value of a color channel into light. The result needs {@link #lightMatrix}.
     *
     * @param value From 0 to 1.
     */
    public double toLight(double value) {
        return switch (this.transfer) {
            case GAMMA -> Math.pow(value, this.gamma);
            case PQ -> {
                double power = Math.pow(value, 1.0D / PQ_M);
                yield Math.pow(Math.max(0.0D, power - PQ_C1) / (PQ_C2 - (PQ_C3 * power)), 1.0D / PQ_N);
            }
            case HLG -> (value <= 0.5D) ? (value * value / 3.0D) : ((Math.exp((value - HLG_C) / HLG_A) + HLG_B) / 12.0D);
        };
    }

}
