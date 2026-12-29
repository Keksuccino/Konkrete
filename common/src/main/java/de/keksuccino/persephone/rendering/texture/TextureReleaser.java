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
 * <p>Only needed for GPU objects that a mod created itself. {@link ImageTexture}, {@link DynamicGpuTexture} and {@link WritableGpuTexture} already use it, so just close them.</p>
 * <ul>
 *     <li>{@link #release(Identifier, AutoCloseable...)} is for textures that got registered in the texture manager.</li>
 *     <li>{@link #close(AutoCloseable)} is for single objects, like a buffer.</li>
 *     <li>{@link #run(Runnable)} is for everything else.</li>
 * </ul>
 *
 * <p>Nothing gets freed right away, not even in the main thread, but at the start of the next frame. Everything that already got collected for the current frame can still use the texture,
 * and rendering a closed texture leads to glitches. In the development environment of NeoForge, it crashes the game, because Minecraft checks this there. When the game closes, everything that is
 * left gets freed while the texture manager and the GPU device still exist.</p>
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
     * Makes sure that this class is ready before the game closes. Call it in the constructor of everything that frees something with this class and can get closed in another thread than the main
     * thread. Not needed for the textures of Persephone.
     *
     * <p>This class gets ready when it's used for the first time. If that only happens in another thread while the game closes already, nothing gets freed anymore.</p>
     */
    public static void prepare() {
        // Calling this already ran the static initializer
    }

    /**
     * Frees a texture that got registered in the texture manager. At the start of the next frame, this removes its location from there and then closes the given objects.<br>
     * Don't register something else at the same location before the next frame, because it would get removed too. It's best to use every location only once.
     *
     * @param textures What got created for the texture, normally its {@code GpuTexture} and its {@code GpuTextureView}, or {@code resources::close} for {@code TextureResources}.
     * Minecraft's {@code ExternalTextureProvider} never closes them. All other providers of vanilla do that on their own, so they need nothing here. Never pass samplers of Minecraft's
     * {@code SamplerCache}, because all textures share them.
     */
    public static void release(@NotNull Identifier location, @NotNull AutoCloseable... textures) {
        Objects.requireNonNull(location);
        run(() -> Minecraft.getInstance().getTextureManager().release(location));
        for (AutoCloseable texture : textures) {
            close(texture);
        }
    }

    /**
     * Closes the object in the main thread at the start of the next frame. If that fails, it only gets logged.
     */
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
