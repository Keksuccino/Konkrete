package de.keksuccino.persephone.level;

import de.keksuccino.persephone.threading.BackgroundTask;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.LevelSummary;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * The worlds in the saves folder. Only works on the client.
 *
 * <p>All methods are fast enough for every frame, and work in every thread. While something keeps asking, the saves folder gets checked in the background once per second, and only worlds whose files
 * changed get read again. So results can be a bit older than one second. Only the first call, and calls after nobody asked for a while, wait until everything is up to date.</p>
 */
public final class LocalLevels {

    private static final LocalLevelCache CACHE = new LocalLevelCache(() -> Minecraft.getInstance().getLevelSource(), LocalLevels::read, System::nanoTime, task -> BackgroundTask.start("Persephone-LocalLevels", () -> {
        task.run();
        return null;
    }), TimeUnit.SECONDS.toNanos(1L), TimeUnit.SECONDS.toNanos(10L));

    private LocalLevels() {
    }

    /**
     * @return How many worlds there are, also counting broken ones. Doesn't read any world.
     */
    public static int count() {
        return CACHE.count();
    }

    /**
     * @return All worlds that can get read, in the order of Minecraft's world list. The list can't get changed.
     */
    @NotNull
    public static List<LevelInfo> getAll() {
        return CACHE.getAll();
    }

    /**
     * @param folderName The name of the world folder, not the name that players see.
     * @return NULL if there is no such world, or if it can't get read.
     */
    @Nullable
    public static LevelInfo find(@NotNull String folderName) {
        for (LevelInfo level : getAll()) {
            if (level.folderName.equals(folderName)) return level;
        }
        return null;
    }

    @NotNull
    private static List<LevelInfo> read(@NotNull LevelStorageSource source, @NotNull List<LevelStorageSource.LevelDirectory> directories) {
        // Minecraft reads the worlds in its own background threads, so this has to wait for them
        List<LevelSummary> summaries = Objects.requireNonNullElse(source.loadLevelSummaries(new LevelStorageSource.LevelCandidates(directories)).join(), List.of());
        return summaries.stream().map(LevelInfo::new).toList();
    }

}
