package de.keksuccino.persephone.file;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;

/**
 * Remembers the state of a file, to cheaply find out later if it changed, without reading its content.
 *
 * <pre>{@code
 * FileSnapshot snapshot = FileSnapshot.of(file);
 * String text = FileUtils.readText(file);
 * // Later
 * if (snapshot.hasChanged()) this.readAgain();
 * }</pre>
 *
 * <p><b>Always create the snapshot before reading the file.</b> If the file changes between reading it and creating the snapshot, nobody would ever
 * notice that change.</p>
 *
 * <p>Some file systems only store the modification time every 2 seconds. So if a file changes twice in that time and keeps its size, the second
 * change can stay unnoticed. If that matters, also read files again that got modified in the last 3 seconds.</p>
 *
 * <p>{@link DirectoryWatcher} tells about changes on its own, without asking for them.</p>
 *
 * @param lastModified NULL if the file didn't exist.
 * @param size The size in bytes, or -1 if the file didn't exist.
 * @param fileKey Changes when a file gets replaced by another one, which notices replaced files even on file systems that store modification times
 *                only every few seconds. NULL if the file didn't exist or the file system has no file keys (Windows).
 */
public record FileSnapshot(@NotNull Path file, @Nullable FileTime lastModified, long size, @Nullable Object fileKey) {

    /**
     * Remembers the current state of the file. Has to get called before reading the file, otherwise changes in between stay unnoticed. Files that
     * can't get read count as missing.
     */
    @NotNull
    public static FileSnapshot of(@NotNull Path file) {
        try {
            BasicFileAttributes attributes = Files.readAttributes(file, BasicFileAttributes.class);
            return new FileSnapshot(file, attributes.lastModifiedTime(), attributes.size(), attributes.fileKey());
        } catch (IOException ex) {
            return new FileSnapshot(file, null, -1L, null);
        }
    }

    /**
     * @return If the file existed when this snapshot got created.
     */
    public boolean exists() {
        return this.lastModified != null;
    }

    /**
     * Compares this snapshot with the current state of the file. Reads that from the drive every time, so don't call it in every frame.
     *
     * @return If the file got changed, replaced, created or deleted since this snapshot. Stays TRUE after that, so create a new snapshot when reading
     *         the file again.
     */
    public boolean hasChanged() {
        return !this.equals(of(this.file));
    }

}
