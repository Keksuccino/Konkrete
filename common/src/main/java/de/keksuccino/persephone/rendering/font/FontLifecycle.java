package de.keksuccino.persephone.rendering.font;

import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import org.jetbrains.annotations.NotNull;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Knows all fonts that are in use, and frees them when resources reload or when nothing used them for a while. Does nothing until the first font gets used.
 */
final class FontLifecycle {

    static final long UNLOADED_AFTER_NANOS = TimeUnit.MINUTES.toNanos(5L);
    private static final long CLEAN_UP_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(2L);

    /** Only fonts in here have something in memory. Fonts that nobody uses anymore leave it at some point, so they can get garbage collected. */
    private static final Set<SmoothFont> ACTIVE_FONTS = new LinkedHashSet<>();
    /** Fonts that should load as soon as the resources are there. */
    private static final Set<SmoothFont> WAITING_FONTS = new LinkedHashSet<>();
    private static final AtomicInteger REVISION = new AtomicInteger();

    private static boolean registered;
    private static boolean resourcesLoaded;
    private static long frameNanos = System.nanoTime();
    private static long lastCleanUpNanos = frameNanos;
    /** The code from the options, to find out if it changed without converting it in every frame. */
    private static String selectedLanguage = "";
    private static String language = "";
    private static boolean unicodeFont;
    private static boolean japaneseGlyphs;

    private FontLifecycle() {
    }

    private static void registerHooks() {
        if (registered) return;
        registered = true;
        updateOptions();
        ClientHooks.FRAME_START.register(FontLifecycle::startFrame);
        ClientHooks.RELOAD_START.register(FontLifecycle::startReload);
        ClientHooks.RELOAD_FINISH.register(FontLifecycle::finishReload);
        ClientHooks.onShutdown(FontLifecycle::unloadAll);
    }

    private static void startFrame() {
        frameNanos = System.nanoTime();
        updateOptions();
        if ((frameNanos - lastCleanUpNanos) < CLEAN_UP_INTERVAL_NANOS) return;
        lastCleanUpNanos = frameNanos;
        cleanUp(frameNanos);
    }

    static void cleanUp(long nowNanos) {
        for (SmoothFont font : List.copyOf(ACTIVE_FONTS)) {
            if (!font.cleanUp(nowNanos, nowNanos - UNLOADED_AFTER_NANOS)) font.unload();
        }
    }

    /**
     * Fonts that are in use right now will most likely also get used after the reload, so they load again as soon as possible.
     */
    private static void startReload() {
        resourcesLoaded = false;
        WAITING_FONTS.addAll(ACTIVE_FONTS);
        unloadAll();
    }

    private static void finishReload() {
        resourcesLoaded = true;
        WAITING_FONTS.forEach(SmoothFont::startPreload);
        WAITING_FONTS.clear();
        // Minecraft's own font could have changed too
        invalidateLayouts();
    }

    private static void unloadAll() {
        List.copyOf(ACTIVE_FONTS).forEach(SmoothFont::unload);
    }

    private static void updateOptions() {
        Minecraft minecraft = Minecraft.getInstance();
        if ((minecraft == null) || (minecraft.options == null)) return;
        Options options = minecraft.options;
        if (!selectedLanguage.equals(options.languageCode)) {
            selectedLanguage = options.languageCode;
            language = selectedLanguage.toLowerCase(Locale.ROOT);
            ACTIVE_FONTS.forEach(SmoothFont::updateLanguage);
            invalidateLayouts();
        }
        // Both options replace characters in Minecraft's font without a resource reload
        boolean newUnicodeFont = options.forceUnicodeFont().get();
        boolean newJapaneseGlyphs = options.japaneseGlyphVariants().get();
        if ((newUnicodeFont != unicodeFont) || (newJapaneseGlyphs != japaneseGlyphs)) {
            unicodeFont = newUnicodeFont;
            japaneseGlyphs = newJapaneseGlyphs;
            invalidateLayouts();
        }
    }

    static void addActive(@NotNull SmoothFont font) {
        registerHooks();
        ACTIVE_FONTS.add(font);
    }

    static void removeActive(@NotNull SmoothFont font) {
        ACTIVE_FONTS.remove(font);
    }

    static void preload(@NotNull SmoothFont font) {
        if (!RenderSystem.isOnRenderThread()) {
            ClientExecutor.INSTANCE.execute(() -> preload(font));
            return;
        }
        registerHooks();
        Minecraft minecraft = Minecraft.getInstance();
        // Resources can already be there if this is the first font, because the hooks only exist since then
        if (resourcesLoaded || ((minecraft != null) && minecraft.isGameLoadFinished())) {
            font.startPreload();
        } else {
            WAITING_FONTS.add(font);
        }
    }

    /**
     * Makes everything that already got laid out calculate its layout again before it gets used the next time.
     */
    static void invalidateLayouts() {
        REVISION.incrementAndGet();
    }

    static int revision() {
        return REVISION.get();
    }

    /**
     * The time when the current frame started. It doesn't change within a frame, so everything that gets drawn in the same frame counts as equally old.
     */
    static long frameNanos() {
        return frameNanos;
    }

    @NotNull
    static String language() {
        return language;
    }

}
