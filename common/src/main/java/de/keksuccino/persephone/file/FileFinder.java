package de.keksuccino.persephone.file;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/**
 * Lists, searches and sorts files.<br>
 * All lists are mutable and sorted by {@link #NATURAL_ORDER}. A missing directory gives an empty list, and subdirectories that can't get read
 * are skipped. Searches include linked files, but never go into linked subdirectories, so they can't end up in endless loops.
 */
public final class FileFinder {

    /**
     * Sorts text the way people expect it: numbers by their value ({@code file2} before {@code file10}) and letters without looking at their case.
     */
    public static final Comparator<String> NATURAL_ORDER = FileFinder::compareNaturally;

    private FileFinder() {
    }

    /**
     * @return All files and directories that are directly in the directory.
     */
    @NotNull
    public static List<Path> listEntries(@NotNull Path directory) throws IOException {
        return collect(directory, 1, (path, attributes) -> true);
    }

    /**
     * @param extensions The extensions to look for, see {@link PathUtils#hasExtension(String, String...)}. Lists all files if there are none.
     * @return The files that are directly in the directory.
     */
    @NotNull
    public static List<Path> listFiles(@NotNull Path directory, @NotNull String... extensions) throws IOException {
        return findFiles(directory, 1, extensionFilter(extensions));
    }

    /**
     * @return The directories that are directly in the directory.
     */
    @NotNull
    public static List<Path> listDirectories(@NotNull Path directory) throws IOException {
        return collect(directory, 1, (path, attributes) -> attributes.isDirectory() || (!attributes.isRegularFile() && Files.isDirectory(path)));
    }

    /**
     * @param includeExtensions If the names of files should keep their extension. Names of directories always stay complete.
     * @return The names of all files and directories that are directly in the directory.
     */
    @NotNull
    public static List<String> listNames(@NotNull Path directory, boolean includeExtensions) throws IOException {
        List<String> names = new ArrayList<>();
        for (Path entry : listEntries(directory)) {
            names.add((includeExtensions || Files.isDirectory(entry)) ? PathUtils.getFileName(entry) : PathUtils.getNameWithoutExtension(entry));
        }
        return names;
    }

    /**
     * @param extensions The extensions to look for, see {@link PathUtils#hasExtension(String, String...)}. Finds all files if there are none.
     * @return The files in the directory and all its subdirectories.
     */
    @NotNull
    public static List<Path> findFiles(@NotNull Path directory, @NotNull String... extensions) throws IOException {
        return findFiles(directory, Integer.MAX_VALUE, extensionFilter(extensions));
    }

    /**
     * @return The files in the directory and all its subdirectories that match the filter.
     */
    @NotNull
    public static List<Path> findFiles(@NotNull Path directory, @NotNull Predicate<Path> filter) throws IOException {
        return findFiles(directory, Integer.MAX_VALUE, filter);
    }

    /**
     * @param maxDepth How deep to search. 1 only searches in the directory itself, 2 also in its direct subdirectories, and so on.
     */
    @NotNull
    public static List<Path> findFiles(@NotNull Path directory, int maxDepth, @NotNull Predicate<Path> filter) throws IOException {
        return collect(directory, maxDepth, (path, attributes) -> isFile(path, attributes) && filter.test(path));
    }

    /**
     * Searches the directory and all its subdirectories for a file, and stops at the first match.
     *
     * @param fileName The full name of the file, in any case.
     */
    @Nullable
    public static Path findFile(@NotNull Path directory, @NotNull String fileName) throws IOException {
        List<Path> matches = new ArrayList<>(1);
        walk(directory, Integer.MAX_VALUE, (path, attributes) -> {
            if (!PathUtils.getFileName(path).equalsIgnoreCase(fileName) || !isFile(path, attributes)) return true;
            matches.add(path);
            return false;
        });
        return matches.isEmpty() ? null : matches.getFirst();
    }

    /**
     * Sorts by the names of the files, not by their full paths, see {@link #NATURAL_ORDER}.
     */
    public static void sortByName(@NotNull List<Path> paths) {
        paths.sort(Comparator.comparing(PathUtils::getFileName, NATURAL_ORDER));
    }

    public static void sortByLastModified(@NotNull List<Path> paths, boolean newestFirst) {
        sortByAttribute(paths, attributes -> attributes.lastModifiedTime().toMillis(), newestFirst);
    }

    public static void sortBySize(@NotNull List<Path> paths, boolean largestFirst) {
        sortByAttribute(paths, BasicFileAttributes::size, largestFirst);
    }

    /**
     * Reads the attribute of every file only once and before sorting. Reading it in a comparator would be slow, and it makes the sorting fail with an
     * exception when a file changes while it runs. Files that can't get read count as 0.
     */
    private static void sortByAttribute(@NotNull List<Path> paths, @NotNull ToLongFunction<BasicFileAttributes> attribute, boolean descending) {
        List<SortEntry> entries = new ArrayList<>(paths.size());
        for (Path path : paths) {
            long value = 0L;
            try {
                value = attribute.applyAsLong(Files.readAttributes(path, BasicFileAttributes.class));
            } catch (IOException ignored) {}
            entries.add(new SortEntry(path, value));
        }
        Comparator<SortEntry> comparator = Comparator.comparingLong(SortEntry::value);
        entries.sort(descending ? comparator.reversed() : comparator);
        for (int i = 0; i < entries.size(); i++) {
            paths.set(i, entries.get(i).path());
        }
    }

    @NotNull
    private static Predicate<Path> extensionFilter(@NotNull String... extensions) {
        return (extensions.length == 0) ? path -> true : path -> PathUtils.hasExtension(path, extensions);
    }

    private static boolean isFile(@NotNull Path path, @NotNull BasicFileAttributes attributes) {
        return FilePrimitives.isRealFile(path, attributes) || (attributes.isSymbolicLink() && FilePrimitives.isFile(path));
    }

    @NotNull
    private static List<Path> collect(@NotNull Path directory, int maxDepth, @NotNull BiPredicate<Path, BasicFileAttributes> filter) throws IOException {
        List<Path> paths = new ArrayList<>();
        walk(directory, maxDepth, (path, attributes) -> {
            if (filter.test(path, attributes)) paths.add(path);
            return true;
        });
        paths.sort(Comparator.comparing(Path::toString, NATURAL_ORDER));
        return paths;
    }

    /**
     * Calls the visitor for everything inside the directory, until it returns FALSE.
     */
    private static void walk(@NotNull Path directory, int maxDepth, @NotNull BiPredicate<Path, BasicFileAttributes> visitor) throws IOException {
        if (!Files.isDirectory(directory)) return;
        Path root = FilePrimitives.resolveLink(directory);
        // If the directory is a link, the walk uses its real path, but callers should still get paths inside the directory they asked for
        boolean linked = !root.equals(directory);
        Files.walkFileTree(root, Set.of(), maxDepth, new SimpleFileVisitor<>() {

            @Override
            public @NotNull FileVisitResult preVisitDirectory(@NotNull Path dir, @NotNull BasicFileAttributes attributes) {
                if (dir.equals(root)) return FileVisitResult.CONTINUE;
                if (!this.visit(dir, attributes)) return FileVisitResult.TERMINATE;
                return FilePrimitives.isJunction(dir, attributes) ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
            }

            @Override
            public @NotNull FileVisitResult visitFile(@NotNull Path file, @NotNull BasicFileAttributes attributes) {
                return this.visit(file, attributes) ? FileVisitResult.CONTINUE : FileVisitResult.TERMINATE;
            }

            @Override
            public @NotNull FileVisitResult visitFileFailed(@NotNull Path file, @NotNull IOException ex) throws IOException {
                if (file.equals(root)) throw ex;
                return FileVisitResult.CONTINUE;
            }

            @Override
            public @NotNull FileVisitResult postVisitDirectory(@NotNull Path dir, @Nullable IOException ex) throws IOException {
                if ((ex != null) && dir.equals(root)) throw ex;
                return FileVisitResult.CONTINUE;
            }

            private boolean visit(@NotNull Path path, @NotNull BasicFileAttributes attributes) {
                return visitor.test(linked ? directory.resolve(root.relativize(path)) : path, attributes);
            }

        });
    }

    private static int compareNaturally(@NotNull String first, @NotNull String second) {
        int firstIndex = 0;
        int secondIndex = 0;
        while ((firstIndex < first.length()) && (secondIndex < second.length())) {
            char firstChar = first.charAt(firstIndex);
            char secondChar = second.charAt(secondIndex);
            if (isDigit(firstChar) && isDigit(secondChar)) {
                // Without leading zeros, the longer number is the bigger one, and numbers of the same length compare like text
                int firstStart = skipZeros(first, firstIndex);
                int secondStart = skipZeros(second, secondIndex);
                firstIndex = skipDigits(first, firstStart);
                secondIndex = skipDigits(second, secondStart);
                int result = Integer.compare(firstIndex - firstStart, secondIndex - secondStart);
                for (int i = 0; (result == 0) && (i < (firstIndex - firstStart)); i++) {
                    result = Character.compare(first.charAt(firstStart + i), second.charAt(secondStart + i));
                }
                if (result != 0) return result;
            } else {
                int result = Character.compare(foldCase(firstChar), foldCase(secondChar));
                if (result != 0) return result;
                firstIndex++;
                secondIndex++;
            }
        }
        int result = Integer.compare(first.length() - firstIndex, second.length() - secondIndex);
        // Different names must never count as equal, so names that only differ in case or leading zeros still need an order
        return (result != 0) ? result : first.compareTo(second);
    }

    private static boolean isDigit(char c) {
        return (c >= '0') && (c <= '9');
    }

    private static char foldCase(char c) {
        return Character.toLowerCase(Character.toUpperCase(c));
    }

    private static int skipZeros(@NotNull String text, int index) {
        while ((index < text.length()) && (text.charAt(index) == '0')) index++;
        return index;
    }

    private static int skipDigits(@NotNull String text, int index) {
        while ((index < text.length()) && isDigit(text.charAt(index))) index++;
        return index;
    }

    private record SortEntry(@NotNull Path path, long value) {
    }

}
