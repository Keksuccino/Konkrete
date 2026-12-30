package de.keksuccino.persephone.media.video.player;

import de.keksuccino.persephone.media.video.decoder.DecodedPicture;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Knows which picture of a video comes on the screen next, which buffer has its pixels, and which buffers are free. {@link VideoTexture} does the work with them.<br><br>
 *
 * Newer pictures replace older ones that nobody saw yet, with one exception: a picture without its pixels never replaces one that is ready, or that somebody writes into a buffer at the moment. It has to wait. Otherwise, there would
 * never be a picture on the screen if writing them takes longer than they are visible.<br><br>
 *
 * It retains the frames of the pictures it has. Not thread-safe, so every call needs a lock.
 *
 * @param <B> The buffers.
 */
final class PictureStage<B> {

    private final ToIntFunction<B> bufferSize;
    /** Nobody uses them, and they have no picture that still matters. */
    private final List<B> freeBuffers = new ArrayList<>();
    /** Has the pixels of the next picture, NULL if nobody wrote them yet. */
    @Nullable
    private B buffer;
    /** The next picture. NULL if there is none, or if only the {@link #buffer} is known. */
    @Nullable
    private DecodedPicture picture;
    /** The picture that somebody writes into a buffer. Its frame isn't retained. NULL if there is none, or if a newer picture is ready already. */
    @Nullable
    private DecodedPicture writtenPicture;
    /** The one after the {@link #picture} or the {@link #writtenPicture}. Never has a buffer. */
    @Nullable
    private DecodedPicture waitingPicture;

    /**
     * @param bufferSize Returns the size of a buffer in bytes.
     */
    PictureStage(@NotNull ToIntFunction<B> bufferSize) {
        this.bufferSize = bufferSize;
    }

    /**
     * Makes a picture the next one whose pixels are in a buffer already. Everything else that waits is outdated then.
     */
    void add(@NotNull B buffer) {
        this.clear();
        this.buffer = buffer;
    }

    /**
     * Adds a picture without its pixels.
     */
    void add(@NotNull DecodedPicture picture) {
        picture.frame.retain();
        if ((this.buffer == null) && (this.writtenPicture == null)) {
            release(this.picture);
            this.picture = picture;
        } else {
            release(this.waitingPicture);
            this.waitingPicture = picture;
        }
    }

    /**
     * Tells which picture is in the buffer that got added last, if that isn't known yet. {@link #getPicture()} returns it then.
     */
    void identify(@NotNull DecodedPicture picture) {
        if ((this.buffer == null) || (this.picture != null)) return;
        picture.frame.retain();
        this.picture = picture;
    }

    @Nullable
    DecodedPicture getPicture() {
        return this.picture;
    }

    @Nullable
    B getBuffer() {
        return this.buffer;
    }

    /**
     * Frees the buffer of the next picture, so somebody has to write its pixels again.
     */
    void dropBuffer() {
        if (this.buffer != null) this.freeBuffers.add(this.buffer);
        this.buffer = null;
    }

    /**
     * Removes the next picture and its buffer. Whoever calls this has to release the picture from {@link #getPicture()} afterwards. {@link #finish()} or {@link #retry(DecodedPicture)} have to follow, or {@link #startWriting}.
     */
    void take() {
        this.buffer = null;
        this.picture = null;
    }

    /**
     * Has to get called when the picture from {@link #take()} is on the screen. The waiting one is the next one then.
     *
     * @return If there is one.
     */
    boolean finish() {
        this.picture = this.waitingPicture;
        this.waitingPicture = null;
        return this.picture != null;
    }

    /**
     * Has to get called if the picture from {@link #take()} didn't get on the screen. It's the next one again, except if a newer one waits.
     */
    void retry(@NotNull DecodedPicture picture) {
        if (!this.finish()) this.add(picture);
    }

    /**
     * Has to get called if somebody writes the pixels of the picture from {@link #take()} into a buffer, which takes a while.
     */
    void startWriting(@NotNull DecodedPicture picture) {
        this.writtenPicture = picture;
    }

    /**
     * Has to get called when the pixels are complete. The picture is the next one then, except if there is a newer one that is also ready.
     */
    void finishWriting(@NotNull DecodedPicture picture, @NotNull B buffer) {
        if (this.writtenPicture != picture) {
            this.freeBuffers.add(buffer);
            return;
        }
        picture.frame.retain();
        this.buffer = buffer;
        this.picture = picture;
        this.writtenPicture = null;
    }

    /**
     * Forgets all pictures.
     */
    void clear() {
        this.dropBuffer();
        release(this.picture);
        release(this.waitingPicture);
        this.picture = null;
        this.waitingPicture = null;
        this.writtenPicture = null;
    }

    private static void release(@Nullable DecodedPicture picture) {
        if (picture != null) picture.frame.release();
    }

    // -------- Free buffers --------

    void addFreeBuffer(@NotNull B buffer) {
        this.freeBuffers.add(buffer);
    }

    /**
     * Removes the free buffer with this size that got used last. If there is none, the next picture has to give its buffer away, because somebody has a newer one.
     */
    @Nullable
    B takeBufferForNewerPicture(int size) {
        B free = this.takeFreeBuffer(size);
        if ((free != null) || (this.buffer == null) || (this.bufferSize.applyAsInt(this.buffer) != size)) return free;
        B own = this.buffer;
        this.buffer = null;
        release(this.picture);
        this.picture = null;
        return own;
    }

    /**
     * Removes the free buffer with this size that got used last.
     */
    @Nullable
    B takeFreeBuffer(int size) {
        for (int i = this.freeBuffers.size() - 1; i >= 0; i--) {
            if (this.bufferSize.applyAsInt(this.freeBuffers.get(i)) == size) return this.freeBuffers.remove(i);
        }
        return null;
    }

    /**
     * Removes any free buffer that doesn't have this size.
     */
    @Nullable
    B takeUselessBuffer(int size) {
        for (int i = this.freeBuffers.size() - 1; i >= 0; i--) {
            if (this.bufferSize.applyAsInt(this.freeBuffers.get(i)) != size) return this.freeBuffers.remove(i);
        }
        return null;
    }

    boolean hasFreeBuffer() {
        return !this.freeBuffers.isEmpty();
    }

}
