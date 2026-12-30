package de.keksuccino.persephone.media.subtitle.vtt.css;

import org.jetbrains.annotations.NotNull;

/**
 * A length of a style sheet, which only gets a fixed size together with the text and the video that it belongs to.
 */
@FunctionalInterface
interface CssLength {

    CssLength ZERO = context -> 0.0;
    /** The size of text in web pages ({@code font-size: medium}) in pixels of the style sheet. */
    double MEDIUM_FONT_SIZE = 16.0;

    /**
     * @return In pixels of the canvas.
     */
    double toPixels(@NotNull Context context);

    /**
     * What lengths can depend on, all in pixels of the canvas.
     *
     * @param fontSize What {@code 1em} is.
     * @param percentBase What {@code 100%} is.
     */
    record Context(@NotNull Viewport viewport, double fontSize, double percentBase) {
    }

}
