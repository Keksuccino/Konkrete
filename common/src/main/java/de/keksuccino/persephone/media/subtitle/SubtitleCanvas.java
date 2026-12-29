package de.keksuccino.persephone.media.subtitle;

/**
 * What subtitles get drawn on. All sizes are pixels of the screen (or whatever the subtitles get drawn for), so text is as sharp as possible, no matter how small the video is.
 *
 * @param width Width of the visible area.
 * @param videoX Where the left edge of the video is in the visible area. Negative if a part of the video is cut off, positive if there are bars next to it.
 * @param videoWidth Width of the complete video on the screen.
 * @param storageWidth Width of the video in the file. Some effects of ASS subtitles depend on it. 0 if it's unknown.
 * @param bt709 If the video uses the colors of BT.709 with limited range, like nearly all HD videos. The colors of many ASS subtitles only fit to such a video after a correction.
 */
public record SubtitleCanvas(int width, int height, int videoX, int videoY, int videoWidth, int videoHeight, int storageWidth, int storageHeight, boolean bt709) {

    /**
     * For a video that fills the complete visible area, without a correction of colors.
     */
    public SubtitleCanvas(int width, int height, int storageWidth, int storageHeight) {
        this(width, height, 0, 0, width, height, storageWidth, storageHeight, false);
    }

}
