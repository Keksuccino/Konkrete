package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The visible area of a video in the GUI, in GUI units. Subtitles only look sharp if every pixel of them is exactly one pixel of the screen, so this does the math for that.
 */
record SubtitleArea(float x, float y, float width, float height) {

    /** Subtitles for larger areas get drawn a bit smaller and scaled up. That's more than a 4K screen has. */
    private static final int MAX_CANVAS_PIXELS = 4096 * 2304;
    private static final int MAX_CANVAS_SIZE = 8192;

    /**
     * Moves all edges to the closest pixels of the screen. Only works for poses without rotation.
     *
     * @param scale How many pixels of the screen one GUI unit has.
     * @param translationX Where the pose moves the origin to, in pixels of the screen.
     */
    @NotNull
    SubtitleArea alignToPixels(float scale, float translationX, float translationY) {
        long left = toPixel(this.x, scale, translationX);
        long top = toPixel(this.y, scale, translationY);
        long right = toPixel(this.x + this.width, scale, translationX);
        long bottom = toPixel(this.y + this.height, scale, translationY);
        return new SubtitleArea((left - translationX) / scale, (top - translationY) / scale, (right - left) / scale, (bottom - top) / scale);
    }

    private static long toPixel(float coordinate, float scale, float translation) {
        return Math.round(((double) coordinate * scale) + translation);
    }

    /**
     * Creates the canvas for this area.
     *
     * @param scale How many pixels of the screen one GUI unit has.
     * @param videoScaleX How much wider the complete video is than the visible area, 1 if nothing is cut off. A factor and not a size, because it has to fit to the area after {@link #alignToPixels(float, float, float)}.
     * @param storageWidth Width of the video in the file.
     * @return NULL if the area is smaller than a pixel.
     */
    @Nullable
    SubtitleCanvas createCanvas(float scale, double videoScaleX, double videoScaleY, int storageWidth, int storageHeight, boolean bt709) {
        double screenWidth = (double) this.width * scale;
        double screenHeight = (double) this.height * scale;
        double reduction = Math.min(1.0D, Math.min(Math.sqrt(MAX_CANVAS_PIXELS / (screenWidth * screenHeight)), MAX_CANVAS_SIZE / Math.max(screenWidth, screenHeight)));
        int canvasWidth = (int) Math.round(screenWidth * reduction);
        int canvasHeight = (int) Math.round(screenHeight * reduction);
        if ((canvasWidth <= 0) || (canvasHeight <= 0)) return null;
        int videoWidth = (int) Math.round(canvasWidth * videoScaleX);
        int videoHeight = (int) Math.round(canvasHeight * videoScaleY);
        return new SubtitleCanvas(canvasWidth, canvasHeight, (canvasWidth - videoWidth) / 2, (canvasHeight - videoHeight) / 2, videoWidth, videoHeight, storageWidth, storageHeight, bt709);
    }

}
