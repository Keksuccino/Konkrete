package de.keksuccino.persephone.level;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import de.keksuccino.persephone.file.FileUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.Executor;

/**
 * Keeps the last level in memory, and also in a file as soon as something needs it.
 */
final class LastLevelStore {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Gson GSON = new Gson();

    private final Path file;
    private final Executor writer;
    private boolean fileRead = false;
    private boolean saving = false;
    @Nullable
    private LastLevel lastLevel;

    /**
     * @param writer Has to run tasks one after another. Writing waits for the drive, so it shouldn't happen in the main thread.
     */
    LastLevelStore(@NotNull Path file, @NotNull Executor writer) {
        this.file = file;
        this.writer = writer;
    }

    @Nullable
    synchronized LastLevel get() {
        this.readFile();
        if (!this.saving) {
            this.saving = true;
            if (this.lastLevel != null) this.save(this.lastLevel);
        }
        return this.lastLevel;
    }

    synchronized void set(@NotNull LastLevel level) {
        this.fileRead = true;
        this.saving = true;
        this.lastLevel = Objects.requireNonNull(level);
        this.save(level);
    }

    synchronized void onJoining(@NotNull LastLevel level) {
        this.readFile();
        this.lastLevel = level;
        if (this.saving) this.save(level);
    }

    /**
     * If there is a file, something asked for the last level in an earlier start of the game, so it has to stay up to date.
     */
    private void readFile() {
        if (this.fileRead) return;
        this.fileRead = true;
        if (!Files.isRegularFile(this.file)) return;
        this.saving = true;
        try {
            LastLevel level = GSON.fromJson(FileUtils.readText(this.file), LastLevel.class);
            if ((level != null) && (level.location() != null)) this.lastLevel = level;
        } catch (IOException | JsonParseException ex) {
            LOGGER.error("[PERSEPHONE] Failed to read the last level!", ex);
        }
    }

    private void save(@NotNull LastLevel level) {
        this.writer.execute(() -> {
            try {
                FileUtils.writeText(this.file, GSON.toJson(level));
            } catch (IOException ex) {
                LOGGER.error("[PERSEPHONE] Failed to save the last level!", ex);
            }
        });
    }

}
