package de.keksuccino.persephone.file;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Checks paths against the rules of a {@link PathProtection}, for the directories of one {@link UserPathResolver}.
 *
 * <p>Every path gets checked in three ways, and the strictest result counts: the way it is written, its real path with all links resolved, and against the real targets of protected
 * entries that are links themselves. Leaving out one of them would make it possible to get around the rules with links.</p>
 */
final class PathGuard {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final Set<PosixFilePermission> EXECUTE_PERMISSIONS = Set.of(PosixFilePermission.OWNER_EXECUTE, PosixFilePermission.GROUP_EXECUTE, PosixFilePermission.OTHERS_EXECUTE);

    private final List<Root> lexicalRoots = new ArrayList<>();
    private final List<Root> realRoots = new ArrayList<>();
    private final List<LinkedTarget> linkedTargets = new ArrayList<>();
    private final boolean programsAllowed;
    private final RecentlyOpenedPaths recentlyOpenedPaths;

    PathGuard(@NotNull PathProtection protection, @NotNull List<ConfinedPathResolver> directories, @NotNull RecentlyOpenedPaths recentlyOpenedPaths) {
        this.programsAllowed = protection.programsAllowed;
        this.recentlyOpenedPaths = recentlyOpenedPaths;
        for (ConfinedPathResolver directory : directories) {
            this.lexicalRoots.add(new Root(directory.rootPath(), compileRules(protection, directory.rootPath())));
            Root realRoot = new Root(directory.realRootPath(), compileRules(protection, directory.realRootPath()));
            this.realRoots.add(realRoot);
            collectLinkedTargets(realRoot.path(), realRoot.path(), realRoot.rules(), 0, this.linkedTargets);
        }
    }

    // ---------------------------------------- Checks ----------------------------------------

    /**
     * @param path The normalized absolute path the way it is written.
     * @param realPath The same path with all links resolved, see {@link ConfinedPathResolver.ResolvedPath#realPath()}.
     * @return Why the path can't get read, or NULL if it can.
     */
    @Nullable
    ProtectedPathException.Reason checkRead(@NotNull Path path, @NotNull Path realPath) {
        return (this.classify(path, realPath) == Area.NO_ACCESS) ? ProtectedPathException.Reason.NO_ACCESS : null;
    }

    /**
     * @return Why the file or directory can't get changed, replaced, moved away or deleted, or NULL if it can.
     */
    @Nullable
    ProtectedPathException.Reason checkChange(@NotNull Path path, @NotNull Path realPath) {
        ProtectedPathException.Reason reason = this.classify(path, realPath).reason;
        if (reason != null) return reason;
        return this.recentlyOpenedPaths.containsAtOrBelow(realPath) ? ProtectedPathException.Reason.RECENTLY_OPENED : null;
    }

    /**
     * @return Why the file or directory can't get created or written, or NULL if it can.
     */
    @Nullable
    ProtectedPathException.Reason checkCreate(@NotNull Path path, @NotNull Path realPath) {
        ProtectedPathException.Reason reason = this.checkChange(path, realPath);
        if (reason != null) return reason;
        if (this.programsAllowed) return null;
        // Overwriting keeps the permissions of a file, so an executable file would still be one after it
        boolean program = hasProgramName(this.lexicalRoots, path) || hasProgramName(this.realRoots, realPath) || isExecutableFile(realPath);
        return program ? ProtectedPathException.Reason.PROGRAM : null;
    }

    /**
     * @return Why the first path can't get renamed to the second one, or NULL if it can.
     */
    @Nullable
    ProtectedPathException.Reason checkRename(@NotNull Path path, @NotNull Path realPath, @NotNull Path newPath, @NotNull Path newRealPath) {
        if ((this.classify(path, realPath) == Area.INSIDE_RENAME_ONLY) && (this.classify(newPath, newRealPath) == Area.INSIDE_RENAME_ONLY)) {
            // Names of programs are fine there, because the directory is made for them
            boolean recentlyOpened = this.recentlyOpenedPaths.containsAtOrBelow(realPath) || this.recentlyOpenedPaths.containsAtOrBelow(newRealPath);
            return recentlyOpened ? ProtectedPathException.Reason.RECENTLY_OPENED : null;
        }
        ProtectedPathException.Reason reason = this.checkChange(path, realPath);
        return (reason != null) ? reason : this.checkCreate(newPath, newRealPath);
    }

    /**
     * The parent directories count as well, because an app bundle of macOS is a directory with a program somewhere in it.
     */
    private static boolean hasProgramName(@NotNull List<Root> roots, @NotNull Path path) {
        int start = -1;
        for (Root root : roots) {
            if (path.startsWith(root.path())) start = Math.max(start, root.path().getNameCount());
        }
        // Relocated directories are outside of all roots
        if (start < 0) start = Math.max(0, path.getNameCount() - 1);
        for (int i = start; i < path.getNameCount(); i++) {
            if (FileTypeRules.isProgramName(path.getName(i).toString())) return true;
        }
        return false;
    }

    private static boolean isExecutableFile(@NotNull Path realPath) {
        PosixFileAttributeView attributes = Files.getFileAttributeView(realPath, PosixFileAttributeView.class, LinkOption.NOFOLLOW_LINKS);
        if ((attributes == null) || !Files.isRegularFile(realPath, LinkOption.NOFOLLOW_LINKS)) return false;
        try {
            Set<PosixFilePermission> permissions = attributes.readAttributes().permissions();
            return EXECUTE_PERMISSIONS.stream().anyMatch(permissions::contains);
        } catch (IOException ex) {
            // If the permissions can't get read, it could be executable
            return true;
        }
    }

    // ---------------------------------------- Rules ----------------------------------------

    @NotNull
    private Area classify(@NotNull Path path, @NotNull Path realPath) {
        Area area = Area.stricter(classify(this.lexicalRoots, path), classify(this.realRoots, realPath));
        for (LinkedTarget target : this.linkedTargets) {
            if (realPath.startsWith(target.realPath())) {
                area = Area.stricter(area, Area.of(target.access(), !realPath.equals(target.realPath())));
            } else if (target.realPath().startsWith(realPath)) {
                area = Area.stricter(area, Area.CONTAINS_PROTECTED);
            }
        }
        return area;
    }

    @NotNull
    private static Area classify(@NotNull List<Root> roots, @NotNull Path path) {
        Area area = Area.UNPROTECTED;
        for (Root root : roots) {
            if (root.path().startsWith(path)) {
                area = Area.stricter(area, Area.CONTAINS_PROTECTED);
            } else if (path.startsWith(root.path())) {
                area = Area.stricter(area, classifyInside(root, path, getNestedRootDepth(roots, root, path)));
            }
        }
        return area;
    }

    @NotNull
    private static Area classifyInside(@NotNull Root root, @NotNull Path path, int nestedRootDepth) {
        Area area = Area.UNPROTECTED;
        int rootDepth = root.path().getNameCount();
        int depth = path.getNameCount() - rootDepth;
        List<String> names = new ArrayList<>();
        for (CompiledRule rule : root.rules()) {
            int ruleDepth = rule.names().size();
            // A directory of the resolver inside of a read-only one of another directory has its own rules. HMCL and PCL2 can use the directory of a version as game directory,
            // which is in the "versions" directory of the default Minecraft directory.
            if ((rule.access() == PathProtection.Access.READ_ONLY) && (nestedRootDepth >= ruleDepth)) continue;
            int comparedNames = Math.min(depth, ruleDepth);
            while (names.size() < comparedNames) names.add(FileTypeRules.normalizeName(path.getName(rootDepth + names.size()).toString()));
            if (!rule.matches(names, comparedNames)) continue;
            area = Area.stricter(area, (depth < ruleDepth) ? Area.CONTAINS_PROTECTED : Area.of(rule.access(), depth > ruleDepth));
        }
        return area;
    }

    /**
     * @return How deep in the root the other directory of the resolver is that has the path in it, or -1 if there is none.
     */
    private static int getNestedRootDepth(@NotNull List<Root> roots, @NotNull Root root, @NotNull Path path) {
        int depth = -1;
        for (Root other : roots) {
            if (!other.path().equals(root.path()) && other.path().startsWith(root.path()) && path.startsWith(other.path())) depth = Math.max(depth, other.path().getNameCount() - root.path().getNameCount());
        }
        return depth;
    }

    @NotNull
    private static List<CompiledRule> compileRules(@NotNull PathProtection protection, @NotNull Path root) {
        String rootName = FileTypeRules.normalizeName(PathUtils.getFileName(root));
        List<CompiledRule> compiledRules = new ArrayList<>();
        for (PathProtection.Rule rule : protection.rules) {
            List<NamePattern> names = new ArrayList<>();
            for (String name : rule.names()) {
                names.add(NamePattern.of(name, rootName));
            }
            compiledRules.add(new CompiledRule(names, rule.access()));
        }
        return compiledRules;
    }

    /**
     * Finds protected entries that are links to somewhere else, or that are in a linked directory.
     *
     * @param directory The real path of the directory to look in.
     * @param expectedDirectory Where the directory would be without links.
     * @param rules All rules that fit to the directory so far.
     */
    private static void collectLinkedTargets(@NotNull Path directory, @NotNull Path expectedDirectory, @NotNull List<CompiledRule> rules, int depth, @NotNull List<LinkedTarget> targets) {
        if (rules.isEmpty() || !Files.isDirectory(directory)) return;
        try (Stream<Path> entries = Files.list(directory)) {
            for (Path entry : entries.toList()) {
                String name = FileTypeRules.normalizeName(entry.getFileName().toString());
                List<CompiledRule> matchingRules = rules.stream().filter(rule -> rule.names().get(depth).matches(name)).toList();
                if (matchingRules.isEmpty()) continue;
                Path realPath;
                try {
                    realPath = entry.toRealPath();
                } catch (IOException ex) {
                    // Nothing can get to a protected file through a broken link
                    continue;
                }
                Path expectedPath = expectedDirectory.resolve(entry.getFileName());
                List<CompiledRule> deeperRules = new ArrayList<>();
                for (CompiledRule rule : matchingRules) {
                    if (rule.names().size() > (depth + 1)) {
                        deeperRules.add(rule);
                    } else if (!realPath.equals(expectedPath)) {
                        targets.add(new LinkedTarget(realPath, rule.access()));
                    }
                }
                collectLinkedTargets(realPath, expectedPath, deeperRules, depth + 1, targets);
            }
        } catch (IOException | RuntimeException ex) {
            // The names of paths still get checked, only protected entries that are links to somewhere else stay unknown
            LOGGER.warn("[PERSEPHONE] Failed to look for protected files that are links in: {}", directory, ex);
        }
    }

    /**
     * What the rules say about a path, ordered from harmless to most strict.
     */
    private enum Area {

        UNPROTECTED(null),
        INSIDE_RENAME_ONLY(ProtectedPathException.Reason.RENAME_ONLY),
        CONTAINS_PROTECTED(ProtectedPathException.Reason.CONTAINS_PROTECTED),
        RENAME_ONLY(ProtectedPathException.Reason.RENAME_ONLY),
        READ_ONLY(ProtectedPathException.Reason.READ_ONLY),
        NO_ACCESS(ProtectedPathException.Reason.NO_ACCESS);

        /** Why paths in this area can't change, or NULL if they can. */
        @Nullable
        private final ProtectedPathException.Reason reason;

        Area(@Nullable ProtectedPathException.Reason reason) {
            this.reason = reason;
        }

        /**
         * @param inside If the path is inside of the protected directory, and not that directory itself.
         */
        @NotNull
        private static Area of(@NotNull PathProtection.Access access, boolean inside) {
            return switch (access) {
                case RENAME_ONLY -> inside ? INSIDE_RENAME_ONLY : RENAME_ONLY;
                case READ_ONLY -> READ_ONLY;
                case NONE -> NO_ACCESS;
            };
        }

        @NotNull
        private static Area stricter(@NotNull Area first, @NotNull Area second) {
            return (first.compareTo(second) >= 0) ? first : second;
        }

    }

    private record Root(@NotNull Path path, @NotNull List<CompiledRule> rules) {
    }

    private record LinkedTarget(@NotNull Path realPath, @NotNull PathProtection.Access access) {
    }

    private record CompiledRule(@NotNull List<NamePattern> names, @NotNull PathProtection.Access access) {

        private boolean matches(@NotNull List<String> pathNames, int comparedNames) {
            for (int i = 0; i < comparedNames; i++) {
                if (!this.names.get(i).matches(pathNames.get(i))) return false;
            }
            return true;
        }

    }

    /**
     * @param start The whole name if there is no end.
     * @param end NULL if the name has no {@code *} in it.
     */
    private record NamePattern(@NotNull String start, @Nullable String end) {

        @NotNull
        private static NamePattern of(@NotNull String name, @NotNull String rootName) {
            // The name of the root can have a real * in it on macOS and Linux, so it gets inserted last
            int wildcard = name.indexOf('*');
            String start = ((wildcard < 0) ? name : name.substring(0, wildcard)).replace(PathProtection.DIRECTORY_NAME, rootName);
            return new NamePattern(start, (wildcard < 0) ? null : name.substring(wildcard + 1).replace(PathProtection.DIRECTORY_NAME, rootName));
        }

        private boolean matches(@NotNull String name) {
            if (this.end == null) return name.equals(this.start);
            return (name.length() >= (this.start.length() + this.end.length())) && name.startsWith(this.start) && name.endsWith(this.end);
        }

    }

}
