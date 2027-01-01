package de.keksuccino.persephone.event.client;

import de.keksuccino.persephone.event.EventType;
import de.keksuccino.persephone.file.PathUtils;
import de.keksuccino.persephone.file.UserPathResolver;
import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.parameter.Parameter;
import de.keksuccino.persephone.parameter.ParameterSyntax;
import de.keksuccino.persephone.parameter.ParameterType;
import de.keksuccino.persephone.registry.Availability;
import de.keksuccino.persephone.registry.Category;
import de.keksuccino.persephone.threading.ClientExecutor;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;

/**
 * Events about the game itself.
 */
public final class GameEvents {

    /**
     * The game closes. The player already left the world at this point, but the window, the GPU device and the sound engine still exist. The game waits for the listeners, so they should be fast, and nothing that they start for later runs
     * anymore.
     *
     * <p>Doesn't happen if the game crashes or gets killed. Code that only wants to free something should use {@link ClientHooks#onShutdown} instead.</p>
     */
    public static final EventType<GameClosing> CLOSING = ClientEvents.<GameClosing>builder("game_closing", Category.SYSTEM, Availability.EVERYWHERE)
            // Without the range, only numbers that fit into an int would be valid
            .variable(Parameter.builder("timestamp_millis", ParameterType.INTEGER).range(0.0D, Long.MAX_VALUE).example("1798828200000").build(), closing -> ParameterSyntax.write(closing.time().toEpochMilli()))
            .variable(Parameter.builder("timestamp_iso", ParameterType.TEXT).example("2027-01-01T18:30:00Z").build(), closing -> closing.time().toString())
            .source(GameEvents::listenToShutdown)
            .legacyIdentifiers("quit_minecraft")
            .build();

    /**
     * A screenshot got saved, also if a mod took it with Minecraft's {@link net.minecraft.client.Screenshot}. The data is the absolute path of the file, which is already complete. Screenshots that couldn't get saved are no event.
     */
    public static final EventType<Path> SCREENSHOT_TAKEN = ClientEvents.<Path>builder("screenshot_taken", Category.SYSTEM, Availability.EVERYWHERE)
            .variable(Parameter.builder("screenshot_path", ParameterType.FILE).example("/screenshots/2027-01-01_18.30.00.png").build(), GameEvents::getUserPath)
            .build();

    private GameEvents() {
    }

    static void registerAll() {
        ClientEvents.register(CLOSING, SCREENSHOT_TAKEN);
    }

    @NotNull
    private static Runnable listenToShutdown(@NotNull EventType<GameClosing> event) {
        // The hook runs new actions right away then, in the thread of whoever adds the listener
        if (ClientHooks.isShuttingDown()) return () -> {};
        // Milliseconds, so both variables have exactly the same time
        return ClientHooks.onShutdown(() -> event.fire(new GameClosing(Minecraft.getInstance(), Instant.ofEpochMilli(System.currentTimeMillis()))))::remove;
    }

    /**
     * Gets called by the game in the background thread that saved the file, never call this yourself.
     */
    @ApiStatus.Internal
    public static void onScreenshotSaved(@NotNull File file) {
        if (SCREENSHOT_TAKEN.hasListeners()) ClientExecutor.INSTANCE.execute(() -> SCREENSHOT_TAKEN.fire(file.toPath().toAbsolutePath().normalize()));
    }

    /**
     * @return The path the way users write it, so they can use it for everything that needs a file.
     */
    @NotNull
    private static String getUserPath(@NotNull Path file) {
        try {
            return UserPathResolver.forGameDirectory().addMinecraftDirectory().build().toUserPath(file);
        } catch (IOException ex) {
            return PathUtils.toPortableString(file);
        }
    }

    /**
     * @param time When the game started to close.
     */
    public record GameClosing(@NotNull Minecraft minecraft, @NotNull Instant time) {
    }

}
