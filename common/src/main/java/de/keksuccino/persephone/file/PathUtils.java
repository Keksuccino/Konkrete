package de.keksuccino.persephone.file;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.regex.Pattern;

/**
 * Works with file names and paths. Extensions never include the leading dot in results, but all methods accept them with or without it.
 * Names that only consist of an extension, like {@code .gitignore}, count as names without extension.
 */
public final class PathUtils {

    /** Linux allows 255 bytes per name, Windows and macOS 255 characters. A UTF-8 name never has more characters than bytes, so the limit of Linux covers all. */
    private static final int MAX_FILE_NAME_BYTES = 255;
    /** Includes broken surrogates, which are left when text gets cut in the middle of an emoji. No system can save them. */
    private static final Pattern FORBIDDEN_NAME_CHARACTERS = Pattern.compile("[<>:\"/\\\\|?*\\x00-\\x1F\\x7F\\p{Cs}]");
    /** Windows reserves these names for devices, with any extension and in any case. */
    private static final Pattern RESERVED_WINDOWS_NAME = Pattern.compile("(?i)(?:CON|PRN|AUX|NUL|CONIN\\$|CONOUT\\$|CLOCK\\$|(?:COM|LPT)[0-9\\u00B9\\u00B2\\u00B3]) *(?:\\..*)?");

    private PathUtils() {
    }

    /**
     * @return The extension without the dot and the way it is written, like {@code png}, or an empty string if there is none. Only the last part counts, so {@code a.tar.gz} has {@code gz}. Use
     *         {@link #hasExtension(Path, String...)} to compare extensions, because it ignores upper and lower case.
     */
    @NotNull
    public static String getExtension(@NotNull Path file) {
        return getExtension(getFileName(file), 0);
    }

    /**
     * @param fileName A file name or a path with any separators.
     * @return The extension without the dot and the way it is written, like {@code png}, or an empty string if there is none. Only the last part counts, so {@code a.tar.gz} has {@code gz}. Use
     *         {@link #hasExtension(String, String...)} to compare extensions, because it ignores upper and lower case.
     */
    @NotNull
    public static String getExtension(@NotNull String fileName) {
        return getExtension(fileName, findNameStart(fileName));
    }

    @NotNull
    private static String getExtension(@NotNull String fileName, int nameStart) {
        int dot = findExtensionDot(fileName, nameStart);
        return (dot >= 0) ? fileName.substring(dot + 1) : "";
    }

    /**
     * @return Only the name of the file, without its extension and without parent directories. Names like {@code .gitignore} stay complete.
     */
    @NotNull
    public static String getNameWithoutExtension(@NotNull Path file) {
        return getNameWithoutExtension(getFileName(file), 0);
    }

    /**
     * @param fileName A file name or a path with any separators.
     * @return Only the name of the file, without its extension and without parent directories. Names like {@code .gitignore} stay complete.
     */
    @NotNull
    public static String getNameWithoutExtension(@NotNull String fileName) {
        return getNameWithoutExtension(fileName, findNameStart(fileName));
    }

    @NotNull
    private static String getNameWithoutExtension(@NotNull String fileName, int nameStart) {
        int dot = findExtensionDot(fileName, nameStart);
        return fileName.substring(nameStart, (dot >= 0) ? dot : fileName.length());
    }

    /**
     * @param extensions The extensions to check for, with or without the dot. Upper and lower case don't matter. Can have multiple parts, like {@code tar.gz}.
     * @return If the name of the file has one of the extensions. FALSE if no extensions are given.
     */
    public static boolean hasExtension(@NotNull Path file, @NotNull String... extensions) {
        return hasExtension(getFileName(file), 0, extensions);
    }

    /**
     * @param fileName A file name or a path with any separators.
     * @param extensions The extensions to check for, with or without the dot. Upper and lower case don't matter. Can have multiple parts, like {@code tar.gz}.
     * @return If the name has one of the extensions. FALSE if no extensions are given.
     */
    public static boolean hasExtension(@NotNull String fileName, @NotNull String... extensions) {
        return hasExtension(fileName, findNameStart(fileName), extensions);
    }

    private static boolean hasExtension(@NotNull String fileName, int nameStart, @NotNull String... extensions) {
        int nameLength = fileName.length() - nameStart;
        for (String extension : extensions) {
            String suffix = toSuffix(extension);
            if (!suffix.isEmpty() && (nameLength > suffix.length()) && fileName.regionMatches(true, fileName.length() - suffix.length(), suffix, 0, suffix.length())) return true;
        }
        return false;
    }

    /**
     * Only changes the path and never renames the file on the drive. If the name has no extension, it gets the new one.
     *
     * @param extension The new extension. An empty string only removes the old one.
     */
    @NotNull
    public static Path replaceExtension(@NotNull Path file, @NotNull String extension) {
        return file.resolveSibling(replaceExtension(getFileName(file), 0, extension));
    }

    /**
     * Replaces the extension of a file name or path. If the name has no extension, it gets the new one.
     *
     * @param extension The new extension. An empty string only removes the old one.
     */
    @NotNull
    public static String replaceExtension(@NotNull String fileName, @NotNull String extension) {
        return replaceExtension(fileName, findNameStart(fileName), extension);
    }

    @NotNull
    private static String replaceExtension(@NotNull String fileName, int nameStart, @NotNull String extension) {
        int dot = findExtensionDot(fileName, nameStart);
        return ((dot >= 0) ? fileName.substring(0, dot) : fileName) + toSuffix(extension);
    }

    /**
     * Adds the extension to the name if it doesn't have it yet. Other extensions stay, so {@code notes.txt} becomes {@code notes.txt.json}. Only changes the path and never renames the file on the
     * drive, and a file with the new name can exist already.
     */
    @NotNull
    public static Path ensureExtension(@NotNull Path file, @NotNull String extension) {
        return hasExtension(file, extension) ? file : file.resolveSibling(getFileName(file) + toSuffix(extension));
    }

    /**
     * Adds the extension if the name doesn't have it yet. Other extensions stay, so {@code notes.txt} becomes {@code notes.txt.json}.
     */
    @NotNull
    public static String ensureExtension(@NotNull String fileName, @NotNull String extension) {
        return hasExtension(fileName, extension) ? fileName : (fileName + toSuffix(extension));
    }

    /**
     * Turns any text into a file name that works on Windows, macOS and Linux. Replaces forbidden characters (which includes path separators), removes dots and spaces at the end, changes names that
     * Windows reserves for devices, and shortens names that are too long.
     *
     * <p>Only for a single name, not for a path. The result never leads out of a directory, but it can still be a problem if the text comes from users, downloads or other players:</p>
     * <ul>
     *     <li>It can be the name of a program, like {@code run.bat}. {@link FileTypeRules#isProgramName(String)} finds those.</li>
     *     <li>Different texts can have the same result, so there can be a file with that name already. {@link FileConflictStrategy} decides what happens to it.</li>
     * </ul>
     *
     * @return The cleaned name, which is never empty. Valid names stay unchanged.
     */
    @NotNull
    public static String sanitizeFileName(@NotNull String fileName) {
        String name = stripTrailingDotsAndSpaces(FORBIDDEN_NAME_CHARACTERS.matcher(fileName).replaceAll("_"));
        if (name.isEmpty()) return "_";
        if (RESERVED_WINDOWS_NAME.matcher(name).matches()) name = "_" + name;
        int dot = findExtensionDot(name, 0);
        String extension = (dot >= 0) ? name.substring(dot) : "";
        // Something this long is no real extension, just a name with a dot in it
        if (countBytes(extension) > (MAX_FILE_NAME_BYTES / 2)) extension = "";
        return stripTrailingDotsAndSpaces(joinWithinLimit(name.substring(0, name.length() - extension.length()), extension));
    }

    /**
     * @return If a file can have this name on Windows, macOS and Linux.
     */
    public static boolean isValidFileName(@NotNull String fileName) {
        return sanitizeFileName(fileName).equals(fileName);
    }

    /**
     * Replaces all backslashes with {@code /}. For paths as text, for example ones that users write or that are in a config. Use {@link #toPortableString(Path)} for a real {@link Path}, because on
     * macOS and Linux, names can have backslashes in them.
     */
    @NotNull
    public static String normalizeSeparators(@NotNull String path) {
        return path.replace('\\', '/');
    }

    /**
     * @return The path with {@code /} as separator on every system.
     */
    @NotNull
    public static String toPortableString(@NotNull Path path) {
        // Only replaces the real separator of the system, because names on macOS and Linux can contain backslashes
        return path.toString().replace(path.getFileSystem().getSeparator(), "/");
    }

    /**
     * Makes a path relative to a directory, for example to show or save a shorter path. Neither of them has to exist.
     *
     * <p>Only compares the names, so links that lead out of the directory still count as inside. Never use this to check if a path is allowed, that's what {@link #isInside(Path, Path)} and
     * {@link #resolveInside(Path, String)} are for.</p>
     *
     * @return The relative path with {@code /} as separator, an empty string for the directory itself, or NULL if the path is outside the directory.
     */
    @Nullable
    public static String getRelativePath(@NotNull Path directory, @NotNull Path path) {
        Path normalizedDirectory = directory.toAbsolutePath().normalize();
        Path normalizedPath = path.toAbsolutePath().normalize();
        return normalizedPath.startsWith(normalizedDirectory) ? toPortableString(normalizedDirectory.relativize(normalizedPath)) : null;
    }

    /**
     * Checks if a path is inside of a directory. Looks at where both really lead to, with all links resolved. The path doesn't have to exist.<br>
     * Use {@link #resolveInside(Path, String)} for relative paths that come from users, configs or downloads.
     *
     * @return If the path is the directory itself or somewhere inside it. FALSE if that can't get checked, for example because of broken links.
     */
    public static boolean isInside(@NotNull Path directory, @NotNull Path path) {
        try {
            return ConfinedPathResolver.projectRealPath(path).startsWith(ConfinedPathResolver.projectRealPath(directory));
        } catch (IOException ex) {
            return false;
        }
    }

    /**
     * Resolves a relative path that comes from an untrusted source, like a user, a config or a download, and makes sure that it stays inside of a directory. The path doesn't have to exist.
     *
     * <p>Everything inside of the directory is allowed, so never use this for the game directory, because mods and other files that get started are in it. A {@link UserPathResolver} with a
     * {@link PathProtection} can protect those, and it also understands complete paths, like users type them.</p>
     *
     * <p>Use a {@link ConfinedPathResolver} directly to resolve multiple paths, or to check a path again right before using it.</p>
     *
     * @throws SecurityException If the path is empty or absolute, is the directory itself, or leads out of it, through {@code ..} or through links. It's an unchecked exception, so don't forget to
     *                           catch it.
     * @throws java.nio.file.InvalidPathException If the system doesn't support a character in the path. Also unchecked.
     */
    @NotNull
    public static Path resolveInside(@NotNull Path directory, @NotNull String relativePath) throws IOException {
        ConfinedPathResolver resolver = ConfinedPathResolver.create(directory);
        return resolver.resolve(resolver.rootPath()).resolveRelativeChild(relativePath).path();
    }

    @NotNull
    static String getFileName(@NotNull Path path) {
        Path name = path.getFileName();
        return (name != null) ? name.toString() : "";
    }

    @NotNull
    static String stripTrailingDotsAndSpaces(@NotNull String name) {
        int end = name.length();
        while ((end > 0) && ((name.charAt(end - 1) == '.') || (name.charAt(end - 1) == ' '))) {
            end--;
        }
        return name.substring(0, end);
    }

    @NotNull
    private static String toSuffix(@NotNull String extension) {
        return (extension.isEmpty() || extension.startsWith(".")) ? extension : ("." + extension);
    }

    /**
     * Only for text. The name of a {@link Path} never has separators in it, but on macOS and Linux it can have backslashes, which are normal characters there.
     */
    private static int findNameStart(@NotNull String fileName) {
        return Math.max(fileName.lastIndexOf('/'), fileName.lastIndexOf('\\')) + 1;
    }

    private static int findExtensionDot(@NotNull String fileName, int nameStart) {
        int dot = fileName.lastIndexOf('.');
        return (dot > nameStart) ? dot : -1;
    }

    /**
     * Shortens the first part of a file name if the complete name would be too long for the file system.
     */
    @NotNull
    static String joinWithinLimit(@NotNull String name, @NotNull String suffix) {
        if (countBytes(name + suffix) <= MAX_FILE_NAME_BYTES) return name + suffix;
        int end = 0;
        int availableBytes = MAX_FILE_NAME_BYTES - countBytes(suffix);
        while (end < name.length()) {
            int codePoint = name.codePointAt(end);
            availableBytes -= countBytes(Character.toString(codePoint));
            if (availableBytes < 0) break;
            end += Character.charCount(codePoint);
        }
        return name.substring(0, end) + suffix;
    }

    private static int countBytes(@NotNull String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

}
