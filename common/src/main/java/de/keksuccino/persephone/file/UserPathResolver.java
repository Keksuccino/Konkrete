package de.keksuccino.persephone.file;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Resolves paths that users, scripts and modpacks write, and makes sure that they never leave the allowed directories.
 *
 * <pre>{@code
 * UserPathResolver resolver = UserPathResolver.forGameDirectory().addMinecraftDirectory().protection(PathProtection.MINECRAFT).build();
 * Path file = resolver.resolve(input).requireDescendant().requireCreateAccess().path();
 * }</pre>
 *
 * <p>These all lead to the same file in the default directory:</p>
 * <ul>
 *     <li>{@code config/mymod/image.png}</li>
 *     <li>{@code /config/mymod/image.png}</li>
 *     <li>{@code C:\games\minecraft\config\mymod\image.png}, the complete path</li>
 * </ul>
 *
 * <p>Other directories have a prefix, for example {@code .minecraft/screenshots/image.png}. Both {@code /} and {@code \} work as separator on every system. A path can have {@code ..} in it as long
 * as it stays in its directory.</p>
 *
 * <p>Links can change at any time, so call {@link ResolvedPath#revalidate()} or one of the {@code require...Access} methods right before every file operation. To copy, move or delete a directory,
 * check everything in it as well, because it could have links or protected files in it. {@link ConfinedPathResolver} explains the rules for links.</p>
 *
 * <p>Creating a resolver reads from the drive and remembers the links in the directories. Keep it if you often need it, for example to load files. Links that change later are never a way out of the
 * directories. But create a new one before every bigger operation that changes files, for example when the user clicks a button, so the {@link PathProtection} knows the current links.</p>
 */
public final class UserPathResolver {

    private static final String MINECRAFT_PREFIX = ".minecraft";

    private final List<Root> roots = new ArrayList<>();
    @Nullable
    private final PathGuard guard;

    private UserPathResolver(@NotNull Builder builder, @NotNull RecentlyOpenedPaths recentlyOpenedPaths) throws IOException {
        for (RootDirectory directory : builder.directories) {
            this.roots.add(new Root(directory.prefix(), ConfinedPathResolver.create(directory.path(), builder.relocatableDirectories)));
        }
        this.guard = (builder.protection != null) ? new PathGuard(builder.protection, this.roots.stream().map(Root::resolver).toList(), recentlyOpenedPaths) : null;
    }

    /**
     * @param defaultDirectory Where paths without a prefix lead to. Doesn't have to exist.
     */
    @NotNull
    public static Builder forDirectory(@NotNull Path defaultDirectory) {
        return new Builder(defaultDirectory);
    }

    @NotNull
    public static Builder forGameDirectory() {
        return new Builder(MinecraftDirectories.getGameDirectory());
    }

    /**
     * @param userPath An empty path or a single {@code /} leads to the default directory itself.
     * @throws SecurityException If the path leads out of its directory, to another drive or to another computer. It is a {@link ProtectedPathException} if the path can't get read because of
     *                           the {@link PathProtection}.
     * @throws java.nio.file.InvalidPathException If the system doesn't support a character in the path.
     */
    @NotNull
    public ResolvedPath resolve(@NotNull String userPath) throws IOException {
        String path = PathUtils.normalizeSeparators(userPath);
        for (Root root : this.roots) {
            if (root.prefix() == null) continue;
            if (path.equals(root.prefix())) return this.resolve(root, "", userPath);
            if (path.startsWith(root.prefix() + "/")) return this.resolve(root, path.substring(root.prefix().length()), userPath);
        }
        Path absolutePath = Path.of(path);
        if (absolutePath.isAbsolute()) {
            for (Root root : this.roots) {
                Path pathInRoot = root.findPath(absolutePath);
                if (pathInRoot != null) return this.resolve(root, pathInRoot);
            }
            // This surely is a complete path, so using it as path in the default directory would only be confusing
            if (this.roots.stream().anyMatch(root -> root.isNextTo(absolutePath))) throw new SecurityException("Path is not in an allowed directory: " + userPath);
        }
        // Two slashes are the start of a path on another computer
        if (path.startsWith("//")) throw new SecurityException("Path is not in an allowed directory: " + userPath);
        return this.resolve(this.roots.getFirst(), path, userPath);
    }

    @NotNull
    private ResolvedPath resolve(@NotNull Root root, @NotNull String relativePath, @NotNull String userPath) throws IOException {
        int start = 0;
        while ((start < relativePath.length()) && (relativePath.charAt(start) == '/')) start++;
        String path = relativePath.substring(start);
        if (ConfinedPathResolver.hasWindowsDrive(path)) throw new SecurityException("Path is not in an allowed directory: " + userPath);
        return this.resolve(root, root.path().resolve(path));
    }

    @NotNull
    private ResolvedPath resolve(@NotNull Root root, @NotNull Path path) throws IOException {
        return new ResolvedPath(root, root.resolver().resolveWithoutLinks(path)).validated();
    }

    /**
     * Turns a path into the short form that users write, like {@code /config/mymod/image.png} or {@code .minecraft/screenshots/image.png}. {@link #resolve(String)} leads back to the same path.
     *
     * @return The complete path if it is in none of the directories. The separator always is a {@code /}.
     */
    @NotNull
    public String toUserPath(@NotNull Path path) {
        Path absolutePath = path.toAbsolutePath().normalize();
        for (Root root : this.roots) {
            Path pathInRoot = root.findPath(absolutePath);
            if (pathInRoot == null) continue;
            String relativePath = PathUtils.toPortableString(root.path().relativize(pathInRoot));
            if (root.prefix() == null) return "/" + relativePath;
            return relativePath.isEmpty() ? root.prefix() : (root.prefix() + "/" + relativePath);
        }
        return PathUtils.toPortableString(absolutePath);
    }

    /**
     * @param prefix NULL for the default directory.
     */
    private record RootDirectory(@Nullable String prefix, @NotNull Path path) {
    }

    private record Root(@Nullable String prefix, @NotNull ConfinedPathResolver resolver) {

        @NotNull
        private Path path() {
            return this.resolver.rootPath();
        }

        /**
         * @return The path the way it is written inside of this directory, or NULL if it isn't in it.
         */
        @Nullable
        private Path findPath(@NotNull Path absolutePath) {
            Path normalizedPath = absolutePath.normalize();
            if (normalizedPath.startsWith(this.path())) return normalizedPath;
            // File dialogs and other programs often return paths with all links resolved
            Path realRoot = this.resolver.realRootPath();
            return normalizedPath.startsWith(realRoot) ? this.path().resolve(realRoot.relativize(normalizedPath)) : null;
        }

        /**
         * @return If the path starts with the parent directory of this one. Ignores directories at the top of a drive, because everything would be next to them.
         */
        private boolean isNextTo(@NotNull Path absolutePath) {
            Path parent = this.path().getParent();
            return (parent != null) && (parent.getNameCount() > 0) && absolutePath.normalize().startsWith(parent);
        }

    }

    /**
     * A path in one of the directories of the resolver. All methods that return another path check it the same way as {@link UserPathResolver#resolve(String)}.
     */
    public final class ResolvedPath {

        private final Root root;
        private final ConfinedPathResolver.ResolvedPath confinedPath;

        private ResolvedPath(@NotNull Root root, @NotNull ConfinedPathResolver.ResolvedPath confinedPath) {
            this.root = root;
            this.confinedPath = confinedPath;
        }

        @NotNull
        public Path path() {
            return this.confinedPath.path();
        }

        /**
         * @return The directory of the resolver that has this path in it.
         */
        @NotNull
        public Path rootPath() {
            return this.root.path();
        }

        /**
         * @return The prefix of the directory that has this path in it, or NULL if that is the default directory.
         */
        @Nullable
        public String prefix() {
            return this.root.prefix();
        }

        public boolean isRoot() {
            return this.confinedPath.isRoot();
        }

        /**
         * @throws SecurityException If this is one of the directories of the resolver itself, for operations that must not touch them, like deleting.
         */
        @NotNull
        public ResolvedPath requireDescendant() {
            this.confinedPath.requireDescendant();
            return this;
        }

        /**
         * @see ConfinedPathResolver.ResolvedPath#resolveRelativeChild(String)
         */
        @NotNull
        public ResolvedPath resolveRelativeChild(@NotNull String relativePath) throws IOException {
            return new ResolvedPath(this.root, this.confinedPath.resolveRelativeChild(relativePath)).validated();
        }

        /**
         * @see ConfinedPathResolver.ResolvedPath#resolveSingleComponentChild(String)
         */
        @NotNull
        public ResolvedPath resolveSingleComponentChild(@NotNull String fileName) throws IOException {
            return new ResolvedPath(this.root, this.confinedPath.resolveSingleComponentChild(fileName)).validated();
        }

        /**
         * @see ConfinedPathResolver.ResolvedPath#resolveSingleComponentSibling(String)
         */
        @NotNull
        public ResolvedPath resolveSingleComponentSibling(@NotNull String fileName) throws IOException {
            return new ResolvedPath(this.root, this.confinedPath.resolveSingleComponentSibling(fileName)).validated();
        }

        /**
         * Checks again if the path can get read. Has to get called right before reading it.
         *
         * @throws SecurityException If the path leads out of its directory by now, or can't get read because of the {@link PathProtection}.
         */
        @NotNull
        public Path revalidate() throws IOException {
            Path realPath = this.confinedPath.realPath();
            if (UserPathResolver.this.guard != null) this.requireNoReason(UserPathResolver.this.guard.checkRead(this.path(), realPath));
            return this.path();
        }

        /**
         * Has to get called right before changing, moving or deleting the file or directory.
         *
         * @throws ProtectedPathException If the {@link PathProtection} forbids that. Without one, this only does the same as {@link #revalidate()}.
         */
        @NotNull
        public ResolvedPath requireChangeAccess() throws IOException {
            Path realPath = this.confinedPath.realPath();
            if (UserPathResolver.this.guard != null) this.requireNoReason(UserPathResolver.this.guard.checkChange(this.path(), realPath));
            return this;
        }

        /**
         * Has to get called right before creating or writing the file or directory. Also covers the missing parent directories.
         *
         * @throws ProtectedPathException If the {@link PathProtection} forbids that. Without one, this only does the same as {@link #revalidate()}.
         */
        @NotNull
        public ResolvedPath requireCreateAccess() throws IOException {
            Path realPath = this.confinedPath.realPath();
            if (UserPathResolver.this.guard != null) this.requireNoReason(UserPathResolver.this.guard.checkCreate(this.path(), realPath));
            return this;
        }

        /**
         * Has to get called right before giving the file or directory another name.
         *
         * @param target The path with the new name, see {@link #resolveSingleComponentSibling(String)}.
         * @throws ProtectedPathException If the {@link PathProtection} forbids that. Without one, this only does the same as {@link #revalidate()} for both paths.
         */
        @NotNull
        public ResolvedPath requireRenameAccess(@NotNull ResolvedPath target) throws IOException {
            if (!Objects.equals(this.path().getParent(), target.path().getParent())) throw new IllegalArgumentException("Renaming can't move a file to another directory: " + target.path());
            Path realPath = this.confinedPath.realPath();
            Path targetRealPath = target.confinedPath.realPath();
            if (UserPathResolver.this.guard != null) this.requireNoReason(UserPathResolver.this.guard.checkRename(this.path(), realPath, target.path(), targetRealPath));
            return this;
        }

        /**
         * @return The short form of the path that users write, see {@link UserPathResolver#toUserPath(Path)}.
         */
        @NotNull
        public String toUserPath() {
            return UserPathResolver.this.toUserPath(this.path());
        }

        @NotNull
        private ResolvedPath validated() throws IOException {
            this.revalidate();
            return this;
        }

        private void requireNoReason(@Nullable ProtectedPathException.Reason reason) {
            if (reason != null) throw new ProtectedPathException(reason, this.toUserPath());
        }

        @Override
        public String toString() {
            return this.path().toString();
        }

    }

    public static final class Builder {

        private final List<RootDirectory> directories = new ArrayList<>();
        private final List<String> relocatableDirectories = new ArrayList<>();
        @Nullable
        private PathProtection protection;

        private Builder(@NotNull Path defaultDirectory) {
            this.directories.add(new RootDirectory(null, defaultDirectory));
        }

        /**
         * Allows paths in another directory. If the directories overlap, the one that got added first gets preferred for complete paths, and in {@link UserPathResolver#toUserPath(Path)}.
         *
         * @param prefix How users write the directory, for example {@code shared} for paths like {@code shared/image.png}. Hides directories with the same name in the default directory, except if
         *               users write a {@code /} before it.
         */
        @NotNull
        public Builder addDirectory(@NotNull String prefix, @NotNull Path directory) {
            if (prefix.isEmpty() || (prefix.indexOf('/') >= 0) || (prefix.indexOf('\\') >= 0)) throw new IllegalArgumentException("Not a valid prefix: " + prefix);
            this.directories.add(new RootDirectory(prefix, directory));
            return this;
        }

        /**
         * Allows paths like {@code .minecraft/screenshots/image.png}, which lead to the directory of the vanilla launcher on every system, even if it has another name there.
         *
         * @see MinecraftDirectories#getDefaultMinecraftDirectory()
         */
        @NotNull
        public Builder addMinecraftDirectory() {
            return this.addDirectory(MINECRAFT_PREFIX, MinecraftDirectories.getDefaultMinecraftDirectory());
        }

        /**
         * Lets users move directories somewhere else and leave a link behind, which normally counts as leaving the allowed directory. Only do that for directories of your own mod.
         *
         * @param relocatableDirectories Paths relative to every directory of the resolver, like {@code config/mymod}. They don't have to exist.
         */
        @NotNull
        public Builder relocatable(@NotNull String... relocatableDirectories) {
            this.relocatableDirectories.addAll(List.of(relocatableDirectories));
            return this;
        }

        /**
         * Without a protection, users can do everything in the directories. Use at least {@link PathProtection#MINECRAFT} if the resolver has the game directory.
         */
        @NotNull
        public Builder protection(@Nullable PathProtection protection) {
            this.protection = protection;
            return this;
        }

        @NotNull
        public UserPathResolver build() throws IOException {
            return this.build(RecentlyOpenedPaths.INSTANCE);
        }

        @NotNull
        UserPathResolver build(@NotNull RecentlyOpenedPaths recentlyOpenedPaths) throws IOException {
            return new UserPathResolver(this, recentlyOpenedPaths);
        }

    }

}
