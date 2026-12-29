package de.keksuccino.persephone.media.subtitle.pgs;

import de.keksuccino.persephone.media.subtitle.SubtitleCanvas;
import org.jetbrains.annotations.NotNull;

/**
 * Where the frame of a composition is on the canvas. A pixel of the frame is {@code scaleX * scaleY} pixels large on the canvas.
 *
 * @param frameWidth Size of the frame. Never 0.
 * @param x Position of the upper left corner of the frame. Always whole pixels, so graphics that don't get scaled stay sharp.
 */
record FrameGeometry(int frameWidth, int frameHeight, double scaleX, double scaleY, int x, int y) {

    /**
     * Finds the frame of a composition. Normally, that's the size that the composition has. The frame gets the size of the video instead in two cases:
     * <ul>
     *     <li>The composition has no size.</li>
     *     <li>Images start outside of its size, but inside of the video. Discs don't allow that, so the size is wrong.</li>
     * </ul>
     *
     * @param canvas Its video must not have an empty area.
     */
    @NotNull
    static FrameGeometry of(@NotNull Composition composition, @NotNull SubtitleCanvas canvas) {
        int width = composition.width();
        int height = composition.height();
        boolean storageKnown = canvas.storageWidth() > 0 && canvas.storageHeight() > 0;
        int videoWidth = storageKnown ? canvas.storageWidth() : canvas.videoWidth();
        int videoHeight = storageKnown ? canvas.storageHeight() : canvas.videoHeight();
        boolean sizeMissing = width <= 0 || height <= 0;
        boolean videoUsed = sizeMissing || (!composition.fitsInto(width, height) && composition.fitsInto(videoWidth, videoHeight));
        return videoUsed ? of(videoWidth, videoHeight, canvas) : of(width, height, canvas);
    }

    /**
     * The frame has the size of the video on the disc, but the video in the file often has another one:
     * <ul>
     *     <li>It got scaled. Then the frame covers it exactly.</li>
     *     <li>Its black bars got cut off, for example 1920x800 of 1920x1080. Then the frame is larger than the video, with the video in its middle.</li>
     * </ul>
     *
     * @param frameWidth Not 0, like the height.
     * @param canvas Its video must not have an empty area.
     */
    @NotNull
    static FrameGeometry of(int frameWidth, int frameHeight, @NotNull SubtitleCanvas canvas) {
        int videoWidth = canvas.videoWidth();
        int videoHeight = canvas.videoHeight();
        boolean storageKnown = canvas.storageWidth() > 0 && canvas.storageHeight() > 0;
        // Videos with pixels that aren't squares have two shapes, the one in the file and the one on the screen
        boolean sameShape = hasShape(frameWidth, frameHeight, videoWidth, videoHeight) || (storageKnown && hasShape(frameWidth, frameHeight, canvas.storageWidth(), canvas.storageHeight()));
        double scaleX = (double) videoWidth / frameWidth;
        double scaleY = (double) videoHeight / frameHeight;
        if (!sameShape) {
            // The pixels of 1920x1080 and 1280x720 are squares. All other frames belong to videos of DVDs and have the same pixels as the video.
            boolean square = !storageKnown || frameWidth * 9 == frameHeight * 16;
            double pixelWidth = square ? 1.0 : (double) videoWidth / canvas.storageWidth();
            double pixelHeight = square ? 1.0 : (double) videoHeight / canvas.storageHeight();
            double scale = Math.max(scaleX / pixelWidth, scaleY / pixelHeight);
            scaleX = scale * pixelWidth;
            scaleY = scale * pixelHeight;
        }
        int x = canvas.videoX() + (int) Math.round((videoWidth - frameWidth * scaleX) * 0.5);
        int y = canvas.videoY() + (int) Math.round((videoHeight - frameHeight * scaleY) * 0.5);
        return new FrameGeometry(frameWidth, frameHeight, scaleX, scaleY, x, y);
    }

    /**
     * If a size has the same aspect ratio as the frame, except for what gets lost by rounding it to whole pixels.
     */
    private static boolean hasShape(int frameWidth, int frameHeight, int width, int height) {
        return Math.abs((long) width * frameHeight - (long) height * frameWidth) <= Math.max(frameWidth, frameHeight);
    }

    /**
     * Makes the frame smaller around the middle of the canvas.
     */
    @NotNull
    FrameGeometry shrink(double factor, @NotNull SubtitleCanvas canvas) {
        int x = (int) Math.round(canvas.width() * 0.5 * (1.0 - factor) + this.x * factor);
        int y = (int) Math.round(canvas.height() * 0.5 * (1.0 - factor) + this.y * factor);
        return new FrameGeometry(this.frameWidth, this.frameHeight, this.scaleX * factor, this.scaleY * factor, x, y);
    }

    /**
     * Where the frame ends on the canvas.
     */
    double right() {
        return this.x + this.frameWidth * this.scaleX;
    }

    double bottom() {
        return this.y + this.frameHeight * this.scaleY;
    }

}
