package de.keksuccino.persephone.level;

import de.keksuccino.persephone.file.FileSnapshot;
import net.minecraft.world.level.storage.LevelStorageException;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/**
 * Keeps the {@link LevelInfo} of all local worlds.
 *
 * <p>A check only lists the world folders and looks at the attributes of their {@code level.dat}, {@code level.dat_old} and {@code session.lock} files. A world only gets read again after one of them
 * changed: saving a world replaces its level data, and locking a world, like opening it in a game does, writes its lock file.</p>
 */
final class LocalLevelCache {

    private static final Logger LOGGER = LogManager.getLogger();
    /** The order of Minecraft's world list, see {@code LevelSummary#compareTo}. */
    private static final Comparator<LevelInfo> LEVEL_ORDER = Comparator.comparingLong((LevelInfo level) -> level.lastPlayed).reversed().thenComparing(level -> level.folderName);

    private final Supplier<LevelStorageSource> levelSource;
    private final BiFunction<LevelStorageSource, List<LevelStorageSource.LevelDirectory>, List<LevelInfo>> levelReader;
    private final LongSupplier clockNanos;
    private final Executor background;
    private final long checkAfterNanos;
    private final long outdatedAfterNanos;
    private final AtomicBoolean checkingInBackground = new AtomicBoolean();
    /** Counting worlds never reads them, so they only get read once someone needs that. */
    private volatile boolean levelsNeeded = false;
    @Nullable
    private volatile Result result;

    // Only get used while holding the lock of the cache
    private Map<String, CachedLevel> cachedLevels = Map.of();
    private boolean folderErrorLogged = false;

    /**
     * @param levelReader Reads the given worlds. Worlds that are missing in its result count as unreadable.
     * @param background Runs the checks that nobody waits for.
     * @param checkAfterNanos How old a result can get before a new check starts in the background.
     * @param outdatedAfterNanos How old a result can get before asking for it waits for a new check.
     */
    LocalLevelCache(@NotNull Supplier<LevelStorageSource> levelSource, @NotNull BiFunction<LevelStorageSource, List<LevelStorageSource.LevelDirectory>, List<LevelInfo>> levelReader, @NotNull LongSupplier clockNanos, @NotNull Executor background, long checkAfterNanos, long outdatedAfterNanos) {
        this.levelSource = levelSource;
        this.levelReader = levelReader;
        this.clockNanos = clockNanos;
        this.background = background;
        this.checkAfterNanos = checkAfterNanos;
        this.outdatedAfterNanos = outdatedAfterNanos;
    }

    int count() {
        return this.getResult().count;
    }

    @NotNull
    List<LevelInfo> getAll() {
        this.levelsNeeded = true;
        List<LevelInfo> levels = this.getResult().levels;
        return (levels != null) ? levels : this.check(true).levels;
    }

    @NotNull
    private Result getResult() {
        Result current = this.result;
        long age = (current != null) ? (this.clockNanos.getAsLong() - current.checkedAtNanos) : Long.MAX_VALUE;
        if (age >= this.outdatedAfterNanos) return this.check(false);
        if ((age >= this.checkAfterNanos) && this.checkingInBackground.compareAndSet(false, true)) {
            try {
                this.background.execute(() -> {
                    try {
                        this.check(true);
                    } finally {
                        this.checkingInBackground.set(false);
                    }
                });
            } catch (RuntimeException ex) {
                this.checkingInBackground.set(false);
                throw ex;
            }
        }
        return current;
    }

    /**
     * @param force If FALSE, the result of another thread is good enough if it finished its check while this one was waiting for the lock.
     */
    @NotNull
    private synchronized Result check(boolean force) {
        long now = this.clockNanos.getAsLong();
        Result current = this.result;
        if (!force && (current != null) && ((now - current.checkedAtNanos) < this.outdatedAfterNanos)) return current;
        LevelStorageSource source = this.levelSource.get();
        List<LevelStorageSource.LevelDirectory> directories = this.findDirectories(source);
        Result checked = new Result(now, directories.size(), this.levelsNeeded ? this.readLevels(source, directories) : null);
        this.result = checked;
        return checked;
    }

    @NotNull
    private List<LevelStorageSource.LevelDirectory> findDirectories(@NotNull LevelStorageSource source) {
        try {
            List<LevelStorageSource.LevelDirectory> directories = source.findLevelCandidates().levels();
            this.folderErrorLogged = false;
            return directories;
        } catch (LevelStorageException ex) {
            // Only the first error in a row, because the next check comes soon
            if (!this.folderErrorLogged) LOGGER.error("[PERSEPHONE] Failed to look for local worlds!", ex);
            this.folderErrorLogged = true;
            return List.of();
        }
    }

    @NotNull
    private List<LevelInfo> readLevels(@NotNull LevelStorageSource source, @NotNull List<LevelStorageSource.LevelDirectory> directories) {
        Map<String, CachedLevel> updated = new HashMap<>();
        Map<String, LevelFiles> changedFiles = new HashMap<>();
        List<LevelStorageSource.LevelDirectory> changed = new ArrayList<>();
        for (LevelStorageSource.LevelDirectory directory : directories) {
            String name = directory.directoryName();
            LevelFiles files = LevelFiles.of(directory);
            CachedLevel cached = this.cachedLevels.get(name);
            if ((cached != null) && cached.files.equals(files)) {
                updated.put(name, cached);
            } else {
                changed.add(directory);
                changedFiles.put(name, files);
            }
        }
        if (!changed.isEmpty()) {
            Map<String, LevelInfo> read = new HashMap<>();
            try {
                this.levelReader.apply(source, List.copyOf(changed)).forEach(level -> read.put(level.folderName, level));
            } catch (RuntimeException ex) {
                LOGGER.error("[PERSEPHONE] Failed to read local worlds!", ex);
            }
            // Unreadable worlds stay cached without content, so they only get read again after their files changed
            changedFiles.forEach((name, files) -> updated.put(name, new CachedLevel(files, read.get(name))));
        }
        this.cachedLevels = updated;
        List<LevelInfo> levels = new ArrayList<>(updated.size());
        for (CachedLevel cached : updated.values()) {
            if (cached.level != null) levels.add(cached.level);
        }
        levels.sort(LEVEL_ORDER);
        return List.copyOf(levels);
    }

    /**
     * @param levels NULL if nobody needed them yet.
     */
    private record Result(long checkedAtNanos, int count, @Nullable List<LevelInfo> levels) {
    }

    private record CachedLevel(@NotNull LevelFiles files, @Nullable LevelInfo level) {
    }

    private record LevelFiles(@NotNull FileSnapshot data, @NotNull FileSnapshot oldData, @NotNull FileSnapshot lock) {

        @NotNull
        private static LevelFiles of(@NotNull LevelStorageSource.LevelDirectory directory) {
            return new LevelFiles(FileSnapshot.of(directory.dataFile()), FileSnapshot.of(directory.oldDataFile()), FileSnapshot.of(directory.lockFile()));
        }

    }

}
