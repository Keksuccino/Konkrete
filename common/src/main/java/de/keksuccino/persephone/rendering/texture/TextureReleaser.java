package de.keksuccino.persephone.rendering.texture;

import com.mojang.blaze3d.systems.RenderSystem;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Frees textures, and everything else that only the main thread is allowed to free. Can get called in every thread.
 *
 * <p>Nothing gets freed right away, not even in the main thread, but at the start of the next frame. Everything that already got collected for the current frame can still use the texture,
 * and rendering a closed texture leads to glitches, or crashes the game if the GPU device gets debugged. When the game closes, everything that is left gets freed while the texture manager and
 * the GPU device still exist.</p>
 */
public final class TextureReleaser {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final TextureReleaser INSTANCE = new TextureReleaser();

    static {
        ClientHooks.FRAME_START.register(INSTANCE::runActions);
        ClientHooks.onShutdown(INSTANCE::runActions);
    }

    private final ConcurrentLinkedQueue<Runnable> actions = new ConcurrentLinkedQueue<>();

    TextureReleaser() {
    }

    /**
     * Has to get called by everything that creates textures in other threads. Without it, the first texture that gets freed while the game closes would set this up, which is too late to free anything.
     */
    public static void prepare() {
        // Calling this already ran the static initializer
    }

    /**
     * Removes the location from the texture manager, and then closes the textures that were registered there. Many texture providers of vanilla never close their textures themselves.<br>
     * Don't register something else at the same location before that happened, because it would get removed too. It's best to use every location only once.
     */
    public static void release(@NotNull Identifier location, @NotNull AutoCloseable... textures) {
        Objects.requireNonNull(location);
        run(() -> Minecraft.getInstance().getTextureManager().release(location));
        for (AutoCloseable texture : textures) {
            close(texture);
        }
    }

    public static void close(@NotNull AutoCloseable resource) {
        Objects.requireNonNull(resource);
        run(() -> {
            try {
                resource.close();
            } catch (Exception ex) {
                LOGGER.error("[PERSEPHONE] Failed to free a texture!", ex);
            }
        });
    }

    /**
     * Runs the action in the main thread at the start of the next frame. All actions run in the order they came in.
     */
    public static void run(@NotNull Runnable action) {
        INSTANCE.add(action);
        // There is no next frame anymore
        if (ClientHooks.isShuttingDown() && RenderSystem.isOnRenderThread()) INSTANCE.runActions();
    }

    void add(@NotNull Runnable action) {
        this.actions.add(Objects.requireNonNull(action));
    }

    void runActions() {
        Runnable action;
        while ((action = this.actions.poll()) != null) {
            try {
                action.run();
            } catch (Exception ex) {
                LOGGER.error("[PERSEPHONE] Failed to free a texture!", ex);
            }
        }
    }

}
