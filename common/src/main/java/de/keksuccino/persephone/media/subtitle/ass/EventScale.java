package de.keksuccino.persephone.media.subtitle.ass;

/**
 * How large things are on the screen. {@link ScreenGeometry} has two of them: one for placed events, which grow together with the video, and one for dialogue. If dialogue can use the bars around the
 * video ({@link ScreenGeometry#useBars}), its scale comes from the largest size of the video that fits completely on the screen. Otherwise, both are the same.<br>
 * There are several numbers, because not everything in a script has the same unit.
 *
 * @param x Pixels per unit of the script. Another value than Y if the script has another aspect ratio than its video.
 * @param spacing For the additional space between characters, which is horizontal. The same as X, but the same as Y for plain text like SRT, because the aspect ratio of its script means nothing.
 * @param borderX For borders and shadows. The same as X, but the same as the layout scale if the script has its borders in pixels of the video. For plain text, both directions have the vertical
 * scale.
 * @param layoutX Pixels per pixel of the video that the author worked with. For blurs, and for the camera of 3D rotations.
 */
record EventScale(double x, double y, double spacing, double borderX, double borderY, double layoutX, double layoutY) {
}
