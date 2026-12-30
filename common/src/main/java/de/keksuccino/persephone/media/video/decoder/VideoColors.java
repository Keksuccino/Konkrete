package de.keksuccino.persephone.media.video.decoder;

import de.keksuccino.persephone.media.video.container.ChromaPosition;
import de.keksuccino.persephone.media.video.container.ColorInfo;
import de.keksuccino.persephone.media.video.container.HdrMetadata;
import org.jetbrains.annotations.NotNull;

/**
 * What the YUV pixels of a picture mean. The numbers are the ones of ITU-T H.273.<br><br>
 *
 * Normally, nobody has to look at them. {@link DecodedPicture#toArgb()} turns a whole picture into RGB for a normal screen, no matter which colors it has. {@link YuvMatrix#create} returns the numbers for
 * doing the first step of that in a shader, which is everything that most videos need.
 *
 * @param primaries Which red, green and blue the colors are made of, {@link #UNSPECIFIED} if the video doesn't tell it.
 * @param transferCharacteristics How the brightness is stored, {@link #UNSPECIFIED} if the video doesn't tell it. {@link #isHdr()} tells if it's one for HDR.
 * @param matrixCoefficients How to turn YUV into RGB, {@link #UNSPECIFIED} if the video doesn't tell it.
 * @param fullRange If the pixels use all values from 0 to 255, instead of 16 to 235 for luma and 16 to 240 for chroma. With more bits, these numbers are larger by the same factor.
 * @param monochrome If there are only luma pixels.
 * @param chromaPosition Where the chroma pixels are, compared to the luma pixels.
 * @param hdrMetadata How bright the video gets. Only matters for HDR videos.
 */
public record VideoColors(int primaries, int transferCharacteristics, int matrixCoefficients, boolean fullRange, boolean monochrome, @NotNull ChromaPosition chromaPosition, @NotNull HdrMetadata hdrMetadata) {

    /** The number for primaries, transfer characteristics and matrix coefficients that a video doesn't tell. */
    public static final int UNSPECIFIED = ColorInfo.UNSPECIFIED;
    /** The matrix coefficients of RGB video: the planes are green, blue and red. */
    public static final int IDENTITY = 0;
    /** Colors of a video that doesn't tell anything about them. */
    public static final VideoColors UNKNOWN = new VideoColors(UNSPECIFIED, UNSPECIFIED, UNSPECIFIED, false, false, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN);

    /**
     * If the colors are made for HDR screens (PQ or HLG).
     */
    public boolean isHdr() {
        return ColorInfo.isHdr(this.transferCharacteristics);
    }

    /**
     * If something tells that the video follows BT.2020, or BT.2100, which is the same with HDR.
     */
    public boolean isBt2020() {
        return this.isHdr() || (this.primaries == ColorInfo.PRIMARIES_BT_2020) || switch (this.matrixCoefficients) {
            case ColorInfo.MATRIX_BT_2020, ColorInfo.MATRIX_BT_2020_CONSTANT, ColorInfo.MATRIX_ICTCP -> true;
            default -> false;
        };
    }

    /**
     * Like {@link #chromaPosition()}, but if the video doesn't tell the position, this returns the one that most likely is right.
     */
    @NotNull
    public ChromaPosition findChromaPosition() {
        if (this.chromaPosition != ChromaPosition.UNSPECIFIED) return this.chromaPosition;
        // BT.2020 is the only one that defines another position than the normal one
        return this.isBt2020() ? ChromaPosition.TOP_LEFT : ChromaPosition.LEFT;
    }

    /**
     * Fills in everything from the file that the video data doesn't have. The range stays the same, because the video data always has it.
     */
    @NotNull
    public VideoColors withMissingFrom(@NotNull ColorInfo file) {
        int primaries = (this.primaries == UNSPECIFIED) ? file.primaries() : this.primaries;
        int transferCharacteristics = (this.transferCharacteristics == UNSPECIFIED) ? file.transferCharacteristics() : this.transferCharacteristics;
        int matrixCoefficients = this.matrixCoefficients;
        if (matrixCoefficients == UNSPECIFIED) {
            // HDR videos and all others with BT.2020 don't use the matrix of normal videos, so it would be a mistake or a guess
            boolean normal = !ColorInfo.isHdr(transferCharacteristics) && (primaries != ColorInfo.PRIMARIES_BT_2020);
            // Videos with RGB always tell it in their data, so that's a mistake too
            if ((file.matrixCoefficients() != IDENTITY) && (normal || (file.matrixCoefficients() >= ColorInfo.MATRIX_BT_2020))) matrixCoefficients = file.matrixCoefficients();
        }
        ChromaPosition chromaPosition = (this.chromaPosition == ChromaPosition.UNSPECIFIED) ? file.chromaPosition() : this.chromaPosition;
        return new VideoColors(primaries, transferCharacteristics, matrixCoefficients, this.fullRange, this.monochrome, chromaPosition, this.hdrMetadata.withMissingFrom(file.hdrMetadata()));
    }

    @NotNull
    public VideoColors withHdrMetadata(@NotNull HdrMetadata hdrMetadata) {
        return new VideoColors(this.primaries, this.transferCharacteristics, this.matrixCoefficients, this.fullRange, this.monochrome, this.chromaPosition, hdrMetadata);
    }

}
