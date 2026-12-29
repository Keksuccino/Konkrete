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
 * <p><b>None of these methods checks if a path is allowed.</b> They replace and delete whatever they get told to, and nothing goes to the trash. So paths that come from users, configs, downloads or
 * other players have to be checked first, with a {@link UserPathResolver} or with {@link PathUtils#resolveInside(Path, String)}.</p>
 *
 * <ul>
 *     <li>All text gets written as UTF-8.</li>
 *     <li>Everything runs in the thread that calls it, so use a background thread for big files and directories.</li>
 *     <li>Everything that writes, copies or moves creates missing parent directories.</li>
 *     <li>Everything except appending is crash-safe: new content goes to a temporary file next to the target file first, which then replaces the target file in one step. So every file always has
 *     either its complete old or its complete new content, even if the game crashes. Only replacing a link, or a file with a directory, needs two steps. After a crash, the temporary file can stay
 *     there, with a name like {@code .persephone-1a2b3c.tmp}.</li>
 *     <li>Links inside of directories never get followed. Copying copies the link itself, and deleting never touches what it leads to.</li>
 *     <li>Long-running operations have variants with a filter and a {@link FileTaskProgress}. Filters get the path of every file and directory inside the source directory, but not the source
 *     directory itself. They can get called more than once for the same path. If a filter rejects a directory, its content gets left out as well.</li>
 * </ul>
 *
 * <p>See {@link FileFinder} for listing and searching files, {@link PathUtils} for file names and paths, {@link ZipUtils} for ZIP files, {@link FileBackups} for backups, and {@link TempPath} for
 * temporary files.</p>
 */
public final class FileUtils {

    private static final Logger LOGGER = LogManager.getLogger();

    static final int BUFFER_SIZE = 64 * 1024;
    private static final String[] SIZE_UNITS = {"B", "KB", "MB", "GB", "TB", "PB", "EB"};

    private FileUtils() {
    }

    // ---------------------------------------- Reading ----------------------------------------

    /**
     * Reads the whole file as UTF-8 text. Never fails because of broken characters, they become replacement characters (�).
     * Skips the invisible byte order mark some Windows editors add, and reads UTF-16 files that start with one.
     *
     * @throws NoSuchFileException If the file doesn't exist.
     */
    @NotNull
    public static String readText(@NotNull Path file) throws IOException {
        return decodeText(Files.readAllBytes(file));
    }

    /**
     * Like {@link #readText(Path)}, but fails with an {@link IOException} if the file has more than the given number of bytes, so a huge file can't fill the memory. Use it for files from untrusted
     * sources, like downloads.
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
     * Like {@link #readText(Path)}, but returns the fallback instead of throwing an exception if the file doesn't exist or can't get read. Only logs the latter as error.
     *
     * <p><b>Never use this for files that get written again later.</b> The caller can't tell if the file is missing or only couldn't get read for a moment, and would replace its real content with the
     * fallback. Use {@link #readText(Path)} there, and only handle a {@link NoSuchFileException} as missing file.</p>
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
     * Like {@link #readLines(Path)}, but fails with an {@link IOException} if the file has more than the given number of bytes, so a huge file can't fill the memory. Use it for files from untrusted
     * sources, like downloads.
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
     * Like {@link #readLines(Path)}, but returns the fallback instead of throwing an exception if the file doesn't exist or can't get read. Only logs the latter as error.
     *
     * <p><b>Never use this for files that get written again later</b>, because after a failed read, the fallback would replace their real content. See {@link #readTextOrDefault(Path, String)}.</p>
     */
    @NotNull
    public static List<String> readLinesOrDefault(@NotNull Path file, @NotNull List<String> fallback) {
        byte[] bytes = readBytesOrDefault(file, null);
        return (bytes != null) ? splitLines(decodeText(bytes)) : fallback;
    }

    /**
     * Reads the whole file, but returns the fallback instead of throwing an exception if the file doesn't exist or can't get read. Only logs the latter as error.
     *
     * <p><b>Never use this for files that get written again later</b>, because after a failed read, the fallback would replace their real content. See {@link #readTextOrDefault(Path, String)}.</p>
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
     * @param progress Counts the copied bytes. Add the size with {@link FileTaskProgress#addTotalBytes(long)} before if it is known, otherwise the progress stays at 0. Cancelling throws a
     *                 {@link java.util.concurrent.CancellationException}, but only after the current read, so a stream that hangs can't get cancelled.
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
     * Replaces the content of the file, or creates it. For content that should go straight to the drive, for example because it is too big for the memory. For everything else,
     * {@link #writeText(Path, String)} and {@link #writeBytes(Path, byte[])} are easier.<br>
     * Waits until the content really is on the drive, so it also survives power losses. That takes a moment, so don't use it in the render thread or for files that get saved all the time.
     * {@link #writeTextWithoutWaiting(Path, String)} is made for that.<br>
     * If the file is a link, the file it leads to gets written.
     *
     * @param content Writes the new content. Its stream is buffered and doesn't have to get closed.
     * @throws java.nio.file.AccessDeniedException If the file is read-only. Those never get replaced, because users can protect files that way.
     * @throws IOException If the content could not get written. The file keeps its old content then.
     */
    public static void write(@NotNull Path file, @NotNull ContentWriter content) throws IOException {
        write(file, content, true);
    }

    /**
     * Replaces the content of the file with the text as UTF-8, or creates it. Unlike {@link #writeText(Path, String)}, it doesn't wait until the text really is on the drive. So it's fast enough for
     * files that get written all the time and in the render thread, like settings. The file is never incomplete if the game crashes, but after a power loss, it can be.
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

    /**
     * Replaces the content of the file, or creates it. Waits until everything really is on the drive, so avoid it in the render thread. Fails for read-only files, see
     * {@link #write(Path, ContentWriter)}.
     */
    public static void writeBytes(@NotNull Path file, byte @NotNull [] content) throws IOException {
        write(file, out -> out.write(content));
    }

    /**
     * Replaces the content of the file with the text as UTF-8, or creates it. Fails for read-only files, see {@link #write(Path, ContentWriter)}.<br>
     * Waits until everything really is on the drive, which takes a moment. Use {@link #writeTextWithoutWaiting(Path, String)} in the render thread, and for files that get saved all the time, like
     * settings.
     */
    public static void writeText(@NotNull Path file, @NotNull String text) throws IOException {
        writeBytes(file, text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Replaces the content of the file with the lines, or creates it. Every line gets a line break ({@code \n}) after it.
     *
     * @see #writeText(Path, String)
     */
    public static void writeLines(@NotNull Path file, @NotNull Iterable<? extends CharSequence> lines) throws IOException {
        writeText(file, joinLines(lines));
    }

    /**
     * Replaces the content of the file with everything that is left in the stream, or creates it. The caller has to close the stream.
     *
     * @param progress Counts the written bytes. Add the size with {@link FileTaskProgress#addTotalBytes(long)} before if it is known, otherwise the progress stays at 0. Cancelling throws a
     *                 {@link java.util.concurrent.CancellationException}, and the file keeps its old content.
     * @see #write(Path, ContentWriter)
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
     * Like {@link #writeText(Path, String)}, but only writes if the file doesn't have this content yet, see {@link #writeBytesIfChanged(Path, byte[])}.
     *
     * @return If the file got written.
     */
    public static boolean writeTextIfChanged(@NotNull Path file, @NotNull String text) throws IOException {
        return writeBytesIfChanged(file, text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Adds content to the end of the file, or creates it. Unlike all other write methods, this is not crash-safe, because it changes the file directly. If the game crashes in the middle, only a part
     * of the new content is in the file.
     */
    public static void appendBytes(@NotNull Path file, byte @NotNull [] content) throws IOException {
        createParentDirectories(file);
        Files.write(file, content, StandardOpenOption.CREATE, StandardOpenOption.WRITE, StandardOpenOption.APPEND);
    }

    /**
     * Adds the text as UTF-8 to the end of the file, or creates it. Doesn't add a line break. Not crash-safe, see {@link #appendBytes(Path, byte[])}.
     */
    public static void appendText(@NotNull Path file, @NotNull String text) throws IOException {
        appendBytes(file, text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Adds the lines to the end of the file, or creates it. Every line gets a line break ({@code \n}) after it. Not crash-safe, see {@link #appendBytes(Path, byte[])}.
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
     * Like {@link #createDirectory(Path)}, but only logs failures instead of throwing an exception, so it can set the value of a static field.
     *
     * @return The given directory. It may not exist if creating it failed.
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
     * Finds a free path for a new file. Doesn't create or reserve anything, so another thread can get the same path until the file exists. To copy, move or unpack something to a free path, use
     * {@link FileConflictStrategy#RENAME} instead, which doesn't have this problem.
     *
     * @return The given path if nothing exists there, or the first free one with a number before the extension, like {@code image_1.png}.
     */
    @NotNull
    public static Path findAvailableFile(@NotNull Path file) {
        String extension = PathUtils.getExtension(file);
        return findAvailablePath(file, PathUtils.getNameWithoutExtension(file), extension.isEmpty() ? "" : ("." + extension));
    }

    /**
     * Finds a free path for a new directory. Like {@link #findAvailableFile(Path)}, but the number always comes last, because dots in the names of directories don't start an extension. Doesn't
     * reserve the path either.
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
     * Copies a file or directory. Existing files get replaced permanently.<br>
     * If the target directory exists already, the source gets merged into it: files with the same path get replaced, and everything else in the target stays. If an existing file should never get
     * replaced, use {@link #copy(Path, Path, FileConflictStrategy, Predicate, FileTaskProgress)}.
     *
     * @param target The path of the copy itself, like {@code directory.resolve("image.png")}, not the directory it should end up in. Copying a file to the path of an existing directory fails, so a
     *               file never replaces a directory.
     */
    @NotNull
    public static Path copy(@NotNull Path source, @NotNull Path target) throws IOException {
        return copy(source, target, FileConflictStrategy.OVERWRITE, null, null);
    }

    /**
     * Copies a file or a directory with everything in it. Copied files keep their modification time, and files and directories keep their permissions.
     *
     * <ul>
     *     <li>If the target directory exists already, the source gets merged into it.</li>
     *     <li>If something fails in the middle, everything that got copied so far stays. So a directory can be incomplete then, but a single file never is.</li>
     *     <li>If the source itself is a link, the file or directory it leads to gets copied. Links inside of the source get copied as links.</li>
     *     <li>Windows only lets some users create links, so copying a directory with links in it fails there for everyone else. Use a filter to leave them out.</li>
     * </ul>
     *
     * @param target The path of the copy itself, not the directory it should end up in.
     * @param conflicts What to do with files that exist already.
     * @param filter Decides what gets copied out of a directory.
     * @param progress Counts the copied bytes. The total size gets added automatically. Cancelling throws a {@link java.util.concurrent.CancellationException} and keeps everything that got copied so
     *                 far, but never leaves incomplete files behind.
     * @return The path of the copy, which is only different from the target if it got renamed. Also the target if the file got skipped.
     */
    @NotNull
    public static Path copy(@NotNull Path source, @NotNull Path target, @NotNull FileConflictStrategy conflicts, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        return FileTreeOperations.copy(source, target, conflicts, filter, progress);
    }

    // ---------------------------------------- Moving ----------------------------------------

    /**
     * Moves or renames a file or directory. Existing files get replaced permanently.<br>
     * If the target directory exists already, the source gets merged into it: files with the same path get replaced, and everything else in the target stays. If that fails in the middle, some files
     * are in the target already, and nothing gets moved back. If an existing file should never get replaced, use {@link #move(Path, Path, FileConflictStrategy, Predicate, FileTaskProgress)}. To
     * replace a directory as a whole, use {@link #replaceDirectory(Path, Path)}.
     *
     * @param target The new path itself, like {@code directory.resolve("image.png")}, not the directory it should end up in. Moving a file to the path of an existing directory fails, so a file never
     *               replaces a directory.
     */
    @NotNull
    public static Path move(@NotNull Path source, @NotNull Path target) throws IOException {
        return move(source, target, FileConflictStrategy.OVERWRITE, null, null);
    }

    /**
     * Moves or renames a file or a directory with everything in it. That is instant on the same drive. Moving to another drive copies everything first and then deletes the source. Files that change
     * or get added to the source in the meantime stay there.
     *
     * <p>What is left if it fails or gets cancelled in the middle depends on the target:</p>
     * <ul>
     *     <li>If the target doesn't exist and there is no filter, a directory arrives there as a whole or not at all.</li>
     *     <li>If the target directory exists already, the source gets merged into it. With that, and with a filter, everything in the directory gets moved one by one. So some files are in the target
     *     then, and the rest still is in the source. Nothing gets moved back, and files that got replaced are gone.</li>
     * </ul>
     *
     * <p>Files that got skipped or rejected by the filter stay in the source directory. With a filter, a directory can't replace a file.</p>
     *
     * <p>If the source itself is a link, only the link gets moved, so a relative one can lead to nowhere after it. On Windows, moving a directory with links in it to another drive fails for users who
     * aren't allowed to create links.</p>
     *
     * @param target The new path of the file or directory itself, not the directory it should end up in.
     * @param conflicts What to do with files that exist already.
     * @param filter Decides what gets moved out of a directory.
     * @param progress Counts the moved bytes. The total size gets added automatically. Cancelling throws a {@link java.util.concurrent.CancellationException}.
     * @return The new path, which is only different from the target if it got renamed. Also the target if the file got skipped and still is at its old path.
     */
    @NotNull
    public static Path move(@NotNull Path source, @NotNull Path target, @NotNull FileConflictStrategy conflicts, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        return FileTreeOperations.move(source, target, conflicts, filter, progress);
    }

    /**
     * Replaces a directory as a whole, for example with a newer version of it. Unlike with {@link #move(Path, Path)}, nothing of the old directory stays. It gets permanently deleted once the new one
     * is in its place.
     *
     * <p>If anything fails, both directories stay as they were. Only if the game crashes in the short moment between moving the old directory away and moving the new one to its place, the target
     * doesn't exist. The old directory is next to it then, with a name like {@code name_old} (see {@link FileBackups}), and nothing moves it back automatically.</p>
     *
     * @param newDirectory Gets moved to the target, so it doesn't exist at its old path anymore. Can't be a link, and none of the two directories can be inside of the other one.
     * @param target The directory that gets replaced. Doesn't have to exist. If it is a link, the directory it leads to gets replaced.
     * @throws java.nio.file.NotDirectoryException If the new directory is a link or a file, or if the target is a file.
     */
    public static void replaceDirectory(@NotNull Path newDirectory, @NotNull Path target) throws IOException {
        FileTreeOperations.replaceDirectory(newDirectory, target);
    }

    // ---------------------------------------- Deleting ----------------------------------------

    /**
     * Permanently deletes a file, a link (but never what it leads to), or a directory with everything in it. Also deletes read-only files. Does nothing if the path doesn't exist.<br>
     * Stops with an exception at the first file that can't get deleted, for example because another program still uses it. Everything that got deleted before that is gone.
     */
    public static void delete(@NotNull Path path) throws IOException {
        delete(path, null, null);
    }

    /**
     * Permanently deletes a file, a link (but never what it leads to), or a directory with everything in it that the filter accepts. Also deletes read-only files. Does nothing if the path doesn't
     * exist.<br>
     * Stops with an exception at the first file that can't get deleted, for example because another program still uses it. Everything that got deleted before that is gone.
     *
     * @param filter Decides what gets deleted out of a directory. The directory stays if anything is left in it.
     * @param progress Counts the size of the deleted files. The total size gets added automatically. Cancelling throws a {@link java.util.concurrent.CancellationException} and doesn't restore what
     *                 got deleted so far.
     */
    public static void delete(@NotNull Path path, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        FileTreeOperations.delete(path, filter, progress);
    }

    /**
     * Permanently deletes a file, or a directory with everything in it, like {@link #delete(Path)}, but only logs failures. Meant for cleaning up temporary files.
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
     * Permanently deletes everything in the directory. Creates the directory if it doesn't exist, so afterwards there always is an empty one. If the directory is a link, it empties the directory the
     * link leads to.
     *
     * <p>Stops with an exception at the first file that can't get deleted, for example because another program still uses it. When cleaning up while the game starts, catch the exception and only log
     * it, otherwise a single file can keep the game from starting.</p>
     */
    public static void clearDirectory(@NotNull Path directory) throws IOException {
        clearDirectory(directory, null, null);
    }

    /**
     * Permanently deletes everything in the directory that the filter accepts. Creates the directory if it doesn't exist. If the directory is a link, this deletes the content of the directory the
     * link leads to.<br>
     * Stops with an exception at the first file that can't get deleted. Everything that got deleted before that is gone.
     *
     * @param filter Decides what gets deleted. Directories stay if anything is left in them.
     * @param progress Counts the size of the deleted files. The total size gets added automatically. Cancelling throws a {@link java.util.concurrent.CancellationException} and doesn't restore what
     *                 got deleted so far.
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
     * Like {@link #getSize(Path)}, but can leave out files and get cancelled, because measuring big directories can take a while.
     *
     * @param filter Decides what counts in a directory.
     * @param cancellation Only gets used to cancel the operation, which throws a {@link java.util.concurrent.CancellationException}.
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
