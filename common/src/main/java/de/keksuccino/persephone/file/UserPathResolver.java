package de.keksuccino.persephone.file;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Resolves paths that users and modpacks write, and makes sure that they never leave the allowed directories. With a {@link PathProtection}, it also keeps them away from mods and other important
 * files in there.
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
 * <p>Other directories have a prefix, for example {@code .minecraft/screenshots/image.png}. Both {@code /} and {@code \} work as separator on every system. A path can have {@code ..} in it as long as
 * it stays in its directory.</p>
 *
 * <p><b>{@link #resolve(String)} only checks if a path can get read.</b> {@link FileUtils} and other classes don't know the rules, so the code has to call the right check itself, right before every
 * file operation. It also has to be that late because links can change at any time.</p>
 * <ul>
 *     <li>Reading: {@link ResolvedPath#revalidate()}</li>
 *     <li>Creating and writing, also if the file exists already: {@link ResolvedPath#requireCreateAccess()}</li>
 *     <li>Deleting: {@link ResolvedPath#requireDescendant()} and {@link ResolvedPath#requireChangeAccess()}</li>
 *     <li>Moving: the same as deleting for the old path, and {@link ResolvedPath#requireCreateAccess()} for the new one</li>
 *     <li>Renaming in the same directory: {@link ResolvedPath#requireRenameAccess(ResolvedPath)}</li>
 * </ul>
 *
 * <p>To copy, move or delete a directory, check everything in it as well, because it could have links or protected files in it. {@link ConfinedPathResolver} explains the rules for links.</p>
 *
 * <p>Everything that isn't allowed throws a {@link SecurityException}. That's an unchecked exception, so don't forget to catch it.</p>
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
     * Starts with the directory that paths without a prefix lead to. If it has files in it that users must not read or change, add a {@link Builder#protection(PathProtection)}.
     *
     * @param defaultDirectory Doesn't have to exist.
     */
    @NotNull
    public static Builder forDirectory(@NotNull Path defaultDirectory) {
        return new Builder(defaultDirectory);
    }

    /**
     * Starts with the game directory, so paths without a prefix lead into it. <b>Always add at least {@link PathProtection#MINECRAFT}</b> with {@link Builder#protection(PathProtection)}. Without it,
     * users and modpacks can replace mods and other files that get started with the game.
     */
    @NotNull
    public static Builder forGameDirectory() {
        return new Builder(MinecraftDirectories.getGameDirectory());
    }

    /**
     * Turns a path that a user wrote into a real one, and checks that it stays in its directory and can get read. It doesn't have to exist.
     *
     * <p><b>That's not enough for changing files.</b> Before writing, moving or deleting something, call one of the {@code require...Access} methods of the result. Otherwise, files that are read-only
     * because of the {@link PathProtection} can still get changed.</p>
     *
     * @param userPath A path in the default directory, a complete path, or one that starts with the prefix of another directory, like {@code .minecraft/screenshots}. An empty path or a single
     *                 {@code /} leads to the default directory itself, see {@link ResolvedPath#requireDescendant()}. On macOS and Linux, most complete paths outside of the directories don't fail,
     *                 because they look like paths in the default directory. So {@code /etc/hosts} leads to {@code etc/hosts} in there.
     * @throws SecurityException If the path leads out of its directory, to another drive or to another computer. It is a {@link ProtectedPathException} if the path can't get read because of the
     *                           {@link PathProtection}. Both are unchecked, so don't forget to catch them.
     * @throws java.nio.file.InvalidPathException If the system doesn't support a character in the path. Also unchecked, but no {@link SecurityException}.
     * @throws IOException If the path can't get checked, for example because of a broken link.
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
     * @return The complete path if it is in none of the directories, which {@link #resolve(String)} can't turn back into the same path. The separator always is a {@code /}.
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
     * A path in one of the directories of the resolver. It only got checked for reading, so call one of the {@code require...Access} methods before changing anything. All methods that return another
     * path check it the same way as {@link UserPathResolver#resolve(String)}.
     */
    public final class ResolvedPath {

        private final Root root;
        private final ConfinedPathResolver.ResolvedPath confinedPath;

        private ResolvedPath(@NotNull Root root, @NotNull ConfinedPathResolver.ResolvedPath confinedPath) {
            this.root = root;
            this.confinedPath = confinedPath;
        }

        /**
         * @return The absolute path, without resolving links in it. Doesn't check anything, so call {@link #revalidate()} or one of the {@code require...Access} methods right before using it.
         */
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
         * Makes sure that this isn't one of the directories of the resolver itself. Call it before operations that must not touch them, like deleting. Otherwise, an empty text from the user could be
         * enough to delete the whole directory.
         *
         * @return This path.
         * @throws SecurityException If this is one of the directories.
         */
        @NotNull
        public ResolvedPath requireDescendant() {
            this.confinedPath.requireDescendant();
            return this;
        }

        /**
         * Resolves a path inside of this one. It doesn't have to exist, and it only gets checked for reading, like with {@link UserPathResolver#resolve(String)}.
         *
         * @param relativePath The path relative to this one, with {@code /} or {@code \} as separator.
         * @throws SecurityException If the path is empty, absolute, this path itself, leads out of this path or the directory of the resolver, or can't get read because of the {@link PathProtection}.
         * @throws java.nio.file.InvalidPathException If the system doesn't support a character in the path. Unchecked, but no {@link SecurityException}.
         */
        @NotNull
        public ResolvedPath resolveRelativeChild(@NotNull String relativePath) throws IOException {
            return new ResolvedPath(this.root, this.confinedPath.resolveRelativeChild(relativePath)).validated();
        }

        /**
         * Resolves a file or directory that is directly in this one. It doesn't have to exist, and it only gets checked for reading, like with {@link UserPathResolver#resolve(String)}.
         *
         * @param fileName A single name without any separators.
         * @throws SecurityException If the name is empty, {@code .} or {@code ..}, has a {@code /} or {@code \} in it, or if the result can't get read or leads out of the directory of the resolver.
         * @throws java.nio.file.InvalidPathException If the system doesn't support a character in the name. Unchecked, but no {@link SecurityException}.
         */
        @NotNull
        public ResolvedPath resolveSingleComponentChild(@NotNull String fileName) throws IOException {
            return new ResolvedPath(this.root, this.confinedPath.resolveSingleComponentChild(fileName)).validated();
        }

        /**
         * Resolves a file or directory next to this one, for example the new name for {@link #requireRenameAccess(ResolvedPath)}. It doesn't have to exist, and it only gets checked for reading, like
         * with {@link UserPathResolver#resolve(String)}.
         *
         * @param fileName A single name without any separators.
         * @throws SecurityException If this is one of the directories of the resolver itself, or if the name is empty, {@code .} or {@code ..}, has a {@code /} or {@code \} in it, or if the result
         *                           can't get read or leads out of the directory of the resolver.
         * @throws java.nio.file.InvalidPathException If the system doesn't support a character in the name. Unchecked, but no {@link SecurityException}.
         */
        @NotNull
        public ResolvedPath resolveSingleComponentSibling(@NotNull String fileName) throws IOException {
            return new ResolvedPath(this.root, this.confinedPath.resolveSingleComponentSibling(fileName)).validated();
        }

        /**
         * Checks again if the path can get read. Has to get called right before reading it. For everything that changes files, use one of the {@code require...Access} methods instead.<br>
         * To copy a directory, check everything in it as well, because this doesn't notice if there are files in it that can't get read.
         *
         * @return The same path as {@link #path()}.
         * @throws SecurityException If the path leads out of its directory by now, or can't get read because of the {@link PathProtection}.
         */
        @NotNull
        public Path revalidate() throws IOException {
            Path realPath = this.confinedPath.realPath();
            if (UserPathResolver.this.guard != null) this.requireNoReason(UserPathResolver.this.guard.checkRead(this.path(), realPath));
            return this.path();
        }

        /**
         * Checks if the file or directory can get deleted or moved away. Has to get called right before that.
         *
         * <p>For writing, also to a file that exists already, use {@link #requireCreateAccess()} instead, because this method doesn't look for programs and scripts. The new path of a moved file needs
         * that check as well. For renaming, there is {@link #requireRenameAccess(ResolvedPath)}.</p>
         *
         * <p>To move or delete a directory, check everything in it as well, because it could have links or protected files in it.</p>
         *
         * @return This path.
         * @throws ProtectedPathException If the {@link PathProtection} forbids that. If the resolver has no protection, this only checks that the path still is in its directory.
         * @throws SecurityException If the path leads out of its directory by now.
         */
        @NotNull
        public ResolvedPath requireChangeAccess() throws IOException {
            Path realPath = this.confinedPath.realPath();
            if (UserPathResolver.this.guard != null) this.requireNoReason(UserPathResolver.this.guard.checkChange(this.path(), realPath));
            return this;
        }

        /**
         * Checks if the file or directory can get created, written or overwritten. Has to get called right before that. Also covers the missing parent directories, and everything that
         * {@link #requireChangeAccess()} checks.
         *
         * <p>With a {@link PathProtection}, this rejects the names of programs and scripts, and existing files that are executable. {@link PathProtection.Builder#allowPrograms()} turns that off.</p>
         *
         * @return This path.
         * @throws ProtectedPathException If the protection forbids that. If the resolver has no protection, this only checks that the path still is in its directory.
         * @throws SecurityException If the path leads out of its directory by now.
         */
        @NotNull
        public ResolvedPath requireCreateAccess() throws IOException {
            Path realPath = this.confinedPath.realPath();
            if (UserPathResolver.this.guard != null) this.requireNoReason(UserPathResolver.this.guard.checkCreate(this.path(), realPath));
            return this;
        }

        /**
         * Checks if the file or directory can get another name in the same directory. Has to get called right before that. Always use it for renaming instead of the other two checks, because in some
         * protected directories, like {@code mods}, renaming is the only thing that is allowed.
         *
         * @param target The path with the new name, see {@link #resolveSingleComponentSibling(String)}.
         * @return This path, not the target.
         * @throws ProtectedPathException If the {@link PathProtection} forbids that. If the resolver has no protection, this only checks that both paths still are in their directory.
         * @throws SecurityException If one of the paths leads out of its directory by now.
         * @throws IllegalArgumentException If the target is in another directory. Moving needs {@link #requireChangeAccess()} for the old path and {@link #requireCreateAccess()} for the new one.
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
         * Allows paths like {@code .minecraft/screenshots/image.png}, which lead to the directory of the vanilla launcher on every system, even if it has another name there. Always use at least
         * {@link PathProtection#MINECRAFT} with it, because the accounts of the launcher are in that directory.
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
         * Sets what users can't read or change in the directories. Without a protection, they can do everything in there, so use at least {@link PathProtection#MINECRAFT} if the resolver has the game
         * directory.
         *
         * @param protection NULL for no protection, which is the default.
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
