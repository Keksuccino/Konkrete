package de.keksuccino.persephone.file;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Creates numbered backups next to files and directories: {@code config_old.txt}, {@code config_old_1.txt}, {@code config_old_2.txt} and so on. For example before
 * something changes or replaces a file of the user.
 *
 * <ul>
 *     <li>New backups always get a higher number than all existing ones, so the numbers show which backup is the newest.</li>
 *     <li>A backup is never incomplete, also if creating it fails or the game crashes.</li>
 *     <li>Only {@link #createBackup(Path, int)} deletes old backups. The other methods keep all of them.</li>
 * </ul>
 */
public final class FileBackups {

    private static final String BACKUP_MARKER = "_old";

    private FileBackups() {
    }

    /**
     * Copies a file, or a directory with everything in it, to a new backup next to it. The original stays where it is.
     *
     * <p>Never deletes older backups. So for everything that can happen often, like at every start of the game, use {@link #createBackup(Path, int)}, otherwise the
     * copies fill the drive.</p>
     *
     * <p>If the source is a link, the file or directory it leads to gets copied.</p>
     *
     * @return The path of the backup.
     * @throws java.nio.file.NoSuchFileException If the source doesn't exist.
     */
    @NotNull
    public static Path createBackup(@NotNull Path source) throws IOException {
        return createBackup(source, Integer.MAX_VALUE);
    }

    /**
     * Copies a file, or a directory with everything in it, to a new backup next to it. After that, it permanently deletes the oldest backups if there are too many.
     *
     * <p><b>Every file next to the source with the name of a backup counts, also if the user created it</b>, for example {@code config_old.txt} or
     * {@code config_old_3.txt} for {@code config.txt}. The ones with the lowest numbers get deleted first, starting with the one without a number. For a directory, only
     * directories count.</p>
     *
     * <p>Old backups never get deleted before the new one is complete. If one of them can't get deleted, that only gets logged.</p>
     *
     * @param maxBackups How many backups to keep, including the new one. Has to be at least 1.
     * @return The path of the new backup.
     * @throws java.nio.file.NoSuchFileException If the source doesn't exist.
     * @see #createBackup(Path)
     */
    @NotNull
    public static Path createBackup(@NotNull Path source, int maxBackups) throws IOException {
        if (maxBackups < 1) throw new IllegalArgumentException("Can't keep less than one backup: " + maxBackups);
        boolean directory = Files.isDirectory(source);
        TreeMap<Integer, Path> backups = findBackups(source, directory);
        // Copies to a temporary path first, so an incomplete backup never looks like a good one
        Path tempPath = FilePrimitives.createTempPath(source);
        Path backup;
        try {
            FileUtils.copy(source, tempPath);
            backup = settleAsBackup(tempPath, source, directory);
        } catch (Throwable ex) {
            FileUtils.deleteQuietly(tempPath);
            throw ex;
        }
        // Something else can have the name of a backup by accident, and only the type tells it apart
        backups.values().removeIf(path -> Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS) != directory);
        while (backups.size() >= maxBackups) {
            FilePrimitives.discardQuietly(backups.pollFirstEntry().getValue());
        }
        return backup;
    }

    /**
     * Renames the file or directory to a new backup, so its own path is free afterwards. For replacing something with a completely new version. If the original should
     * stay where it is, use {@link #createBackup(Path)}.
     *
     * <p>Never deletes older backups, so every call leaves one more behind. If the source is a link, only the link gets renamed, and what it leads to stays where it
     * is.</p>
     *
     * @return The path of the backup.
     * @throws java.nio.file.NoSuchFileException If the source doesn't exist.
     */
    @NotNull
    public static Path moveToBackup(@NotNull Path source) throws IOException {
        boolean directory = Files.isDirectory(source);
        try {
            return settleAsBackup(source, source, directory);
        } catch (AtomicMoveNotSupportedException ex) {
            // Some virtual file systems, like the ones of Docker, can't rename every directory
            return FileUtils.move(source, nextBackupPath(source, directory), FileConflictStrategy.FAIL, null, null);
        }
    }

    /**
     * @param content Gets renamed to the next backup of the source.
     */
    @NotNull
    private static Path settleAsBackup(@NotNull Path content, @NotNull Path source, boolean directory) throws IOException {
        while (true) {
            try {
                return Objects.requireNonNull(FilePrimitives.settle(content, nextBackupPath(source, directory), FileConflictStrategy.FAIL));
            } catch (FileAlreadyExistsException ignored) {
                // Another thread was faster, so this backup needs the next number
            }
        }
    }

    @NotNull
    private static Path nextBackupPath(@NotNull Path source, boolean directory) throws IOException {
        TreeMap<Integer, Path> backups = findBackups(source, directory);
        int number = backups.isEmpty() ? 0 : (backups.lastKey() + 1);
        while (true) {
            Path backup = source.resolveSibling(getBaseName(source, directory) + BACKUP_MARKER + ((number > 0) ? ("_" + number) : "") + getSuffix(source, directory));
            // On systems that ignore the case of names, a backup with a different case can be in the way without being a backup of this file
            if (!Files.exists(backup, LinkOption.NOFOLLOW_LINKS)) return backup;
            number++;
        }
    }

    /**
     * @return All existing backups with their numbers, oldest first.
     */
    @NotNull
    private static TreeMap<Integer, Path> findBackups(@NotNull Path source, boolean directory) throws IOException {
        // Not more than 9 digits, so the numbers always fit
        Pattern namePattern = Pattern.compile(Pattern.quote(getBaseName(source, directory) + BACKUP_MARKER) + "(?:_([1-9][0-9]{0,8}))?" + Pattern.quote(getSuffix(source, directory)));
        TreeMap<Integer, Path> backups = new TreeMap<>();
        for (Path sibling : FileFinder.listEntries(source.toAbsolutePath().getParent())) {
            Matcher matcher = namePattern.matcher(PathUtils.getFileName(sibling));
            if (matcher.matches()) backups.put((matcher.group(1) != null) ? Integer.parseInt(matcher.group(1)) : 0, sibling);
        }
        return backups;
    }

    @NotNull
    private static String getBaseName(@NotNull Path source, boolean directory) {
        return directory ? PathUtils.getFileName(source) : PathUtils.getNameWithoutExtension(source);
    }

    @NotNull
    private static String getSuffix(@NotNull Path source, boolean directory) {
        String extension = directory ? "" : PathUtils.getExtension(source);
        return extension.isEmpty() ? "" : ("." + extension);
    }

}
