package de.keksuccino.persephone.file;

import org.apache.commons.io.IOUtils;
import org.apache.commons.io.output.CloseShieldOutputStream;
import org.apache.commons.lang3.SystemUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.BufferedOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Reads, writes, copies, moves and deletes files and directories.
 *
 * <ul>
 *     <li>All text is UTF-8.</li>
 *     <li>Everything that writes, copies or moves creates missing parent directories.</li>
 *     <li>Everything except appending is crash-safe: new content goes to a temporary file next to the target file first, which then replaces the
 *     target file in one step. So every file always has either its complete old or its complete new content, even if the game crashes. Only replacing a link, or a file
 *     with a directory, needs two steps.</li>
 *     <li>Links inside of directories never get followed. Copying copies the link itself, and deleting never touches what it leads to.</li>
 *     <li>Long-running operations have variants with a filter and a {@link FileTaskProgress}. Filters get the path of every file and directory inside
 *     the source directory, but not the source directory itself. If a filter rejects a directory, its content gets left out as well.</li>
 * </ul>
 *
 * See {@link FileFinder} for listing and searching files, {@link PathUtils} for file names and paths, and {@link ZipUtils} for ZIP files.
 */
public final class FileUtils {

    private static final Logger LOGGER = LogManager.getLogger();

    static final int BUFFER_SIZE = 64 * 1024;
    private static final String[] SIZE_UNITS = {"B", "KB", "MB", "GB", "TB", "PB", "EB"};

    private FileUtils() {
    }

    // ---------------------------------------- Reading ----------------------------------------

    /**
     * Reads the whole file. Never fails because of broken characters, they become replacement characters (�).
     * Skips the invisible byte order mark some Windows editors add, and reads UTF-16 files that start with one.
     */
    @NotNull
    public static String readText(@NotNull Path file) throws IOException {
        return decodeText(Files.readAllBytes(file));
    }

    /**
     * @see #readText(Path)
     * @see #readBytes(Path, long)
     */
    @NotNull
    public static String readText(@NotNull Path file, long maxBytes) throws IOException {
        return decodeText(readBytes(file, maxBytes));
    }

    /**
     * Reads everything that is left in the stream. The caller has to close the stream.
     *
     * @see #readText(Path)
     */
    @NotNull
    public static String readText(@NotNull InputStream in) throws IOException {
        return decodeText(in.readAllBytes());
    }

    /**
     * @return The text of the file, or the fallback if the file doesn't exist or can't get read. Only logs the latter as error.
     */
    @NotNull
    public static String readTextOrDefault(@NotNull Path file, @NotNull String fallback) {
        byte[] bytes = readBytesOrDefault(file, null);
        return (bytes != null) ? decodeText(bytes) : fallback;
    }

    /**
     * @return A mutable list with all lines of the file.
     * @see #readText(Path)
     */
    @NotNull
    public static List<String> readLines(@NotNull Path file) throws IOException {
        return splitLines(readText(file));
    }

    /**
     * @see #readLines(Path)
     * @see #readBytes(Path, long)
     */
    @NotNull
    public static List<String> readLines(@NotNull Path file, long maxBytes) throws IOException {
        return splitLines(readText(file, maxBytes));
    }

    /**
     * Reads everything that is left in the stream. The caller has to close the stream.
     *
     * @see #readLines(Path)
     */
    @NotNull
    public static List<String> readLines(@NotNull InputStream in) throws IOException {
        return splitLines(readText(in));
    }

    /**
     * @return The lines of the file, or the fallback if the file doesn't exist or can't get read. Only logs the latter as error.
     */
    @NotNull
    public static List<String> readLinesOrDefault(@NotNull Path file, @NotNull List<String> fallback) {
        byte[] bytes = readBytesOrDefault(file, null);
        return (bytes != null) ? splitLines(decodeText(bytes)) : fallback;
    }

    /**
     * @return The content of the file, or the fallback if the file doesn't exist or can't get read. Only logs the latter as error.
     */
    @Contract("_, !null -> !null")
    public static byte @Nullable [] readBytesOrDefault(@NotNull Path file, byte @Nullable [] fallback) {
        try {
            return Files.readAllBytes(file);
        } catch (NoSuchFileException ex) {
            return fallback;
        } catch (IOException ex) {
            LOGGER.error("[PERSEPHONE] Failed to read file: {}", file, ex);
            return fallback;
        }
    }

    /**
     * Reads a file that comes from an untrusted source, without the risk of running out of memory.
     *
     * @throws IOException If the file can't get read or has more bytes than allowed.
     */
    public static byte @NotNull [] readBytes(@NotNull Path file, long maxBytes) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            return readBytes(in, maxBytes);
        }
    }

    /**
     * Reads everything that is left in the stream. The caller has to close the stream.
     *
     * @throws IOException If the stream can't get read or has more bytes than allowed.
     */
    public static byte @NotNull [] readBytes(@NotNull InputStream in, long maxBytes) throws IOException {
        // No array can be bigger than this
        int limit = Math.clamp(maxBytes, 0, Integer.MAX_VALUE - 9);
        byte[] bytes = in.readNBytes(limit + 1);
        if (bytes.length > limit) throw new IOException("The content is bigger than the allowed " + formatSize(limit));
        return bytes;
    }

    /**
     * Copies everything that is left in a stream to another one. The caller has to close both streams.
     *
     * @param progress Counts the copied bytes and can cancel the copying.
     * @return The amount of copied bytes.
     */
    public static long transfer(@NotNull InputStream in, @NotNull OutputStream out, @Nullable FileTaskProgress progress) throws IOException {
        if (progress == null) return in.transferTo(out);
        long transferred = 0L;
        byte[] buffer = new byte[BUFFER_SIZE];
        int read;
        while ((read = in.read(buffer)) != -1) {
            progress.throwIfCancelled();
            out.write(buffer, 0, read);
            progress.addProcessedBytes(read);
            transferred += read;
        }
        return transferred;
    }

    // ---------------------------------------- Writing ----------------------------------------

    /**
     * Replaces the content of the file, or creates it. All other write methods use this one.<br>
     * Waits until the content really is on the drive, so it also survives power losses. That takes a moment, so avoid writing lots of small files with it in the render thread.
     * If the file is a link, the file it leads to gets written. Files that are read-only don't get replaced.
     *
     * @param content Writes the new content. Its stream is buffered and doesn't have to get closed.
     * @throws IOException If the content could not get written. The file keeps its old content then.
     */
    public static void write(@NotNull Path file, @NotNull ContentWriter content) throws IOException {
        write(file, content, true);
    }

    /**
     * Like {@link #writeText(Path, String)}, but doesn't wait until the content really is on the drive. So it's fast enough for files that get written all the time and in the render thread,
     * like settings. The file is never incomplete if the game crashes, but after a power loss, it can be.
     */
    public static void writeTextWithoutWaiting(@NotNull Path file, @NotNull String text) throws IOException {
        write(file, out -> out.write(text.getBytes(StandardCharsets.UTF_8)), false);
    }

    private static void write(@NotNull Path file, @NotNull ContentWriter content, boolean waitForDrive) throws IOException {
        Path target = FilePrimitives.resolveLink(file);
        // Replacing a file only needs access to its directory, so without this check, files that users protected on purpose would get replaced
        if (Files.exists(target) && !Files.isWritable(target)) throw new AccessDeniedException(target.toString(), null, "The file is read-only");
        createParentDirectories(target);
        FilePrimitives.place(target, FileConflictStrategy.OVERWRITE, tempFile -> {
            FilePrimitives.createFileLike(target, tempFile);
            try (OutputStream out = new BufferedOutputStream(Files.newOutputStream(tempFile, StandardOpenOption.WRITE), BUFFER_SIZE)) {
                content.writeTo(CloseShieldOutputStream.wrap(out));
            }
            if (waitForDrive) FilePrimitives.flushToDrive(tempFile);
            FilePrimitives.copyPermissionsQuietly(target, tempFile);
        });
    }

    public static void writeBytes(@NotNull Path file, byte @NotNull [] content) throws IOException {
        write(file, out -> out.write(content));
    }

    public static void writeText(@NotNull Path file, @NotNull String text) throws IOException {
        writeBytes(file, text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Writes every line with a line break ({@code \n}) after it.
     */
    public static void writeLines(@NotNull Path file, @NotNull Iterable<? extends CharSequence> lines) throws IOException {
        writeText(file, joinLines(lines));
    }

    /**
     * Writes everything that is left in the stream to the file. The caller has to close the stream.
     */
    public static void writeStream(@NotNull Path file, @NotNull InputStream in, @Nullable FileTaskProgress progress) throws IOException {
        write(file, out -> transfer(in, out, progress));
    }

    /**
     * Only writes if the file doesn't have this content yet, which protects the drive and doesn't wake up programs that watch the file.
     *
     * @return If the file got written.
     */
    public static boolean writeBytesIfChanged(@NotNull Path file, byte @NotNull [] content) throws IOException {
        if (FilePrimitives.isFile(file) && (Files.size(file) == content.length) && Arrays.equals(Files.readAllBytes(file), content)) return false;
        writeBytes(file, content);
        return true;
    }

    /**
     * @see #writeBytesIfChanged(Path, byte[])
     */
    public static boolean writeTextIfChanged(@NotNull Path file, @NotNull String text) throws IOException {
        return writeBytesIfChanged(file, text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Adds content to the end of the file, or creates it. Unlike all other write methods, this is not crash-safe, because it changes the file directly.
     */
    public static void appendBytes(@NotNull Path file, byte @NotNull [] content) throws IOException {
        createParentDirectories(file);
        Files.write(file, content, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);
    }

    /**
     * @see #appendBytes(Path, byte[])
     */
    public static void appendText(@NotNull Path file, @NotNull String text) throws IOException {
        appendBytes(file, text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Adds every line with a line break ({@code \n}) after it.
     *
     * @see #appendBytes(Path, byte[])
     */
    public static void appendLines(@NotNull Path file, @NotNull Iterable<? extends CharSequence> lines) throws IOException {
        appendText(file, joinLines(lines));
    }

    /**
     * Copies a file out of a mod JAR, but only writes if the target doesn't have the same content yet.
     *
     * @param owner Any class of the mod that has the resource.
     * @param resourcePath The absolute path of the resource, like {@code /assets/modname/default_config.json}.
     * @param keepExisting If an existing file should stay as it is, even if its content is different. For files that users can edit.
     * @return If the file got written.
     * @throws FileNotFoundException If there is no such resource.
     */
    public static boolean extractResource(@NotNull Class<?> owner, @NotNull String resourcePath, @NotNull Path target, boolean keepExisting) throws IOException {
        boolean exists = FilePrimitives.isFile(target);
        if (exists && keepExisting) return false;
        if (exists) {
            try (InputStream resource = openResource(owner, resourcePath); InputStream existing = Files.newInputStream(target)) {
                if (IOUtils.contentEquals(resource, existing)) return false;
            }
        }
        try (InputStream resource = openResource(owner, resourcePath)) {
            writeStream(target, resource, null);
        }
        return true;
    }

    // ---------------------------------------- Creating ----------------------------------------

    /**
     * Creates the directory and all missing parent directories. On Windows, all of them with a dot at the start of their name get hidden, like on all other systems.
     *
     * @return The given directory.
     */
    @NotNull
    public static Path createDirectory(@NotNull Path directory) throws IOException {
        if (Files.isDirectory(directory)) return directory;
        List<Path> dotDirectories = SystemUtils.IS_OS_WINDOWS ? findMissingDotDirectories(directory) : List.of();
        Files.createDirectories(directory);
        for (Path dotDirectory : dotDirectories) {
            try {
                Files.setAttribute(dotDirectory, "dos:hidden", true);
            } catch (IOException | UnsupportedOperationException ex) {
                LOGGER.debug("[PERSEPHONE] Failed to hide directory: {}", dotDirectory, ex);
            }
        }
        return directory;
    }

    /**
     * @return All directories with a dot at the start of their name that have to get created for the given directory.
     */
    @NotNull
    static List<Path> findMissingDotDirectories(@NotNull Path directory) {
        List<Path> dotDirectories = new ArrayList<>();
        for (Path current = directory.toAbsolutePath(); (current != null) && !Files.exists(current); current = current.getParent()) {
            // Temporary directories get their real name once they are complete, and would stay hidden then
            if (PathUtils.getFileName(current).startsWith(".") && !FilePrimitives.isTempPath(current)) dotDirectories.add(current);
        }
        return dotDirectories;
    }

    /**
     * Like {@link #createDirectory(Path)}, but only logs failures. Meant for constants.
     */
    @NotNull
    public static Path createDirectoryQuietly(@NotNull Path directory) {
        try {
            createDirectory(directory);
        } catch (IOException ex) {
            LOGGER.error("[PERSEPHONE] Failed to create directory: {}", directory, ex);
        }
        return directory;
    }

    public static void createParentDirectories(@NotNull Path file) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) createDirectory(parent);
    }

    /**
     * @return The given path if nothing exists there, or the first free one with a number before the extension, like {@code image_1.png}.
     */
    @NotNull
    public static Path findAvailableFile(@NotNull Path file) {
        String extension = PathUtils.getExtension(file);
        return findAvailablePath(file, PathUtils.getNameWithoutExtension(file), extension.isEmpty() ? "" : ("." + extension));
    }

    /**
     * Like {@link #findAvailableFile(Path)}, but the number always comes last, because dots in the names of directories don't start an extension.
     */
    @NotNull
    public static Path findAvailableDirectory(@NotNull Path directory) {
        return findAvailablePath(directory, PathUtils.getFileName(directory), "");
    }

    @NotNull
    private static Path findAvailablePath(@NotNull Path path, @NotNull String name, @NotNull String suffix) {
        Path available = path;
        for (int i = 1; Files.exists(available, LinkOption.NOFOLLOW_LINKS); i++) {
            available = path.resolveSibling(PathUtils.joinWithinLimit(name, "_" + i + suffix));
        }
        return available;
    }

    /**
     * Lets everyone who can read the file also run it. Does nothing on Windows, where the extension decides that.
     */
    public static void setExecutable(@NotNull Path file) throws IOException {
        if (!FilePrimitives.supportsPosixPermissions(file)) return;
        Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(file);
        permissions.add(PosixFilePermission.OWNER_EXECUTE);
        if (permissions.contains(PosixFilePermission.GROUP_READ)) permissions.add(PosixFilePermission.GROUP_EXECUTE);
        if (permissions.contains(PosixFilePermission.OTHERS_READ)) permissions.add(PosixFilePermission.OTHERS_EXECUTE);
        Files.setPosixFilePermissions(file, permissions);
    }

    // ---------------------------------------- Copying ----------------------------------------

    /**
     * Copies a file or directory and replaces existing files.
     *
     * @see #copy(Path, Path, FileConflictStrategy, Predicate, FileTaskProgress)
     */
    @NotNull
    public static Path copy(@NotNull Path source, @NotNull Path target) throws IOException {
        return copy(source, target, FileConflictStrategy.OVERWRITE, null, null);
    }

    /**
     * Copies a file or a directory with everything in it. Copied files keep their modification time, and files and directories keep their permissions.<br>
     * If the target directory exists already, the source gets merged into it.<br>
     * Windows only lets some users create links, so copying a directory with links in it fails there for everyone else. Use a filter to leave them out.
     *
     * @param target The path of the copy itself, not the directory it should end up in.
     * @param conflicts What to do with files that exist already.
     * @param filter Decides what gets copied out of a directory.
     * @param progress Cancelling it keeps everything that got copied so far, but never leaves incomplete files behind.
     * @return The path of the copy, which is only different from the target if it got renamed.
     */
    @NotNull
    public static Path copy(@NotNull Path source, @NotNull Path target, @NotNull FileConflictStrategy conflicts, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        return FileTreeOperations.copy(source, target, conflicts, filter, progress);
    }

    // ---------------------------------------- Moving ----------------------------------------

    /**
     * Moves or renames a file or directory and replaces existing files.
     *
     * @see #move(Path, Path, FileConflictStrategy, Predicate, FileTaskProgress)
     */
    @NotNull
    public static Path move(@NotNull Path source, @NotNull Path target) throws IOException {
        return move(source, target, FileConflictStrategy.OVERWRITE, null, null);
    }

    /**
     * Moves or renames a file or a directory with everything in it. That is instant on the same drive. Moving to another drive copies everything first and
     * then deletes the source, so nothing gets lost if it fails. Files that change or get added to the source in the meantime stay there.
     * If the directory has links in it, moving it to another drive has the same limits as {@link #copy(Path, Path, FileConflictStrategy, Predicate, FileTaskProgress) copying}.<br>
     * If the target directory exists already, the source gets merged into it. Files that got skipped or rejected by the filter stay in the source directory.
     * With a filter, a directory can't replace a file.
     *
     * @param target The new path of the file or directory itself, not the directory it should end up in.
     * @param conflicts What to do with files that exist already.
     * @param filter Decides what gets moved out of a directory.
     * @param progress Cancelling it keeps everything that got moved so far.
     * @return The new path, which is only different from the target if it got renamed.
     */
    @NotNull
    public static Path move(@NotNull Path source, @NotNull Path target, @NotNull FileConflictStrategy conflicts, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        return FileTreeOperations.move(source, target, conflicts, filter, progress);
    }

    /**
     * Replaces a directory as a whole, instead of merging it like {@link #move(Path, Path)}. If anything fails, both directories stay as they were.
     * If the game crashes at the worst possible moment, the old directory still exists as backup next to the target, see {@link FileBackups}.
     *
     * @param newDirectory Gets moved to the target. Can't be a link.
     * @param target The directory that gets replaced. Doesn't have to exist. If it is a link, the directory it leads to gets replaced.
     */
    public static void replaceDirectory(@NotNull Path newDirectory, @NotNull Path target) throws IOException {
        FileTreeOperations.replaceDirectory(newDirectory, target);
    }

    // ---------------------------------------- Deleting ----------------------------------------

    /**
     * Permanently deletes a file, a link, or a directory with everything in it. Does nothing if the path doesn't exist.
     */
    public static void delete(@NotNull Path path) throws IOException {
        delete(path, null, null);
    }

    /**
     * Permanently deletes a file, a link, or a directory with everything in it. Does nothing if the path doesn't exist.
     *
     * @param filter Decides what gets deleted out of a directory. The directory stays if anything is left in it.
     * @param progress Counts the size of the deleted files. Cancelling it doesn't restore what got deleted so far.
     */
    public static void delete(@NotNull Path path, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        FileTreeOperations.delete(path, filter, progress);
    }

    /**
     * Like {@link #delete(Path)}, but only logs failures. Meant for cleaning up temporary files.
     *
     * @return If nothing exists at the path anymore.
     */
    public static boolean deleteQuietly(@NotNull Path path) {
        try {
            delete(path);
            return true;
        } catch (IOException | RuntimeException ex) {
            LOGGER.warn("[PERSEPHONE] Failed to delete: {}", path, ex);
            return false;
        }
    }

    /**
     * Permanently deletes everything in the directory. Creates the directory if it doesn't exist, so afterwards there always is an empty one.
     * If the directory is a link, it empties the directory the link leads to.
     */
    public static void clearDirectory(@NotNull Path directory) throws IOException {
        clearDirectory(directory, null, null);
    }

    /**
     * @param filter Decides what gets deleted. Directories stay if anything is left in them.
     * @param progress Counts the size of the deleted files. Cancelling it doesn't restore what got deleted so far.
     * @see #clearDirectory(Path)
     */
    public static void clearDirectory(@NotNull Path directory, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        FileTreeOperations.clear(directory, filter, progress);
    }

    // ---------------------------------------- Information ----------------------------------------

    /**
     * @return The size of the file, or of everything in the directory, in bytes. 0 if it doesn't exist. Leaves out everything that can't get read.
     */
    public static long getSize(@NotNull Path path) throws IOException {
        return getSize(path, null, null);
    }

    /**
     * @param filter Decides what counts in a directory.
     * @param cancellation Only gets used to cancel the operation.
     * @see #getSize(Path)
     */
    public static long getSize(@NotNull Path path, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress cancellation) throws IOException {
        Path root = FilePrimitives.resolveLink(path);
        return FileTreeOperations.measure(root, FileTreeOperations.translateFilter(path, root, filter), cancellation);
    }

    /**
     * @param path Doesn't have to exist.
     * @return How many bytes can still get written to the drive of the path.
     */
    public static long getUsableSpace(@NotNull Path path) throws IOException {
        return Files.getFileStore(ConfinedPathResolver.findExistingAncestor(path)).getUsableSpace();
    }

    /**
     * Formats a size in a short, readable way, like {@code 12.4 MB}. One KB has 1024 bytes, like in the file manager of Windows.
     */
    @NotNull
    public static String formatSize(long bytes) {
        double value = bytes;
        int unit = 0;
        // Compares the rounded value, so there never is something like "1024.0 KB"
        while (((Math.round(Math.abs(value) * 10.0D) / 10.0D) >= 1024.0D) && (unit < (SIZE_UNITS.length - 1))) {
            value /= 1024.0D;
            unit++;
        }
        return (unit == 0) ? (bytes + " " + SIZE_UNITS[0]) : String.format(Locale.ROOT, "%.1f %s", value, SIZE_UNITS[unit]);
    }

    /**
     * @return If both files exist and have exactly the same content.
     */
    public static boolean hasSameContent(@NotNull Path firstFile, @NotNull Path secondFile) throws IOException {
        return FilePrimitives.isFile(firstFile) && FilePrimitives.isFile(secondFile) && (Files.mismatch(firstFile, secondFile) == -1L);
    }

    // ---------------------------------------- Helpers ----------------------------------------

    @NotNull
    static String decodeText(byte @NotNull [] bytes) {
        Charset charset = StandardCharsets.UTF_8;
        int start = 0;
        if (startsWith(bytes, 0xEF, 0xBB, 0xBF)) {
            start = 3;
        } else if (startsWith(bytes, 0xFF, 0xFE)) {
            charset = StandardCharsets.UTF_16LE;
            start = 2;
        } else if (startsWith(bytes, 0xFE, 0xFF)) {
            charset = StandardCharsets.UTF_16BE;
            start = 2;
        }
        return new String(bytes, start, bytes.length - start, charset);
    }

    private static boolean startsWith(byte @NotNull [] bytes, int... prefix) {
        if (bytes.length < prefix.length) return false;
        for (int i = 0; i < prefix.length; i++) {
            if ((bytes[i] & 0xFF) != prefix[i]) return false;
        }
        return true;
    }

    @NotNull
    private static List<String> splitLines(@NotNull String text) {
        return text.lines().collect(Collectors.toCollection(ArrayList::new));
    }

    @NotNull
    private static String joinLines(@NotNull Iterable<? extends CharSequence> lines) {
        StringBuilder text = new StringBuilder();
        for (CharSequence line : lines) {
            text.append(line).append('\n');
        }
        return text.toString();
    }

    @NotNull
    private static InputStream openResource(@NotNull Class<?> owner, @NotNull String resourcePath) throws FileNotFoundException {
        InputStream in = owner.getResourceAsStream(resourcePath);
        if (in == null) throw new FileNotFoundException("Resource of " + owner.getName() + " not found: " + resourcePath);
        return in;
    }

    /**
     * Writes the content of a file.
     */
    @FunctionalInterface
    public interface ContentWriter {

        void writeTo(@NotNull OutputStream out) throws IOException;

    }

}
