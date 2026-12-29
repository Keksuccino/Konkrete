/**
 * Image subtitles of Blu-ray discs: PGS, the Presentation Graphic Stream. {@link de.keksuccino.persephone.media.subtitle.pgs.PgsRenderer} draws them, {@link de.keksuccino.persephone.media.subtitle.pgs.PgsPackets} has what
 * containers need to know about packets.<br><br>
 *
 * The way from a packet to an image:
 * <ol>
 *     <li>Every packet, or a part of a {@link SupFile}, is a {@link DisplaySet}. The {@link Timeline} finds the right one for a time.</li>
 *     <li>It can use things of the display sets before it. An {@link Epoch} goes through all of them that are needed, and then knows the {@link Composition}, its palette and its images, still compressed as
 *     {@link GraphicsObject}s.</li>
 *     <li>The {@link ImageCache} decodes them to {@link IndexedImage}s, and {@link PaletteColors} turns the palette into colors.</li>
 *     <li>The visible parts of the images are {@link Layer}s with a place in the frame. {@link FrameGeometry} tells where that frame is on the canvas, and {@link LayerFitter} moves layers that would be cut off.</li>
 *     <li>Layers that touch each other become one {@link LayerGroup}. The {@link LayerDrawer} scales every group with the weights of a {@link FilterAxis}, which gives one image per group.</li>
 * </ol>
 *
 * The format is described in the patents US 2009/0185789 (segments, epochs and effects), US 8638861 (the fields of the segments) and US 7912305 (run length encoding).
 */
package de.keksuccino.persephone.media.subtitle.pgs;
