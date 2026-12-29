package de.keksuccino.persephone.media.subtitle.pgs;

import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * Decodes images, and keeps the ones of the last drawing, because the next one often has the same with other colors or at another place. A drawing is a call of {@link PgsRenderer#render} for which
 * something changed.
 */
final class ImageCache {

    /** Memory for larger images doesn't get kept. They are very rare. */
    private static final int MAX_FREE_SIZE = 4 * 1024 * 1024;

    private List<IndexedImage> images = new ArrayList<>();
    private List<IndexedImage> lastImages = new ArrayList<>();
    /** Memory of an image that nobody needs anymore. */
    private byte[] free = new byte[0];

    /**
     * Returns the decoded image. It only gets decoded if neither this drawing nor the last one had it, otherwise it's the same object again.
     */
    @NotNull
    IndexedImage get(@NotNull GraphicsObject object) {
        IndexedImage image = find(this.images, object);
        if (image != null) return image;
        image = find(this.lastImages, object);
        if (image == null) {
            image = new IndexedImage(object, this.free);
            if (image.pixels == this.free) this.free = new byte[0];
        }
        this.images.add(image);
        return image;
    }

    private static IndexedImage find(List<IndexedImage> images, GraphicsObject object) {
        for (IndexedImage image : images) {
            if (image.object.isSame(object)) return image;
        }
        return null;
    }

    /**
     * Has to be called at the end of every drawing. Images of the last drawing that this one didn't need can lose their memory to new images, so nothing may use them anymore.
     */
    void endFrame() {
        for (IndexedImage image : this.lastImages) {
            if (!this.images.contains(image) && image.pixels.length > this.free.length && image.pixels.length <= MAX_FREE_SIZE) this.free = image.pixels;
        }
        List<IndexedImage> unused = this.lastImages;
        this.lastImages = this.images;
        this.images = unused;
        this.images.clear();
    }

}
