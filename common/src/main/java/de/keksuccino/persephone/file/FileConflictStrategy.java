package de.keksuccino.persephone.file;

/**
 * What to do when a file should end up at a path that is taken already.
 * Directories that exist on both sides never count as conflict, they get merged.
 */
public enum FileConflictStrategy {

    /** Replaces the existing file. If that is a link, only the link gets replaced. Directories and links to directories never get replaced by a file, that always fails. */
    OVERWRITE,
    /** Keeps the existing file and leaves the source where it is. */
    SKIP,
    /** Keeps both files by giving the new one a free name, like {@code image_1.png}. */
    RENAME,
    /** Fails with a {@link java.nio.file.FileAlreadyExistsException}. */
    FAIL

}
