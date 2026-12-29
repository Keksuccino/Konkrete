package de.keksuccino.persephone.file;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Makes sure that paths never leave a certain directory, the root. Use it for paths that come from users, configs, downloads or other players. Without it, they could lead to every file on the drive,
 * for example with {@code ..} in them or through links.
 *
 * <pre>{@code
 * ConfinedPathResolver resolver = ConfinedPathResolver.create(directory);
 * ConfinedPathResolver.ResolvedPath file = resolver.resolve(resolver.rootPath()).resolveRelativeChild(name);
 * FileUtils.writeText(file.revalidate(), text);
 * }</pre>
 *
 * <p>Everything that leads out of the root throws a {@link SecurityException}. That's an unchecked exception, so don't forget to catch it.</p>
 *
 * <p><b>Call {@link ResolvedPath#revalidate()} right before every file operation</b>, because links can change at any time. Java can't check a path and use it in one single step, so a tiny gap
 * between both always stays.</p>
 *
 * <p>Other classes are a better choice in these cases:</p>
 * <ul>
 *     <li>{@link PathUtils#resolveInside(Path, String)} is shorter if there is only one path.</li>
 *     <li>{@link UserPathResolver} is for paths the way users type them, and for multiple directories. It also is the only one that can protect files inside of the directories, so always use it for
 *     the game directory. This class allows everything in the root.</li>
 * </ul>
 *
 * <p>Links inside of the root work as long as they lead to something in the root. The only exceptions are relocatable directories, see {@link #create(Path, Collection)}. The root itself can be a
 * link, but if it leads to another place later, all paths get rejected until there is a new resolver.</p>
 */
public final class ConfinedPathResolver {

    private static final Pattern WINDOWS_DRIVE_PATH = Pattern.compile("^[A-Za-z]:.*", Pattern.DOTALL);

    private final Path lexicalRoot;
    private final Path realRoot;
    private final List<Path> relocatedRealRoots;

    private ConfinedPathResolver(@NotNull Path root, @NotNull Collection<String> relocatableDirectories) throws IOException {
        this.lexicalRoot = root.toAbsolutePath().normalize();
        this.realRoot = projectRealPath(this.lexicalRoot);
        this.relocatedRealRoots = this.projectRelocatedRealRoots(relocatableDirectories);
    }

    /**
     * Creates a resolver that rejects everything outside of the root.
     *
     * @param root The directory that no path can leave. Doesn't have to exist.
     */
    @NotNull
    public static ConfinedPathResolver create(@NotNull Path root) throws IOException {
        return new ConfinedPathResolver(root, List.of());
    }

    /**
     * Creates a resolver for a root with directories in it that users may move to another place, for example to a bigger drive, and replace with a link. Without that, links that lead out of the root
     * always get rejected.
     *
     * <p>Only the places where these links lead to right now are allowed. If a link changes later, paths through it get rejected until there is a new resolver. Links inside of a moved directory can't
     * lead to any other place either.</p>
     *
     * @param relocatableDirectories Paths relative to the root. They don't have to exist or be links.
     * @throws IllegalArgumentException If one of the directories is outside of the root, or the root itself.
     */
    @NotNull
    public static ConfinedPathResolver create(@NotNull Path root, @NotNull Collection<String> relocatableDirectories) throws IOException {
        return new ConfinedPathResolver(root, relocatableDirectories);
    }

    /**
     * @return The absolute path of the root, without resolving links in it. Pass it to {@link #resolve(Path)} to get the root as {@link ResolvedPath}, which can resolve relative paths.
     */
    @NotNull
    public Path rootPath() {
        return this.lexicalRoot;
    }

    /**
     * @return The real path of the root, with all links resolved, as it was when this resolver got created.
     */
    @NotNull
    public Path realRootPath() {
        return this.realRoot;
    }

    /**
     * Checks if a path is inside of the root, or the root itself. It doesn't have to exist.
     *
     * @param path An absolute path, or one that is relative to the working directory (not to the root). For paths that are relative to the root, pass {@link #rootPath()} and call
     *             {@link ResolvedPath#resolveRelativeChild(String)} on the result.
     * @return The checked path. Links can change later, so call {@link ResolvedPath#revalidate()} right before using it.
     * @throws SecurityException If the path leads out of the root.
     * @throws IOException If the path can't get checked, for example because of a broken link.
     */
    @NotNull
    public ResolvedPath resolve(@NotNull Path path) throws IOException {
        ResolvedPath resolvedPath = this.resolveWithoutLinks(path);
        resolvedPath.revalidate();
        return resolvedPath;
    }

    /**
     * Only checks the way the path is written, so the caller has to call {@link ResolvedPath#revalidate()} or {@link ResolvedPath#realPath()} right after it.
     */
    @NotNull
    ResolvedPath resolveWithoutLinks(@NotNull Path path) {
        Path normalizedPath = path.toAbsolutePath().normalize();
        if (!normalizedPath.startsWith(this.lexicalRoot)) throw new SecurityException("Path escapes its allowed root: " + normalizedPath);
        return new ResolvedPath(normalizedPath);
    }

    @NotNull
    private List<Path> projectRelocatedRealRoots(@NotNull Collection<String> relocatableDirectories) {
        List<Path> relocatedRealRoots = new ArrayList<>();
        for (String relocatableDirectory : relocatableDirectories) {
            Path directory = this.lexicalRoot.resolve(relocatableDirectory).normalize();
            if (directory.equals(this.lexicalRoot) || !directory.startsWith(this.lexicalRoot)) {
                throw new IllegalArgumentException("Relocatable directory must be inside of its root: " + relocatableDirectory);
            }
            try {
                Path realDirectory = projectRealPath(directory);
                // Directories whose real target is still inside the real root are already covered by it
                if (!realDirectory.startsWith(this.realRoot)) relocatedRealRoots.add(realDirectory);
            } catch (IOException ignored) {
                // A directory that can't get resolved, such as a broken link, adds nothing. Paths through it fail their own validation.
            }
        }
        return List.copyOf(relocatedRealRoots);
    }

    private boolean isInsideRealBoundary(@NotNull Path projectedPath) {
        if (projectedPath.startsWith(this.realRoot)) return true;
        for (Path relocatedRealRoot : this.relocatedRealRoots) {
            if (projectedPath.startsWith(relocatedRealRoot)) return true;
        }
        return false;
    }

    /**
     * Like {@link Path#toRealPath(LinkOption...)}, but also works if the path doesn't exist yet.
     *
     * @return The path with all links resolved. The names at the end that don't exist yet stay the way they are.
     * @throws IOException If there is a broken link in the path.
     */
    @NotNull
    static Path projectRealPath(@NotNull Path path) throws IOException {
        // The path must not get normalized before resolving links, because "link/.." isn't the directory the link is in, but the parent directory of its target
        Path absolutePath = path.toAbsolutePath();
        Path existing = findExistingAncestor(absolutePath);
        Path projectedPath = existing.toRealPath();
        if (existing.getNameCount() < absolutePath.getNameCount()) projectedPath = projectedPath.resolve(absolutePath.subpath(existing.getNameCount(), absolutePath.getNameCount()));
        return projectedPath.normalize();
    }

    /**
     * @return The path itself if it exists, or its nearest ancestor that does. Broken links count as existing.
     */
    @NotNull
    static Path findExistingAncestor(@NotNull Path path) throws IOException {
        for (Path current = path.toAbsolutePath(); current != null; current = current.getParent()) {
            try {
                Files.readAttributes(current, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                return current;
            } catch (NoSuchFileException ignored) {}
        }
        throw new NoSuchFileException(path.toString(), null, "None of the parent directories exist");
    }

    /**
     * @param path A path with {@code /} as separator.
     * @return If the path starts with the letter of a Windows drive. Has the same result on every system.
     */
    static boolean hasWindowsDrive(@NotNull String path) {
        return WINDOWS_DRIVE_PATH.matcher(path).matches();
    }

    private static void validateSingleComponentName(@NotNull String fileName) {
        if (fileName.isEmpty() || fileName.equals(".") || fileName.equals("..") || (fileName.indexOf('/') >= 0) || (fileName.indexOf('\\') >= 0)) {
            throw new SecurityException("File name must contain exactly one path component: " + fileName);
        }
    }

    /**
     * A path that was inside of the root when it got checked. It doesn't have to exist. Links can change later, so always get the path for a file operation with {@link #revalidate()}.
     */
    public final class ResolvedPath {

        private final Path path;

        private ResolvedPath(@NotNull Path path) {
            this.path = path;
        }

        /**
         * @return The absolute path, without resolving links in it. Doesn't check anything, so use {@link #revalidate()} right before a file operation.
         */
        @NotNull
        public Path path() {
            return this.path;
        }

        public boolean isRoot() {
            return this.path.equals(ConfinedPathResolver.this.lexicalRoot);
        }

        /**
         * Makes sure that this isn't the root itself. Call it before operations that must not touch the root, like deleting.
         *
         * @return This path.
         * @throws SecurityException If this is the root.
         */
        @NotNull
        public ResolvedPath requireDescendant() {
            if (this.isRoot()) throw new SecurityException("The allowed root itself can't be used for this operation: " + this.path);
            return this;
        }

        /**
         * Resolves a path inside of this one, and checks it. It doesn't have to exist. {@code ..} is fine as long as the result is still inside of this path.
         *
         * @param relativePath The path relative to this one, with {@code /} or {@code \} as separator.
         * @throws SecurityException If the path is empty, absolute, this path itself, or leads out of this path or the root. Everything that starts like {@code C:} counts as absolute, on every system.
         * @throws java.nio.file.InvalidPathException If the system doesn't support a character in the path. That is no {@link SecurityException}, but also unchecked.
         */
        @NotNull
        public ResolvedPath resolveRelativeChild(@NotNull String relativePath) throws IOException {
            String portablePath = PathUtils.normalizeSeparators(relativePath);
            if (portablePath.isEmpty() || portablePath.startsWith("/") || hasWindowsDrive(portablePath)) {
                throw new SecurityException("Child path must be a non-empty relative path: " + relativePath);
            }
            Path child = this.path.resolve(portablePath).normalize();
            if (child.equals(this.path) || !child.startsWith(this.path)) throw new SecurityException("Child path escapes its parent path: " + relativePath);
            return ConfinedPathResolver.this.resolve(child);
        }

        /**
         * Resolves a file or directory that is directly in this one, and checks it. It doesn't have to exist.
         *
         * @param fileName A single name without any separators.
         * @throws SecurityException If the name is empty, {@code .} or {@code ..}, has a {@code /} or {@code \} in it, or belongs to a link that leads out of the root.
         * @throws java.nio.file.InvalidPathException If the system doesn't support a character in the name. That is no {@link SecurityException}, but also unchecked.
         */
        @NotNull
        public ResolvedPath resolveSingleComponentChild(@NotNull String fileName) throws IOException {
            validateSingleComponentName(fileName);
            return this.resolveRelativeChild(fileName);
        }

        /**
         * Resolves a file or directory next to this one, for example the new name for renaming it, and checks it. It doesn't have to exist.
         *
         * @param fileName A single name without any separators.
         * @throws SecurityException If this is the root, or if the name is empty, {@code .} or {@code ..}, has a {@code /} or {@code \} in it, or belongs to a link that leads out of the root.
         * @throws java.nio.file.InvalidPathException If the system doesn't support a character in the name. That is no {@link SecurityException}, but also unchecked.
         */
        @NotNull
        public ResolvedPath resolveSingleComponentSibling(@NotNull String fileName) throws IOException {
            validateSingleComponentName(fileName);
            return ConfinedPathResolver.this.resolve(this.requireDescendant().path.getParent()).resolveRelativeChild(fileName);
        }

        /**
         * Checks again if the path is inside of the root. Has to get called right before every file operation, because links can change at any time.
         *
         * @return The same path as {@link #path()}.
         * @throws SecurityException If the path leads out of the root by now, or if the root itself leads to another place than before.
         * @throws IOException If the path can't get checked, for example because of a broken link.
         */
        @NotNull
        public Path revalidate() throws IOException {
            this.realPath();
            return this.path;
        }

        /**
         * Checks the path like {@link #revalidate()}, and returns where it really leads to.
         *
         * @return The path with all links resolved. The names at the end that don't exist yet stay the way they are.
         */
        @NotNull
        public Path realPath() throws IOException {
            if (!projectRealPath(ConfinedPathResolver.this.lexicalRoot).equals(ConfinedPathResolver.this.realRoot)) {
                throw new SecurityException("The allowed root changed after resolving the path: " + ConfinedPathResolver.this.lexicalRoot);
            }
            Path projectedPath = projectRealPath(this.path);
            if (!ConfinedPathResolver.this.isInsideRealBoundary(projectedPath)) throw new SecurityException("Path escapes its allowed root through a symbolic link: " + this.path);
            return projectedPath;
        }

    }

}
