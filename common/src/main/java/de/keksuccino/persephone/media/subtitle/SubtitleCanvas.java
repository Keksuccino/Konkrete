package de.keksuccino.persephone.media.subtitle;

/**
 * The area that subtitles get drawn for, and where the video is in it. (0, 0) is the top left corner of the visible area.<br><br>
 *
 * All sizes are pixels of the screen (or whatever the subtitles get drawn for) and not GUI units, so text is as sharp as possible, no matter how small the video is.<br><br>
 *
 * <b>Keep all values the same as long as possible.</b> Every change means that everything visible has to get drawn again. If the size is animated, draw the subtitles in one size and scale the images.
 * A new object with the same values is no change.
 *
 * @param width Width of the visible area. If it's 0, there is nothing to draw and the result is always empty. The same counts for the height and for the size of the video.
 * @param videoX Where the left edge of the video is in the visible area. Negative if a part of the video is cut off, positive if there are bars next to it.
 * @param videoWidth Width of the complete video on the screen, with the parts that are cut off.
 * @param storageWidth Width of the video in its file, no matter how large it is on the screen. ASS subtitles need it for blurs, 3D rotations, the speed of moving text, and for videos whose pixels
 * aren't squares. PGS subtitles need it to find the right place if the black bars of the video got cut off. 0 if it's unknown.
 * @param bt709 If the video uses the colors of BT.709 with limited range, like nearly all HD videos. The colors of many ASS subtitles only fit to such a video after a correction. False if it's
 * unknown.
 */
public record SubtitleCanvas(int width, int height, int videoX, int videoY, int videoWidth, int videoHeight, int storageWidth, int storageHeight, boolean bt709) {

    /**
     * For a video that fills the complete visible area. {@link #bt709()} is false, so signs of ASS subtitles can have slightly different colors than an HD video around them. Use the other constructor
     * to avoid that.
     *
     * @param storageWidth Width of the video in its file, not on the screen. 0 if it's unknown.
     */
    public SubtitleCanvas(int width, int height, int storageWidth, int storageHeight) {
        this(width, height, 0, 0, width, height, storageWidth, storageHeight, false);
    }

}
