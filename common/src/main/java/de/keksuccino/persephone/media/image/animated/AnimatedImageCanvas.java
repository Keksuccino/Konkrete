package de.keksuccino.persephone.media.image.animated;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * Draws the frames of an image one after another, for code that wants the pixels and not a texture. Every frame gets decoded right when it's needed, so never do this in the main thread.
 * Not thread-safe.
 *
 * <pre>{@code
 * while (canvas.nextFrame()) {
 *     addFrame(canvas.getPixels(), canvas.getFrame().delayNanos());
 * }
 * }</pre>
 */
public final class AnimatedImageCanvas implements AutoCloseable {

    private final AnimatedImage image;
    private final AnimatedFrameCompositor compositor;
    private final AnimatedFrameDecoder decoder;
    private int frameIndex = -1;

    /**
     * @param image Doesn't get closed by the canvas.
     */
    public AnimatedImageCanvas(@NotNull AnimatedImage image) {
        this.image = image;
        this.compositor = new AnimatedFrameCompositor(image);
        this.decoder = image.createFrameDecoder();
    }

    /**
     * Draws the next frame.
     *
     * @return False if there is none. The canvas still has the last frame then.
     * @throws IOException If the frame is broken. {@link #restart()} is the only way to go on after that.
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
     * @return Always the same array. Don't change it, because the next frame gets drawn on top of it.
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

    @Override
    public void close() {
        this.decoder.close();
        this.compositor.release();
    }

}
