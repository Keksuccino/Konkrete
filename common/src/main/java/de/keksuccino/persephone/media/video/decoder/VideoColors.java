package de.keksuccino.persephone.media.video.decoder;

import de.keksuccino.persephone.media.video.container.ColorInfo;
import org.jetbrains.annotations.NotNull;

/**
 * What the YUV pixels of a picture mean. The numbers are the ones of ITU-T H.273.<br><br>
 *
 * Normally, nobody has to look at them. {@link DecodedPicture#toArgb()} turns a whole picture into RGB, and {@link YuvMatrix#create(VideoColors, int)} returns the numbers for doing that in a shader.
 * Both only know the colors of BT.601, BT.709 and RGB videos, and they don't convert HDR.
 *
 * @param matrixCoefficients How to turn YUV into RGB, {@link #UNSPECIFIED} if the video doesn't tell it.
 * @param fullRange If the pixels use all values from 0 to 255, instead of 16 to 235 for luma and 16 to 240 for chroma.
 * @param monochrome If there are only luma pixels.
 * @param chromaColocated If the chroma pixels are at the position of the top left one of their four luma pixels. Otherwise, they are vertically between the two left ones.
 * @param hdr If the colors are made for HDR screens (PQ or HLG). Showing the pixels as SDR gives wrong colors then. {@link de.keksuccino.persephone.media.video.VideoDecoders#prepare} refuses HDR
 *            videos, but not every file tells it that early, so it can also be true for pictures.
 */
public record VideoColors(int matrixCoefficients, boolean fullRange, boolean monochrome, boolean chromaColocated, boolean hdr) {

    /** The matrix coefficients of a video that doesn't tell them. */
    public static final int UNSPECIFIED = ColorInfo.UNSPECIFIED;
    /** The matrix coefficients of RGB video: the planes are green, blue and red. */
    public static final int IDENTITY = 0;
    /** Colors of a video that doesn't tell anything about them. */
    public static final VideoColors UNKNOWN = new VideoColors(UNSPECIFIED, false, false, false, false);

    /**
     * Fills in the matrix from the file if the video data doesn't have it. Everything else stays the same.
     */
    @NotNull
    public VideoColors withMatrixFrom(@NotNull ColorInfo file) {
        // A picture with fewer chroma pixels can't be RGB, so this value in a file is always a mistake
        if ((this.matrixCoefficients != UNSPECIFIED) || (file.matrixCoefficients() == UNSPECIFIED) || (file.matrixCoefficients() == IDENTITY)) return this;
        return new VideoColors(file.matrixCoefficients(), this.fullRange, this.monochrome, this.chromaColocated, this.hdr);
    }

}
