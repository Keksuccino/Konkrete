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
 * Opens files with the default program of the system, and directories in its file manager. Only works on the client. For web links, there is
 * {@link de.keksuccino.persephone.web.LinkOpener}.
 *
 * <p><b>Only works for common images, audio, videos, simple text files and normal directories.</b> Everything else gets rejected, because many types can start a program. That
 * also affects harmless ones like PDF, HTML, SVG and ZIP. {@link FileTypeRules#isOpenableFileName(String)} tells if a type works.</p>
 *
 * <p>For a few seconds, a {@link UserPathResolver} with a {@link PathProtection} doesn't allow changes to what just got opened, so nobody can replace it while the system is
 * still busy with opening it. Code that uses {@link FileUtils} without such a resolver can still change it.</p>
 */
public final class FileOpener {

    private static final Logger LOGGER = LogManager.getLogger();

    private FileOpener() {
    }

    /**
     * Opens a file with its default program, or a directory in the file manager. Only works for types that are safe to open, like images and simple text files, see
     * {@link FileTypeRules#isOpenableFileName(String)}.
     *
     * <p>Returns before the file is open. Without an exception, the system got told to open it. Nobody finds out if that worked, Minecraft only logs it if it didn't.</p>
     *
     * @param path If it is a link, what it leads to gets checked and opened.
     * @throws UnsafeFileException If this is no type that is known to be safe, even if the file is harmless, or if a directory is a program, like the apps of macOS.
     * @throws IOException If the path doesn't exist, or if this is a dedicated server.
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
     * Opens a file with its default program, or a directory in the file manager, like {@link #open(Path)}, but only logs failures. It also only logs it if the type isn't safe
     * to open.
     *
     * @return If the system got told to open the file or directory. That doesn't mean that it worked.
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
     * Thrown when a file or directory doesn't get opened, because it isn't one of the types that are known to be safe. It can still be harmless.
     */
    public static final class UnsafeFileException extends FileSystemException {

        private UnsafeFileException(@NotNull Path path) {
            super(path.toString(), null, "Opening files of this type could start a program");
        }

    }

}
