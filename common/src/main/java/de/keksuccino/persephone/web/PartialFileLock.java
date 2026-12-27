package de.keksuccino.persephone.web;

import de.keksuccino.persephone.file.FileUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Makes sure that two downloads never write to the same {@link PartialFile}, even if they run in two different game instances.
 *
 * <p>Uses its own empty file for that, because on Windows, a locked file can't get read or moved. The system removes the lock if the game crashes.</p>
 */
final class PartialFileLock implements AutoCloseable {

    private static final Logger LOGGER = LogManager.getLogger();

    /** The locks of the system only work between different processes. */
    private static final Set<Path> USED_FILES = ConcurrentHashMap.newKeySet();

    private final Path file;
    /** NULL if the drive doesn't support locks, which is the case for some network drives. */
    @Nullable
    private final FileChannel channel;

    private PartialFileLock(@NotNull Path file, @Nullable FileChannel channel) {
        this.file = file;
        this.channel = channel;
    }

    /**
     * @return NULL if another download has the lock right now.
     */
    @Nullable
    static PartialFileLock tryAcquire(@NotNull Path file) {
        if (!USED_FILES.add(file)) return null;
        FileChannel channel = null;
        try {
            channel = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
            // If the file is gone now, another download just finished and deleted it, so locking it would protect nothing
            if ((channel.tryLock() != null) && Files.exists(file)) return new PartialFileLock(file, channel);
            channel.close();
            USED_FILES.remove(file);
            return null;
        } catch (IOException ex) {
            LOGGER.debug("[PERSEPHONE] Can't protect an incomplete download from other game instances: {}", file, ex);
            closeQuietly(channel);
            return new PartialFileLock(file, null);
        }
    }

    @Override
    public void close() {
        // Has to happen in this order, so no other download can lock a file that gets deleted right after that
        if (this.channel != null) FileUtils.deleteQuietly(this.file);
        closeQuietly(this.channel);
        USED_FILES.remove(this.file);
    }

    private static void closeQuietly(@Nullable FileChannel channel) {
        if (channel == null) return;
        try {
            channel.close();
        } catch (IOException ex) {
            LOGGER.debug("[PERSEPHONE] Failed to close a lock file", ex);
        }
    }

}
