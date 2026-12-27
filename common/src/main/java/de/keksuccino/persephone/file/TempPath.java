package de.keksuccino.persephone.file;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * A temporary file or directory that gets deleted when it gets closed, or when the game exits.
 *
 * <p>If the game crashes hard, the files stay on the drive. So keep all temporary files of a mod in one directory, and empty it with
 * {@link FileUtils#clearDirectory(Path)} when the game starts. {@link #openChannel(Path, String)} doesn't have this problem on most systems.</p>
 */
public final class TempPath implements AutoCloseable {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final int MAX_NAME_ATTEMPTS = 10;
    private static final Set<Path> DELETE_ON_EXIT = ConcurrentHashMap.newKeySet();

    static {
        try {
            Runtime.getRuntime().addShutdownHook(new Thread(TempPath::deleteAll, "Persephone-TempFileCleaner"));
        } catch (IllegalStateException ex) {
            LOGGER.debug("[PERSEPHONE] Temporary files don't get deleted anymore, because the game is exiting already", ex);
        }
    }

    private final Path path;

    private TempPath(@NotNull Path path) {
        this.path = path.toAbsolutePath();
        DELETE_ON_EXIT.add(this.path);
    }

    /**
     * Creates an empty file with a random name.
     *
     * @param directory Gets created if it doesn't exist.
     * @param prefix The start of the file name.
     * @param suffix The end of the file name, like {@code .png}.
     */
    @NotNull
    public static TempPath createFile(@NotNull Path directory, @NotNull String prefix, @NotNull String suffix) throws IOException {
        return new TempPath(Files.createTempFile(FileUtils.createDirectory(directory), prefix, suffix));
    }

    /**
     * Creates an empty directory with a random name.
     *
     * @param directory The parent directory. Gets created if it doesn't exist.
     * @param prefix The start of the directory name.
     */
    @NotNull
    public static TempPath createDirectory(@NotNull Path directory, @NotNull String prefix) throws IOException {
        return new TempPath(Files.createTempDirectory(FileUtils.createDirectory(directory), prefix));
    }

    /**
     * For temporary files and directories that the caller creates by itself, because they need a certain name or normal permissions.
     *
     * @param path Doesn't have to exist yet.
     */
    @NotNull
    public static TempPath of(@NotNull Path path) {
        return new TempPath(path);
    }

    /**
     * Writes everything that is left in the stream to a new temporary file, for code that needs a real file. The caller has to close the stream.
     *
     * @see #createFile(Path, String, String)
     */
    @NotNull
    public static TempPath copyOf(@NotNull InputStream in, @NotNull Path directory, @NotNull String prefix, @NotNull String suffix) throws IOException {
        TempPath file = createFile(directory, prefix, suffix);
        try (OutputStream out = Files.newOutputStream(file.path)) {
            in.transferTo(out);
        } catch (Throwable ex) {
            file.close();
            throw ex;
        }
        return file;
    }

    /**
     * Creates a temporary file that only this channel can use. The system deletes it when the channel gets closed, also if the game crashes.<br>
     * Never interrupt a thread that uses the channel, because that closes the channel and deletes the file.
     *
     * @param directory Gets created if it doesn't exist.
     * @param prefix The start of the file name.
     */
    @NotNull
    public static FileChannel openChannel(@NotNull Path directory, @NotNull String prefix) throws IOException {
        FileUtils.createDirectory(directory);
        for (int attempt = 1; ; attempt++) {
            Path file = directory.resolve(prefix + Long.toHexString(ThreadLocalRandom.current().nextLong()) + ".tmp");
            try {
                // Creates and opens the file in one step, so it never exists without getting deleted later
                return FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.READ, StandardOpenOption.WRITE, StandardOpenOption.DELETE_ON_CLOSE);
            } catch (FileAlreadyExistsException ex) {
                if (attempt >= MAX_NAME_ATTEMPTS) throw ex;
            }
        }
    }

    /**
     * Deletes any file or directory with everything in it when the game exits.
     */
    public static void deleteOnExit(@NotNull Path path) {
        DELETE_ON_EXIT.add(path.toAbsolutePath());
    }

    @NotNull
    public Path path() {
        return this.path;
    }

    /**
     * Deletes the file, or the directory with everything in it. Does nothing if it got moved or deleted already.
     * If that fails, for example because the file is still in use, it gets deleted when the game exits.
     */
    @Override
    public void close() {
        if (FileUtils.deleteQuietly(this.path)) DELETE_ON_EXIT.remove(this.path);
    }

    static void deleteAll() {
        DELETE_ON_EXIT.removeIf(FileUtils::deleteQuietly);
    }

}
