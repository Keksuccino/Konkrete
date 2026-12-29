package de.keksuccino.persephone.media.subtitle.font;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Knows where Windows, macOS and Linux have their fonts, and finds the files there.
 */
final class SystemFontFolders {

    private static final Logger LOGGER = LogManager.getLogger();

    private static final List<String> EXTENSIONS = List.of(".ttf", ".otf", ".ttc", ".otc");
    /** Limits for strange folders, for example with a link to a complete drive in them. They count for every folder. */
    private static final int MAX_DEPTH = 10;
    private static final int MAX_VISITED = 100_000;

    private SystemFontFolders() {
    }

    /**
     * The folders of this computer. Not all of them have to exist.
     */
    @NotNull
    static List<Path> find() {
        return find(System.getProperty("os.name", ""), System.getProperty("user.home", ""), System.getenv());
    }

    @NotNull
    static List<Path> find(@NotNull String system, @NotNull String home, @NotNull Map<String, String> environment) {
        List<Path> folders = new ArrayList<>();
        String name = system.toLowerCase(Locale.ROOT);
        if (name.contains("windows")) {
            add(folders, environment.getOrDefault("SystemRoot", environment.getOrDefault("WINDIR", "C:\\Windows")), "Fonts");
            // Fonts that a user installed without being an administrator
            add(folders, environment.getOrDefault("LOCALAPPDATA", home + "\\AppData\\Local"), "Microsoft", "Windows", "Fonts");
        } else if (name.contains("mac")) {
            add(folders, "/System/Library/Fonts");
            add(folders, "/Library/Fonts");
            add(folders, home, "Library", "Fonts");
            addDownloadedFonts(folders);
        } else {
            for (String folder : environment.getOrDefault("XDG_DATA_DIRS", "").split(":")) add(folders, folder, "fonts");
            add(folders, "/usr/share/fonts");
            add(folders, "/usr/local/share/fonts");
            // Programs in a Snap have a folder of their own in the variable, but they can see the normal one too
            add(folders, environment.get("XDG_DATA_HOME"), "fonts");
            add(folders, home, ".local", "share", "fonts");
            add(folders, home, ".fonts");
            // Programs in a Flatpak or Snap see the fonts of the system somewhere else
            add(folders, "/run/host/fonts");
            add(folders, "/run/host/local-fonts");
            add(folders, "/run/host/user-fonts");
            add(folders, "/var/lib/snapd/hostfs/usr/share/fonts");
            // NixOS
            add(folders, "/run/current-system/sw/share/X11/fonts");
            // Android, which calls itself Linux
            add(folders, "/system/fonts");
        }
        return folders;
    }

    /**
     * Fonts that macOS downloads when something needs them. The number at the end of the folder is different in every version of macOS.
     */
    private static void addDownloadedFonts(@NotNull List<Path> folders) {
        try (DirectoryStream<Path> assets = Files.newDirectoryStream(Path.of("/System/Library/AssetsV2"), "com_apple_MobileAsset_Font*")) {
            for (Path folder : assets) folders.add(folder);
        } catch (IOException | DirectoryIteratorException ex) {
            // Not every version has them
        }
    }

    /**
     * All font files in some folders and everything below them, always in the same order.
     */
    @NotNull
    static List<Path> findFiles(@NotNull List<Path> folders) {
        List<Path> files = new ArrayList<>();
        for (Path folder : folders) collectFiles(folder, files);
        return files;
    }

    private static void collectFiles(@NotNull Path folder, @NotNull List<Path> target) {
        List<Path> files = new ArrayList<>();
        try {
            Files.walkFileTree(folder, EnumSet.of(FileVisitOption.FOLLOW_LINKS), MAX_DEPTH, new SimpleFileVisitor<>() {

                private int visited;

                @Override
                @NotNull
                public FileVisitResult visitFile(@NotNull Path file, @NotNull BasicFileAttributes attributes) {
                    String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
                    if (attributes.isRegularFile() && EXTENSIONS.stream().anyMatch(name::endsWith)) files.add(file);
                    return (++this.visited < MAX_VISITED) ? FileVisitResult.CONTINUE : FileVisitResult.TERMINATE;
                }

                @Override
                @NotNull
                public FileVisitResult visitFileFailed(@NotNull Path file, @NotNull IOException ex) {
                    // Missing folders, files without permission, and links that lead back to where they are
                    return FileVisitResult.CONTINUE;
                }

                @Override
                @NotNull
                public FileVisitResult postVisitDirectory(@NotNull Path directory, @Nullable IOException ex) {
                    return FileVisitResult.CONTINUE;
                }

            });
        } catch (IOException | SecurityException ex) {
            LOGGER.warn("[PERSEPHONE] Failed to look for fonts in {}: {}", folder, ex.toString());
        }
        // The order in a folder is random on some systems, but the result should always be the same
        Collections.sort(files);
        target.addAll(files);
    }

    private static void add(@NotNull List<Path> folders, @Nullable String first, @NotNull String @NotNull ... more) {
        if (first == null || first.isBlank()) return;
        try {
            Path folder = Path.of(first, more);
            if (!folders.contains(folder)) folders.add(folder);
        } catch (InvalidPathException ex) {
            // Broken environment variables only mean that the folder doesn't exist
        }
    }

}
