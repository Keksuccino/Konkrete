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
 * @param lastModified NULL if the file didn't exist.
 * @param size The size in bytes, or -1 if the file didn't exist.
 * @param fileKey Changes when a file gets replaced by another one, which notices replaced files even on file systems that store modification
 *                times only every few seconds. NULL if the file didn't exist or the file system has no file keys (Windows).
 */
public record FileSnapshot(@NotNull Path file, @Nullable FileTime lastModified, long size, @Nullable Object fileKey) {

    /**
     * Files that can't get read count as missing.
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

    public boolean exists() {
        return this.lastModified != null;
    }

    /**
     * @return If the file got changed, replaced, created or deleted since this snapshot.
     */
    public boolean hasChanged() {
        return !this.equals(of(this.file));
    }

}
