package de.keksuccino.persephone.file;

import com.mojang.blaze3d.Blaze3D;
import de.keksuccino.persephone.platform.Services;
import de.keksuccino.persephone.window.OffscreenTestClient;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Opens files and directories with the default program of the system, but only if that can't start a program, see {@link FileTypeRules}.
 * Only works on the client.
 *
 * <p>{@link PathProtection} keeps everything that got opened from changing for a few seconds, so nothing can replace it while the system is still busy with opening it.</p>
 */
public final class FileOpener {

    private static final Logger LOGGER = LogManager.getLogger();

    private FileOpener() {
    }

    /**
     * Opens a file with its default program, or a directory in the file manager.
     *
     * @throws UnsafeFileException If opening it could start a program.
     */
    public static void open(@NotNull Path path) throws IOException {
        // Links get resolved first, so the checks see what really gets opened, and changing a link afterwards has no effect anymore
        Path realPath = requireOpenable(path);
        if (!Services.PLATFORM.isOnClient()) throw new IOException("Files can only get opened on the client: " + path);
        RecentlyOpenedPaths.INSTANCE.add(realPath);
        // Test clients must never open anything on the screen of the user, see TESTING_GUIDELINES.md
        if (OffscreenTestClient.isEnabled()) {
            LOGGER.info("[PERSEPHONE] Off-screen test client mode: Skipped opening {}", realPath);
            return;
        }
        Blaze3D.openPath(realPath);
    }

    /**
     * Like {@link #open(Path)}, but only logs failures.
     *
     * @return If the system got told to open the file or directory.
     */
    public static boolean openQuietly(@NotNull Path path) {
        try {
            open(path);
            return true;
        } catch (IOException ex) {
            LOGGER.error("[PERSEPHONE] Failed to open: {}", path, ex);
            return false;
        }
    }

    /**
     * @return The real path of the file or directory.
     */
    @NotNull
    static Path requireOpenable(@NotNull Path path) throws IOException {
        Path realPath = path.toRealPath();
        boolean openable = Files.isDirectory(realPath) ? FileTypeRules.isOpenableDirectory(realPath) : (FilePrimitives.isFile(realPath) && FileTypeRules.isOpenableFileName(PathUtils.getFileName(realPath)));
        if (!openable) throw new UnsafeFileException(path);
        return realPath;
    }

    /**
     * Thrown when opening a file or directory could start a program.
     */
    public static final class UnsafeFileException extends FileSystemException {

        private UnsafeFileException(@NotNull Path path) {
            super(path.toString(), null, "Opening files of this type could start a program");
        }

    }

}
