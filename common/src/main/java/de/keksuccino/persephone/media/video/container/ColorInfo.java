package de.keksuccino.persephone.media.video.container;

/**
 * What a file says about the colors of its video. The video data itself can say something else, and it's what counts. So {@link de.keksuccino.persephone.media.video.decoder.DecodedPicture#colors} has
 * the right ones for showing a picture.<br>
 * The numbers of the first three values are the ones of ITU-T H.273. The usual ones for the primaries and the matrix are 1 = BT.709 (HD videos), 5 and 6 = BT.601 (SD videos), and 9 = BT.2020 (mostly
 * HDR videos).
 *
 * @param primaries Which red, green and blue the colors are made of. {@link #UNSPECIFIED} if the file doesn't tell it.
 * @param transferCharacteristics How the brightness is stored. HDR videos have 16 (PQ) or 18 (HLG) here, see {@link #isHdr()}. {@link #UNSPECIFIED} if the file doesn't tell it.
 * @param matrixCoefficients How to turn the YUV pixels into RGB. {@link #UNSPECIFIED} if the file doesn't tell it.
 * @param range Which values the pixels use: 0 = unspecified, 1 = limited (16 to 235), 2 = full (0 to 255), 3 = defined by the matrix and transfer function.
 * @param bitsPerChannel 0 = unspecified.
 */
public record ColorInfo(int primaries, int transferCharacteristics, int matrixCoefficients, int range, int bitsPerChannel) {

    /**
     * The file doesn't tell the value. Only for the primaries, the transfer characteristics and the matrix coefficients. The range and the bits per channel have 0 for that, and a range of 2 means
     * full.
     */
    public static final int UNSPECIFIED = 2;

    /** For files that don't tell anything about their colors. */
    public static final ColorInfo UNKNOWN = new ColorInfo(UNSPECIFIED, UNSPECIFIED, UNSPECIFIED, 0, 0);
    private static final int TRANSFER_PQ = 16;
    private static final int TRANSFER_HLG = 18;

    /**
     * If the colors are made for HDR screens (PQ or HLG), so they look wrong on normal ones.
     */
    public boolean isHdr() {
        return (this.transferCharacteristics == TRANSFER_PQ) || (this.transferCharacteristics == TRANSFER_HLG);
    }

}
