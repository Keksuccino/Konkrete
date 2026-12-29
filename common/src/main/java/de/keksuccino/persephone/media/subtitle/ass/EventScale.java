package de.keksuccino.persephone.media.subtitle.ass;

/**
 * How large things are on the screen for one kind of event, see {@link ScreenGeometry}.
 *
 * @param x Pixels per unit of the script.
 * @param spacing The same for additional space between characters, which is horizontal.
 * @param borderX The same for borders and shadows, which can also have the size of the video as their unit.
 * @param layoutX Pixels per pixel of the video that the author worked with. Used for blurs.
 */
record EventScale(double x, double y, double spacing, double borderX, double borderY, double layoutX, double layoutY) {
}
