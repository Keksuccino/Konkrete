package de.keksuccino.persephone.media.subtitle.pgs;

import org.jetbrains.annotations.NotNull;

/**
 * A rectangle of an image and its place in the frame of the composition. The rectangle is never empty and never goes over the edges of the image.
 *
 * @param sourceX Where the rectangle starts in the image.
 * @param x Where it is in the frame.
 */
record Layer(@NotNull IndexedImage image, int sourceX, int sourceY, int x, int y, int width, int height) {

    int right() {
        return this.x + this.width;
    }

    int bottom() {
        return this.y + this.height;
    }

    @NotNull
    Layer move(int offsetX, int offsetY) {
        return new Layer(this.image, this.sourceX, this.sourceY, this.x + offsetX, this.y + offsetY, this.width, this.height);
    }

}
