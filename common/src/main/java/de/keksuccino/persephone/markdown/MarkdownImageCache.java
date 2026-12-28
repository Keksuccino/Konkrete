package de.keksuccino.persephone.markdown;

import de.keksuccino.persephone.lifecycle.ClientHook;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.rendering.texture.ImageTexture;
import de.keksuccino.persephone.rendering.texture.RenderableTexture;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/**
 * Keeps the images of texts as long as someone asks for them in every frame. Everything runs in the main thread.
 */
final class MarkdownImageCache implements MarkdownImageLoader {

    private static final Logger LOGGER = LogManager.getLogger();
    /** Long enough to go to another screen and back without loading everything again. */
    static final int KEPT_TICKS = 30 * 20;
    /** Every loading image has its own thread, and a text can contain thousands of images. The next ones start when others are done. */
    static final int MAX_LOADING = 16;
    /** Everything above this only gets loaded after others got closed, so no text can fill the memory with more and more images. */
    static final int MAX_IMAGES = 500;

    private final Function<String, ImageTexture.Builder> factory;
    private final Map<String, Entry> images = new HashMap<>();
    private final List<ImageTexture> loading = new ArrayList<>();
    /** Only registered while there are images, so unused caches do nothing. */
    @Nullable
    private ClientHook.Listener tickListener = null;
    @Nullable
    private ClientHook.Listener reloadListener = null;
    private int ticks = 0;

    MarkdownImageCache(@NotNull Function<String, ImageTexture.Builder> factory) {
        this.factory = Objects.requireNonNull(factory);
    }

    @Override
    @Nullable
    public RenderableTexture getImage(@NotNull String source) {
        Entry entry = this.images.get(source);
        if (entry == null) {
            this.loading.removeIf(texture -> texture.getState() != ImageTexture.State.LOADING);
            if ((this.loading.size() >= MAX_LOADING) || (this.images.size() >= MAX_IMAGES)) return null;
            entry = new Entry(this.load(source));
            if (entry.texture != null) this.loading.add(entry.texture);
            this.images.put(source, entry);
            if (this.tickListener == null) {
                this.tickListener = ClientHooks.TICK_END.register(this::tick);
                // Resource packs can replace their images
                this.reloadListener = ClientHooks.RELOAD_FINISH.register(this::clear);
            }
        }
        entry.lastUse = this.ticks;
        return entry.texture;
    }

    @Nullable
    private ImageTexture load(@NotNull String source) {
        try {
            ImageTexture.Builder builder = this.factory.apply(source);
            return (builder != null) ? builder.load() : null;
        } catch (RuntimeException ex) {
            // The source is whatever someone typed, so it can be something the factory can't handle
            LOGGER.error("[PERSEPHONE] Failed to load an image of a Markdown text: {}", source, ex);
            return null;
        }
    }

    /**
     * Closes the images nobody asked for in the last {@link #KEPT_TICKS} ticks.
     */
    void tick() {
        this.ticks++;
        this.images.values().removeIf(entry -> {
            if ((this.ticks - entry.lastUse) < KEPT_TICKS) return false;
            entry.close();
            return true;
        });
        this.removeUnusedListeners();
    }

    /**
     * Closes all images. The ones that are still in use get loaded again in the next frame.
     */
    void clear() {
        this.images.values().forEach(Entry::close);
        this.images.clear();
        this.loading.clear();
        this.removeUnusedListeners();
    }

    private void removeUnusedListeners() {
        if (!this.images.isEmpty() || (this.tickListener == null)) return;
        this.tickListener.remove();
        this.reloadListener.remove();
        this.tickListener = null;
        this.reloadListener = null;
    }

    private static final class Entry {

        /** NULL if there is no such image. This gets remembered as well, so the factory doesn't get asked in every frame. */
        @Nullable
        private final ImageTexture texture;
        private int lastUse = 0;

        private Entry(@Nullable ImageTexture texture) {
            this.texture = texture;
        }

        private void close() {
            if (this.texture != null) this.texture.close();
        }

    }

}
