package de.keksuccino.persephone.rendering.font;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * One file of a loaded {@link SmoothFont}, which only gets read when some text needs it.
 */
final class FontFace {

    private final FontFile file;
    private final boolean emoji;
    private final int variant;
    private final float capHeight;
    /** If text rather waits for the file than showing empty space until it is loaded. */
    private boolean awaited;
    /** If the font already asked for the file, so it has to {@linkplain #close() say} when it doesn't need it anymore. */
    private boolean used;

    /**
     * @param variant the version of the font the file already has, so it doesn't have to get made bold or italic anymore
     * @param capHeight see {@link FontLayer}
     */
    FontFace(@NotNull FontFile file, boolean emoji, int variant, float capHeight) {
        this.file = file;
        this.emoji = emoji;
        this.variant = variant;
        this.capHeight = capHeight;
    }

    @NotNull
    FontFile file() {
        return this.file;
    }

    boolean isEmoji() {
        return this.emoji;
    }

    int variant() {
        return this.variant;
    }

    float capHeight() {
        return this.capHeight;
    }

    boolean isSame(@NotNull FontFile file, boolean emoji, int variant) {
        return (this.emoji == emoji) && (this.variant == variant) && this.file.equals(file);
    }

    boolean isAwaited() {
        return this.awaited;
    }

    void setAwaited(boolean awaited) {
        this.awaited = awaited;
    }

    @NotNull
    private FaceLoader loader() {
        if (!this.used) {
            this.used = true;
            this.file.loader().acquire();
        }
        return this.file.loader();
    }

    /**
     * Starts to load the file in the background.
     */
    void preload() {
        this.loader().preload();
    }

    /**
     * Starts to load the file if that didn't happen yet.
     *
     * @return if the file still loads in the background, and text doesn't wait for it
     */
    boolean isPending() {
        return !this.awaited && this.loader().isPending();
    }

    /**
     * Waits until the file is loaded.
     *
     * @return NULL if the file can't get loaded
     */
    @Nullable
    LoadedFace get() {
        return this.loader().get();
    }

    void cleanUp(long nowNanos) {
        if (this.used) this.file.loader().cleanUp(nowNanos);
    }

    /**
     * The file stays in memory as long as another font uses it.
     */
    void close() {
        if (this.used) this.file.loader().release();
        this.used = false;
    }

}
