package de.keksuccino.persephone.media.subtitle.vtt.css;

import de.keksuccino.persephone.media.subtitle.srt.SubtitleStyle;

/**
 * The area that cues get placed in, in pixels of the canvas. Most sizes in style sheets depend on it.
 */
public record Viewport(double width, double height) {

    /** The size of text without a style sheet, relative to the smaller side of the area. That's 5vh for all videos that aren't higher than wide. */
    private static final double FONT_SIZE = 0.05;

    private double getSmallerSide() {
        return Math.min(this.width, this.height);
    }

    /**
     * How many pixels one pixel of a style sheet ({@code 1px}) has. In a browser, that depends on the size of the video in the page, which nobody knows here. So sizes in pixels grow and shrink with the video, like all other ones.
     * They are right for a video with a height of {@value SubtitleStyle#HEIGHT}.
     */
    double getPixelScale() {
        return this.getSmallerSide() / SubtitleStyle.HEIGHT;
    }

    /**
     * The size of the text if no style sheet says something else.
     */
    public double getFontSize() {
        return this.getSmallerSide() * FONT_SIZE;
    }

}
