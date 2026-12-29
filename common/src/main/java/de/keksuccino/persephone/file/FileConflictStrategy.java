package de.keksuccino.persephone.file;

/**
 * What to do when a file should end up at a path that is taken already, for example while copying, moving or unpacking.
 *
 * <p>A directory at the path of another directory is no conflict. They get merged, and the strategy counts for every single file in them.</p>
 */
public enum FileConflictStrategy {

    /**
     * Permanently replaces the existing file, also if it is read-only. If that is a link, only the link gets replaced. Directories and links to directories never get replaced
     * by a file, that always fails. But when copying or moving, a directory can replace a file.
     */
    OVERWRITE,
    /**
     * Keeps the existing file. The new one doesn't get copied, moved or unpacked, so when moving, it stays where it is.
     */
    SKIP,
    /**
     * Keeps both files by giving the new one a free name, like {@code image_1.png}. Directories that exist already still get merged, so only single files in them get new
     * names.
     */
    RENAME,
    /**
     * Fails with a {@link java.nio.file.FileAlreadyExistsException}. When copying or moving a directory into an existing one, that happens at the first conflict, and
     * everything that got copied or moved until then stays in the target. {@link ZipUtils} looks for conflicts before it unpacks the first file.
     */
    FAIL

}
