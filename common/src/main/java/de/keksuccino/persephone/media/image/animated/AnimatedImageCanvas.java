package de.keksuccino.persephone.media.image.animated;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * Draws the frames of an image one after another, for code that wants the pixels and not a texture. Every frame gets decoded right when it's needed, so never do this in the main thread.
 * Not thread-safe.
 *
 * <pre>{@code
 * // The image comes from ImageFormat.readImage(...)
 * try (AnimatedImageCanvas canvas = new AnimatedImageCanvas(image)) {
 *     while (canvas.nextFrame()) {
 *         // This is always the same array, so every frame needs a copy
 *         addFrame(canvas.getPixels().clone(), canvas.getFrame().delayNanos());
 *     }
 * }
 * }</pre>
 */
public final class AnimatedImageCanvas implements AutoCloseable {

    private final AnimatedImage image;
    private final AnimatedFrameCompositor compositor;
    private final AnimatedFrameDecoder decoder;
    private int frameIndex = -1;

    /**
     * Creates an empty canvas. {@link #nextFrame()} draws the first frame.
     *
     * @param image Doesn't get closed by the canvas.
     */
    public AnimatedImageCanvas(@NotNull AnimatedImage image) {
        this.image = image;
        this.compositor = new AnimatedFrameCompositor(image);
        this.decoder = image.createFrameDecoder();
    }

    /**
     * Decodes the next frame and draws it onto the canvas.
     *
     * <p>Broken pixels only get noticed here, so this can fail although reading the image worked. The canvas has no frame then. The frames before it were fine, so it's best to use them and stop there,
     * like browsers do. Only {@link #restart()} makes the canvas usable again, but the broken frame will fail again.</p>
     *
     * @return False if there is no other frame. The canvas still has the last one then.
     * @throws de.keksuccino.persephone.media.image.ImageSourceChangedException If the file of a PNG or GIF image changed or can't get read anymore. Nothing of the image can get decoded then.
     * @throws IOException If the data of the frame is broken. For JPEG and BMP images, also if their file can't get read anymore. They don't notice every change of it.
     */
    public boolean nextFrame() throws IOException {
        if ((this.frameIndex + 1) >= this.image.getFrameCount()) return false;
        int index = this.frameIndex + 1;
        try {
            this.compositor.composeFrame(index, this.decoder, new AnimatedFrameUpdate(index, 0, 0L));
        } catch (IOException ex) {
            // The next frame would need the canvas of this one
            this.frameIndex = this.image.getFrameCount();
            throw ex;
        }
        this.frameIndex = index;
        return true;
    }

    /**
     * The next frame will be the first one again.
     */
    public void restart() {
        this.frameIndex = -1;
    }

    /**
     * The frame that is on the canvas right now.
     *
     * @throws IllegalStateException If there is none.
     */
    @NotNull
    public AnimatedImageFrame getFrame() {
        return this.image.getFrame(this.requireFrame());
    }

    /**
     * All pixels of the canvas, row by row, as ABGR ({@code 0xAABBGGRR}, which are RGBA bytes in the memory) without premultiplied alpha.
     *
     * <p>{@code NativeImage.setPixelABGR(...)} takes them as they are. Most other code wants ARGB, like {@code NativeImage.setPixel(...)}, so red and blue would be swapped there.
     * {@link net.minecraft.util.ARGB#fromABGR(int)} converts them.</p>
     *
     * @return Always the same array, and {@link #nextFrame()} draws the next frame into it. So don't change it, and copy it with {@code clone()} to keep a frame.
     * @throws IllegalStateException If there is no frame on the canvas.
     */
    public int @NotNull [] getPixels() {
        this.requireFrame();
        return this.compositor.getCanvas();
    }

    private int requireFrame() {
        if ((this.frameIndex < 0) || (this.frameIndex >= this.image.getFrameCount())) throw new IllegalStateException("There is no frame on the canvas");
        return this.frameIndex;
    }

    /**
     * Frees the memory of the canvas. The image stays open.
     */
    @Override
    public void close() {
        this.decoder.close();
        this.compositor.release();
    }

}
