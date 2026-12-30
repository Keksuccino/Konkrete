package de.keksuccino.persephone.media.subtitle.vtt.css;

import org.jetbrains.annotations.NotNull;

/**
 * One shadow of a text, in pixels.
 *
 * @param x How far it's moved to the right. The same direction on the screen for vertical text.
 * @param blur The radius of the blur, which is two times its standard deviation.
 */
public record TextShadow(double x, double y, double blur, @NotNull CssColor color) {
}
