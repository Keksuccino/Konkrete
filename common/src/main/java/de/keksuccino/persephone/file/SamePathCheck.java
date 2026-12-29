package de.keksuccino.persephone.file;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipException;

/**
 * Finds files of a ZIP file that would end up at the same path when they get unpacked. Otherwise, one of them would silently replace the other.
 *
 * <p>That can also happen with different names. Many drives don't care about upper and lower case, and some also see no difference between {@code ß} and {@code ss}, or between the two ways to store an
 * {@code é}. Every drive has its own rules, so this class doesn't try to know them. It only looks for names that could be the same, and then asks the drive, by creating empty files with these names in
 * a temporary directory. Hardly any ZIP file has such names, so normally nothing gets created.</p>
 */
final class SamePathCheck {

    private static final int MAX_NAMES_IN_MESSAGE = 3;
    /** Accents and invisible characters. Old Mac drives and some Linux drives ignore the invisible ones. */
    private static final Pattern IGNORED_CHARACTERS = Pattern.compile("[\\p{Mn}\\p{Cf}\\u115F\\u1160\\u3164\\uFFA0]+");
    /** Windows ignores dots and spaces at the end of names. */
    private static final Pattern IGNORED_ENDINGS = Pattern.compile("[. ]+(?=[/\\\\]|$)");

    private final Path zipFile;
    private final Path realRoot;
    /** The real paths of all directories that contain something, with all links resolved. No {@link Path}s as keys, because on Windows, those are equal if only their case differs. */
    private final Map<String, Path> realDirectories = new HashMap<>();
    /** All paths by their {@linkplain #toRoughPath rough path}, so everything that could be the same is in one group. The keys of the groups are the exact paths. */
    private final Map<String, Map<String, Target>> groups = new HashMap<>();

    /**
     * @param root The directory that everything gets unpacked to.
     */
    SamePathCheck(@NotNull Path zipFile, @NotNull Path root) throws IOException {
        this.zipFile = zipFile;
        this.realRoot = ConfinedPathResolver.projectRealPath(root);
    }

    /**
     * @param path Where the file or directory gets unpacked to. Has to be in the root.
     * @throws ZipException If something else gets unpacked to exactly the same path. Directories can be there multiple times.
     */
    void add(@NotNull Path path, boolean directory) throws IOException {
        // Links in front of the name lead to the same directory as its real path. A link with the name itself doesn't matter, because files replace it.
        Path realPath = directory ? this.getRealDirectory(path) : this.getRealDirectory(path.getParent()).resolve(path.getFileName());
        if (!directory) this.addTarget(new Target(realPath, false));
        // The directories above a file don't have to be in the ZIP file, but another file can have the same name as one of them
        Path parent = directory ? realPath : realPath.getParent();
        while ((parent != null) && !parent.equals(this.realRoot) && this.addTarget(new Target(parent, true))) parent = parent.getParent();
    }

    /**
     * Asks the drive about all names that could be the same. This is the only method that creates files, and they are gone afterwards.
     *
     * @param progress Only gets asked if the task got cancelled.
     * @throws ZipException If the drive can't keep all files apart.
     */
    void run(@Nullable FileTaskProgress progress) throws IOException {
        for (Map<String, Target> group : this.groups.values()) {
            if ((group.size() < 2) || group.values().stream().allMatch(Target::directory)) continue;
            if (progress != null) progress.throwIfCancelled();
            List<Target> targets = new ArrayList<>(group.values());
            if (!areDifferent(targets)) throw this.createException(targets.stream().limit(MAX_NAMES_IN_MESSAGE).map(target -> target.path().toString()).toList());
        }
    }

    /**
     * @return FALSE if this directory was added before.
     */
    private boolean addTarget(@NotNull Target target) throws ZipException {
        Target other = this.groups.computeIfAbsent(toRoughPath(target.path()), ignored -> new LinkedHashMap<>(2)).putIfAbsent(target.path().toString(), target);
        if (other == null) return true;
        if (other.directory() && target.directory()) return false;
        throw this.createException(List.of(target.path().toString()));
    }

    @NotNull
    private Path getRealDirectory(@NotNull Path directory) throws IOException {
        Path realDirectory = this.realDirectories.get(directory.toString());
        if (realDirectory == null) {
            realDirectory = ConfinedPathResolver.projectRealPath(directory);
            this.realDirectories.put(directory.toString(), realDirectory);
        }
        return realDirectory;
    }

    /**
     * Creates all these paths in a temporary directory, to find out if the drive keeps them apart.
     */
    private static boolean areDifferent(@NotNull List<Target> targets) throws IOException {
        Path first = targets.getFirst().path();
        int sharedNames = countSharedNames(targets);
        Path sharedDirectory = (sharedNames > 0) ? first.getRoot().resolve(first.subpath(0, sharedNames)) : first.getRoot();
        // Has to be in the directory where the names start to differ, because every directory can be on another drive, and some systems have different settings for them. New directories get the
        // settings of the one they get created in.
        Path directory = Files.createDirectory(FilePrimitives.createTempPath(ConfinedPathResolver.findExistingAncestor(sharedDirectory).resolve("check")));
        try (TempPath tempDirectory = TempPath.of(directory)) {
            for (Target target : targets) {
                Path path = tempDirectory.path().resolve(target.path().subpath(sharedNames, target.path().getNameCount()));
                Files.createDirectories(target.directory() ? path : path.getParent());
                if (!target.directory()) Files.createFile(path);
            }
            return true;
        } catch (FileAlreadyExistsException ex) {
            return false;
        }
    }

    /**
     * @return How many directories at the start of the paths have exactly the same names. {@link Path#startsWith(Path)} would ignore the case on Windows.
     */
    private static int countSharedNames(@NotNull List<Target> targets) {
        Path first = targets.getFirst().path();
        int count = 0;
        while (count < (first.getNameCount() - 1)) {
            for (Target target : targets) {
                Path path = target.path();
                if ((count >= (path.getNameCount() - 1)) || !path.getName(count).toString().equals(first.getName(count).toString())) return count;
            }
            count++;
        }
        return count;
    }

    /**
     * Turns all paths that any drive could see as the same into the same text. It doesn't matter if others end up with the same text too, because the drive has the last word.
     */
    @NotNull
    private static String toRoughPath(@NotNull Path path) {
        // Turns every letter with an accent into the letter and the accent, and removes the accent
        String text = IGNORED_CHARACTERS.matcher(Normalizer.normalize(path.toString(), Normalizer.Form.NFD)).replaceAll("");
        // Upper case after lower case also catches letters with multiple lower case forms, and turns "ß" into "SS"
        return IGNORED_ENDINGS.matcher(text.toLowerCase(Locale.ROOT).toUpperCase(Locale.ROOT)).replaceAll("");
    }

    @NotNull
    private ZipException createException(@NotNull List<String> paths) {
        return new ZipException("The ZIP file has multiple files that would end up at the same path on this drive: " + String.join(", ", paths) + " (" + this.zipFile + ")");
    }

    private record Target(@NotNull Path path, boolean directory) {
    }

}
