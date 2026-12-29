package de.keksuccino.persephone.platform;

import de.keksuccino.persephone.lifecycle.ClientHooks;
import de.keksuccino.persephone.threading.BackgroundTask;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

/**
 * Knows all files in the {@code assets} directories of Minecraft, mods and the active resource packs, for example to let the user choose one of them. Only exists on the client.
 *
 * <pre>{@code
 * LoadedResources.loadLocations().thenAcceptAsync(this::showLocations, ClientExecutor.INSTANCE);
 * }</pre>
 *
 * <p>Going through all files takes a moment in big mod packs, so this only happens if someone asks for them. The result gets reused until Minecraft reloads its resources.</p>
 */
public final class LoadedResources {

    private static final LoadedResources INSTANCE = new LoadedResources(() -> Minecraft.getInstance().getResourceManager());

    static {
        ClientHooks.RELOAD_FINISH.register(INSTANCE::clear);
    }

    private final Supplier<ResourceManager> resourceManager;
    @Nullable
    private CompletableFuture<Set<Identifier>> locations;

    LoadedResources(@NotNull Supplier<ResourceManager> resourceManager) {
        this.resourceManager = resourceManager;
    }

    /**
     * Returns the locations of all files. Collects them in the background if nobody did that since the last reload of the resources. The files of broken packs are missing, but don't stop the other
     * ones.
     *
     * @return Completes in a background thread, so continue with {@code thenAcceptAsync} and {@link de.keksuccino.persephone.threading.ClientExecutor#INSTANCE} for everything that touches the game.
     *         The set can't get changed and contains no {@code .mcmeta} files.
     */
    @NotNull
    public static CompletableFuture<Set<Identifier>> loadLocations() {
        return INSTANCE.load();
    }

    /**
     * Returns the locations of all files. Like {@link #loadLocations()}, but waits for the result, so the game freezes for a moment if nobody asked for the locations since the last reload.
     */
    @NotNull
    public static Set<Identifier> getLocations() {
        return INSTANCE.load().join();
    }

    @NotNull
    synchronized CompletableFuture<Set<Identifier>> load() {
        if (this.locations == null) this.locations = BackgroundTask.start("Persephone-LoadedResources", () -> ResourceLocationCollector.collect(this.resourceManager.get()));
        // Nobody can stop the task for the others by cancelling the copy
        return this.locations.copy();
    }

    /**
     * Also makes sure that nobody gets a result that a reload interrupted, because everyone who asks from now on starts a new one.
     */
    synchronized void clear() {
        this.locations = null;
    }

}
