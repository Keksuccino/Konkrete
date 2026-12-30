package de.keksuccino.persephone.media.video.container;

import org.jetbrains.annotations.NotNull;

/**
 * What a file says about the colors of its video. The video data itself can say something else, and it's what counts. So {@link de.keksuccino.persephone.media.video.decoder.DecodedPicture#colors} has
 * the right ones for showing a picture.<br>
 * The numbers of the first three values are the ones of ITU-T H.273. The usual ones for the primaries and the matrix are 1 = BT.709 (HD videos), 5 and 6 = BT.601 (SD videos), and 9 = BT.2020 (mostly
 * HDR videos).
 *
 * @param primaries Which red, green and blue the colors are made of. {@link #UNSPECIFIED} if the file doesn't tell it.
 * @param transferCharacteristics How the brightness is stored. HDR videos have {@link #TRANSFER_PQ} or {@link #TRANSFER_HLG} here, see {@link #isHdr()}. {@link #UNSPECIFIED} if the file doesn't tell it.
 * @param matrixCoefficients How to turn the YUV pixels into RGB. {@link #UNSPECIFIED} if the file doesn't tell it.
 * @param range Which values the pixels use: 0 = unspecified, 1 = limited (16 to 235), 2 = full (0 to 255), 3 = defined by the matrix and transfer function.
 * @param bitsPerChannel 0 = unspecified.
 * @param chromaPosition Where the chroma pixels are.
 * @param hdrMetadata How bright the video gets. Only useful for HDR videos.
 */
public record ColorInfo(int primaries, int transferCharacteristics, int matrixCoefficients, int range, int bitsPerChannel, @NotNull ChromaPosition chromaPosition, @NotNull HdrMetadata hdrMetadata) {

    /**
     * The file doesn't tell the value. Only for the primaries, the transfer characteristics and the matrix coefficients. The range and the bits per channel have 0 for that, and a range of 2 means
     * full.
     */
    public static final int UNSPECIFIED = 2;
    /** The primaries of BT.2020, which nearly all HDR videos have. */
    public static final int PRIMARIES_BT_2020 = 9;
    /** The matrix coefficients of BT.2020, which nearly all HDR videos have. */
    public static final int MATRIX_BT_2020 = 9;
    /** Matrix coefficients for videos with BT.2020 and constant luminance: the brightness gets calculated from linear light. They are very rare. */
    public static final int MATRIX_BT_2020_CONSTANT = 10;
    /** Matrix coefficients for HDR videos that store ICtCp instead of YUV. They are very rare. */
    public static final int MATRIX_ICTCP = 14;
    /** The transfer characteristics of most HDR videos, like HDR10 (SMPTE ST 2084). Every value stands for a fixed brightness of the screen. */
    public static final int TRANSFER_PQ = 16;
    /** The transfer characteristics of HDR videos from TV stations and many cameras (hybrid log-gamma). The brightness depends on the screen. */
    public static final int TRANSFER_HLG = 18;

    /** For files that don't tell anything about their colors. */
    public static final ColorInfo UNKNOWN = new ColorInfo(UNSPECIFIED, UNSPECIFIED, UNSPECIFIED, 0, 0, ChromaPosition.UNSPECIFIED, HdrMetadata.UNKNOWN);

    /**
     * If the colors are made for HDR screens (PQ or HLG). Showing them on a normal screen needs a conversion, which {@link de.keksuccino.persephone.media.video.decoder.DecodedPicture#toArgb()} and the
     * video player do on their own.
     */
    public boolean isHdr() {
        return isHdr(this.transferCharacteristics);
    }

    public static boolean isHdr(int transferCharacteristics) {
        return (transferCharacteristics == TRANSFER_PQ) || (transferCharacteristics == TRANSFER_HLG);
    }

    @NotNull
    public ColorInfo withMatrix(int matrixCoefficients) {
        return new ColorInfo(this.primaries, this.transferCharacteristics, matrixCoefficients, this.range, this.bitsPerChannel, this.chromaPosition, this.hdrMetadata);
    }

    @NotNull
    public ColorInfo withHdrMetadata(@NotNull HdrMetadata hdrMetadata) {
        return new ColorInfo(this.primaries, this.transferCharacteristics, this.matrixCoefficients, this.range, this.bitsPerChannel, this.chromaPosition, hdrMetadata);
    }

}
