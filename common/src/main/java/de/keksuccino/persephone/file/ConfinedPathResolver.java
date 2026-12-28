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
 * Resolves paths that must never leave a root directory, for example paths that come from users, configs or downloads.
 *
 * <p>The lexical root and its real path (with all links resolved) are captured together. Paths are checked both lexically and
 * through their final entry or nearest existing ancestor, so files that don't exist yet work too, without allowing a symbolic link
 * to redirect them outside the root. The root itself can be a symbolic link, but changing its target later invalidates every resolved path.</p>
 *
 * <p>Relocatable directories are directories inside the root that users may move elsewhere and replace with a symbolic link or
 * junction. The real target each one has when the resolver gets created counts as part of the root, so paths may reach it through that
 * link, while links inside the target that lead anywhere else are still rejected. If the link gets another target later, paths through
 * it stay rejected until a new resolver is created.</p>
 *
 * <p>See {@link UserPathResolver} for paths the way users write them, for multiple root directories, and for protecting some of the files in them.</p>
 *
 * <p>Call {@link ResolvedPath#revalidate()} right before every file operation, because links can change at any time. Java has no
 * portable way to make this check and the file operation after it atomic.</p>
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

    @NotNull
    public static ConfinedPathResolver create(@NotNull Path root) throws IOException {
        return new ConfinedPathResolver(root, List.of());
    }

    /**
     * Creates a resolver that also allows the current real targets of the given relocatable directories.
     *
     * @param relocatableDirectories Directories inside the root, as paths relative to it.
     */
    @NotNull
    public static ConfinedPathResolver create(@NotNull Path root, @NotNull Collection<String> relocatableDirectories) throws IOException {
        return new ConfinedPathResolver(root, relocatableDirectories);
    }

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
     * @param path An absolute path, or one that is relative to the working directory (not to the root). See {@link ResolvedPath#resolveRelativeChild(String)} for paths relative to the root.
     * @throws SecurityException If the path leads out of the root.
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
     * @return The real path of the final entry of the path, or of its nearest existing ancestor followed by the names that don't exist yet.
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

    public final class ResolvedPath {

        private final Path path;

        private ResolvedPath(@NotNull Path path) {
            this.path = path;
        }

        @NotNull
        public Path path() {
            return this.path;
        }

        public boolean isRoot() {
            return this.path.equals(ConfinedPathResolver.this.lexicalRoot);
        }

        /**
         * @throws SecurityException If this is the root itself, for operations that must not touch the root, like deleting.
         */
        @NotNull
        public ResolvedPath requireDescendant() {
            if (this.isRoot()) throw new SecurityException("The allowed root itself can't be used for this operation: " + this.path);
            return this;
        }

        /**
         * @param relativePath The path relative to this one, with {@code /} or {@code \} as separator.
         * @throws SecurityException If the path is empty, absolute, or leads out of this path or the root.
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
         * Like {@link #resolveRelativeChild(String)}, but only for direct children.
         */
        @NotNull
        public ResolvedPath resolveSingleComponentChild(@NotNull String fileName) throws IOException {
            validateSingleComponentName(fileName);
            return this.resolveRelativeChild(fileName);
        }

        /**
         * Resolves a file or directory next to this one.
         */
        @NotNull
        public ResolvedPath resolveSingleComponentSibling(@NotNull String fileName) throws IOException {
            validateSingleComponentName(fileName);
            return ConfinedPathResolver.this.resolve(this.requireDescendant().path.getParent()).resolveRelativeChild(fileName);
        }

        /**
         * Checks the path again. Has to get called right before every file operation.
         *
         * @throws SecurityException If the path leads out of the root by now.
         */
        @NotNull
        public Path revalidate() throws IOException {
            this.realPath();
            return this.path;
        }

        /**
         * Checks the path like {@link #revalidate()} and returns where it really points to: the real path of its final entry,
         * or of its nearest existing ancestor followed by the names that don't exist yet.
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
