package de.keksuccino.persephone.media.video.container;

/**
 * Where a chroma pixel is, compared to the luma pixels it belongs to. It only matters in directions with half as many chroma pixels as luma pixels. In 4:2:0 video, one chroma pixel belongs to 2x2 luma
 * pixels, but its center doesn't have to be in the middle of them. With the wrong position, colors are shifted by up to half a pixel.
 */
public enum ChromaPosition {

    /** The video doesn't tell it. {@link de.keksuccino.persephone.media.video.decoder.VideoColors#findChromaPosition()} guesses it then. */
    UNSPECIFIED(0.0F, 0.5F),
    /** At the left luma pixels, vertically between both of them. The normal position for SDR video. */
    LEFT(0.0F, 0.5F),
    /** In the middle of the luma pixels, like in JPEG images. */
    CENTER(0.5F, 0.5F),
    /** At the top left luma pixel. The normal position for video with BT.2020. */
    TOP_LEFT(0.0F, 0.0F),
    /** At the upper luma pixels, horizontally between both of them. */
    TOP(0.5F, 0.0F);

    /** Distance from the center of the top left luma pixel to the center of the chroma pixel, in luma pixels. */
    public final float x;
    /** Distance from the center of the top left luma pixel to the center of the chroma pixel, in luma pixels. */
    public final float y;

    ChromaPosition(float x, float y) {
        this.x = x;
        this.y = y;
    }

}
