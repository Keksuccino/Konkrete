package de.keksuccino.persephone.level;

import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.LevelSummary;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalLevelCacheTest {

    private static final long CHECK_AFTER = 1000L;
    private static final long OUTDATED_AFTER = 10000L;

    @TempDir
    private Path tempDir;

    private final AtomicLong clock = new AtomicLong();
    private final List<Runnable> backgroundTasks = new ArrayList<>();
    private final List<Set<String>> reads = new ArrayList<>();
    private final Set<String> unreadableWorlds = new HashSet<>();
    private final Map<String, Long> lastPlayed = new HashMap<>();
    private boolean readerFails = false;
    private int saves = 0;
    private LocalLevelCache cache;

    @BeforeEach
    void setUp() {
        // Finding worlds never needs the data fixer, and building it takes long
        LevelStorageSource source = new LevelStorageSource(this.savesDirectory(), this.tempDir.resolve("backups"), LevelStorageSource.parseValidator(this.tempDir.resolve("allowed_symlinks.txt")), null);
        this.cache = new LocalLevelCache(() -> source, this::readLevels, this.clock::get, this.backgroundTasks::add, CHECK_AFTER, OUTDATED_AFTER);
    }

    // ---------------------------------------- Refreshing ----------------------------------------

    @Test
    void oldResultsGetRefreshedInTheBackground() throws IOException {
        this.createWorld("Alpha", "level.dat");
        assertEquals(List.of("Alpha"), this.names());

        this.createWorld("Beta", "level.dat");
        this.clock.addAndGet(CHECK_AFTER - 1L);
        assertEquals(List.of("Alpha"), this.names());
        assertEquals(0, this.backgroundTasks.size());

        this.clock.addAndGet(1L);
        assertEquals(List.of("Alpha"), this.names());
        assertEquals(1, this.cache.count());
        // Only one at a time, no matter how often something asks
        assertEquals(1, this.backgroundTasks.size());

        this.backgroundTasks.removeFirst().run();
        assertEquals(List.of("Alpha", "Beta"), this.names());
        assertEquals(2, this.cache.count());
        assertEquals(0, this.backgroundTasks.size());
    }

    @Test
    void outdatedResultsNeverGetReturned() throws IOException {
        this.createWorld("Alpha", "level.dat");
        this.names();

        this.createWorld("Beta", "level.dat");
        this.clock.addAndGet(OUTDATED_AFTER);

        assertEquals(2, this.cache.count());
        assertEquals(List.of("Alpha", "Beta"), this.names());
        assertEquals(0, this.backgroundTasks.size());
    }

    @Test
    void backgroundChecksGoOnAfterOneCouldNotStart() {
        List<Runnable> accepted = new ArrayList<>();
        boolean[] rejecting = {true};
        LevelStorageSource source = new LevelStorageSource(this.savesDirectory(), this.tempDir.resolve("backups"), LevelStorageSource.parseValidator(this.tempDir.resolve("allowed_symlinks.txt")), null);
        LocalLevelCache rejectedCache = new LocalLevelCache(() -> source, this::readLevels, this.clock::get, task -> {
            if (rejecting[0]) throw new IllegalStateException("Test rejection");
            accepted.add(task);
        }, CHECK_AFTER, OUTDATED_AFTER);
        rejectedCache.count();
        this.clock.addAndGet(CHECK_AFTER);
        assertThrows(IllegalStateException.class, rejectedCache::count);

        rejecting[0] = false;
        rejectedCache.count();

        assertEquals(1, accepted.size());
    }

    // ---------------------------------------- Reading ----------------------------------------

    @Test
    void onlyChangedWorldsGetReadAgain() throws IOException {
        this.createWorld("Alpha", "level.dat");
        this.createWorld("Beta", "level.dat");
        this.createWorld("Gamma", "level.dat");
        this.names();
        this.clock.addAndGet(OUTDATED_AFTER);
        this.names();

        this.saveWorld("Beta");
        Files.writeString(this.savesDirectory().resolve("Gamma").resolve("session.lock"), "lock");
        this.clock.addAndGet(OUTDATED_AFTER);
        this.names();

        assertEquals(List.of(Set.of("Alpha", "Beta", "Gamma"), Set.of("Beta", "Gamma")), this.reads);
    }

    @Test
    void removedWorldsDisappear() throws IOException {
        Path alphaData = this.createWorld("Alpha", "level.dat");
        this.createWorld("Beta", "level.dat");
        this.names();

        Files.delete(alphaData);
        this.clock.addAndGet(OUTDATED_AFTER);

        assertEquals(1, this.cache.count());
        assertEquals(List.of("Beta"), this.names());
    }

    @Test
    void countingNeverReadsWorlds() throws IOException {
        this.createWorld("World", "level.dat");
        this.createWorld("World With Only Backup Data", "level.dat_old");
        Files.createDirectories(this.savesDirectory().resolve("Empty Folder"));
        Files.createFile(this.savesDirectory().resolve("Notes.txt"));

        assertEquals(2, this.cache.count());
        this.clock.addAndGet(OUTDATED_AFTER);
        assertEquals(2, this.cache.count());
        assertTrue(this.reads.isEmpty());

        assertEquals(2, this.names().size());
    }

    @Test
    void unreadableWorldsGetReadAgainOnlyAfterTheyChanged() throws IOException {
        this.createWorld("Alpha", "level.dat");
        this.createWorld("Broken", "level.dat");
        this.unreadableWorlds.add("Broken");
        assertEquals(List.of("Alpha"), this.names());
        assertEquals(2, this.cache.count());
        this.clock.addAndGet(OUTDATED_AFTER);
        this.names();
        assertEquals(1, this.reads.size());

        this.unreadableWorlds.clear();
        this.saveWorld("Broken");
        this.clock.addAndGet(OUTDATED_AFTER);

        assertEquals(List.of("Alpha", "Broken"), this.names());
    }

    @Test
    void failedReadsCountAsUnreadable() throws IOException {
        this.createWorld("Alpha", "level.dat");
        this.readerFails = true;
        assertEquals(List.of(), this.names());

        this.readerFails = false;
        this.saveWorld("Alpha");
        this.clock.addAndGet(OUTDATED_AFTER);

        assertEquals(List.of("Alpha"), this.names());
    }

    @Test
    void worldsHaveTheOrderOfTheWorldList() throws IOException {
        this.lastPlayed.putAll(Map.of("Alpha", 10L, "Beta", 30L, "Delta", 20L, "Gamma", 30L));
        for (String name : this.lastPlayed.keySet()) {
            this.createWorld(name, "level.dat");
        }

        assertEquals(List.of("Beta", "Gamma", "Delta", "Alpha"), this.names());
    }

    @Test
    void unreadableSavesFolderHasNoWorlds() throws IOException {
        Files.delete(this.savesDirectory());
        Files.createFile(this.savesDirectory());

        assertEquals(0, this.cache.count());
        assertEquals(List.of(), this.names());
    }

    // ---------------------------------------- Helpers ----------------------------------------

    @NotNull
    private List<LevelInfo> readLevels(@NotNull LevelStorageSource source, @NotNull List<LevelStorageSource.LevelDirectory> directories) {
        this.reads.add(new HashSet<>(directories.stream().map(LevelStorageSource.LevelDirectory::directoryName).toList()));
        if (this.readerFails) throw new IllegalStateException("Test failure");
        return directories.stream().filter(directory -> !this.unreadableWorlds.contains(directory.directoryName())).map(directory -> new LevelInfo(new LevelSummary.CorruptedLevelSummary(directory.directoryName(), directory.iconFile(), this.lastPlayed.getOrDefault(directory.directoryName(), 0L)))).toList();
    }

    @NotNull
    private List<String> names() {
        return this.cache.getAll().stream().map(level -> level.folderName).toList();
    }

    @NotNull
    private Path createWorld(@NotNull String folderName, @NotNull String dataFileName) throws IOException {
        Path directory = Files.createDirectories(this.savesDirectory().resolve(folderName));
        return Files.writeString(directory.resolve(dataFileName), "created");
    }

    /**
     * Replaces the level data like the game does.
     */
    private void saveWorld(@NotNull String folderName) throws IOException {
        Path directory = this.savesDirectory().resolve(folderName);
        Path newData = Files.writeString(directory.resolve("level.dat.tmp"), "saved " + (++this.saves));
        Files.move(newData, directory.resolve("level.dat"), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    @NotNull
    private Path savesDirectory() {
        return this.tempDir.resolve("saves");
    }

}
