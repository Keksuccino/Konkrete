package de.keksuccino.persephone.file;

import java.io.IOException;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Shortcuts for the file tests that don't use the tested classes themselves.
 */
final class FileTestSupport {

    private FileTestSupport() {
    }

    static Path writeFile(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.writeString(file, content);
    }

    /**
     * @return The paths of everything in the directory, sorted and with {@code /} as separator. Directories end with a {@code /}.
     */
    static List<String> tree(Path directory) throws IOException {
        try (Stream<Path> paths = Files.walk(directory)) {
            return paths.filter(path -> !path.equals(directory)).map(path -> directory.relativize(path).toString().replace('\\', '/') + (Files.isDirectory(path) ? "/" : "")).sorted().toList();
        }
    }

    /**
     * Windows only lets some users create links, so tests that need them get skipped if that isn't possible.
     */
    static void createLinkOrSkip(Path link, Path target) {
        try {
            Files.createSymbolicLink(link, target);
        } catch (IOException | UnsupportedOperationException ex) {
            assumeTrue(false, "Symbolic links are not available: " + ex.getMessage());
        }
    }

    /**
     * Creates a ZIP file that works like a drive. It keeps names apart that only differ in case on every system, unlike most real drives of Windows and macOS. Java can't replace files in it with an
     * atomic move, so tests that overwrite files need a real drive.
     */
    static FileSystem createCaseSensitiveDrive(Path zipFile) throws IOException {
        return FileSystems.newFileSystem(zipFile, Map.of("create", "true"));
    }

    static void assumePosix(Path path) {
        assumeTrue(path.getFileSystem().supportedFileAttributeViews().contains("posix"), "The file system has no POSIX permissions");
    }

    static void assumeNotRoot() {
        assumeTrue(!"root".equals(System.getProperty("user.name")), "Read-only files are not protected from the root user");
    }

}
