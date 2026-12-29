package de.keksuccino.persephone.file;

import com.google.common.math.LongMath;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Creates, unpacks and reads ZIP files.
 *
 * <p>New ZIP files replace an existing one as a whole, there is no way to add files to it. They are written like with {@link FileUtils#write(Path, FileUtils.ContentWriter)}, so a failed or cancelled
 * operation never leaves a broken ZIP file behind or destroys the old one. They include empty directories and modification times, but no permissions. Links inside of directories are left out, because
 * Java can't store them in ZIP files.</p>
 *
 * <p>When unpacking, nothing ever gets written outside of the target directory, and damaged files never replace good ones. <b>That alone doesn't make ZIP files from untrusted sources safe</b>, like
 * downloads or files from other players. They can have gigantic content, programs, or files that replace important ones in the target directory. So always set a size limit for them, and check all
 * names before unpacking anything:</p>
 *
 * <pre>{@code
 * UserPathResolver resolver = UserPathResolver.forGameDirectory().protection(PathProtection.MINECRAFT).build();
 * UserPathResolver.ResolvedPath target = resolver.resolve(input);
 * for (ZipEntry entry : ZipUtils.listEntries(zipFile)) target.resolveRelativeChild(entry.getName()).requireCreateAccess();
 * ZipUtils.unzip(zipFile, target.path(), FileConflictStrategy.FAIL, null, 256L * 1024L * 1024L, null);
 * }</pre>
 *
 * <p>This rejects ZIP files that have programs in them, would change protected files like the mods, or would replace a file that exists already. The check of the names throws a
 * {@link SecurityException} then. That's an unchecked exception, so don't forget to catch it.</p>
 *
 * <p>Every method opens and closes the ZIP file on its own. Use {@link ReleasableZipFile} to read many files out of the same one over time.</p>
 */
public final class ZipUtils {

    /** The names in ZIP files that don't use UTF-8 have this charset in most cases, for example the ones created by older Windows versions. */
    private static final Charset LEGACY_CHARSET = Charset.isSupported("IBM437") ? Charset.forName("IBM437") : StandardCharsets.ISO_8859_1;
    /** These files don't get smaller by compressing them again, so that would only waste time. */
    private static final String[] COMPRESSED_EXTENSIONS = {"png", "apng", "jpg", "jpeg", "gif", "webp", "avif", "ogg", "mp3", "flac", "opus", "m4a", "aac", "mp4", "webm", "mkv", "mov", "avi", "zip", "jar", "gz", "xz", "zst", "7z", "rar", "woff", "woff2"};

    /** Every file and directory needs some space of its own, even if it is empty. So a tiny ZIP file with countless empty files counts as big as well. */
    private static final long ENTRY_OVERHEAD_BYTES = 1024L;

    private ZipUtils() {
    }

    // ---------------------------------------- Creating ----------------------------------------

    /**
     * Packs a file, or a directory with everything in it, into a new ZIP file. An existing ZIP file gets replaced. The file or directory itself is at the top level of the ZIP file.
     *
     * @see #zipContent(Path, Path) to leave out the directory itself.
     */
    public static void zip(@NotNull Path source, @NotNull Path zipFile) throws IOException {
        zip(List.of(source), zipFile, null, null);
    }

    /**
     * Packs multiple files and directories into a new ZIP file. An existing ZIP file gets replaced. All of them are at the top level of the ZIP file, so their names have to be different, otherwise it
     * fails with a {@link ZipException}.
     *
     * @param filter Decides what gets packed out of directories. Gets the path of every file and directory inside of them.
     * @param progress Counts the packed bytes. The total size gets added automatically. Cancelling throws a {@link java.util.concurrent.CancellationException}, and an existing ZIP file stays as it
     *                 was.
     */
    public static void zip(@NotNull Collection<Path> sources, @NotNull Path zipFile, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        List<PackedFile> files = new ArrayList<>();
        for (Path source : sources) {
            collectFiles(PathUtils.getFileName(source.toAbsolutePath().normalize()), source, zipFile, filter, progress, files);
        }
        writeZip(files, zipFile, progress);
    }

    /**
     * Packs multiple files and directories into a new ZIP file, with full control over their paths in it. An existing ZIP file gets replaced.
     *
     * @param sources The files and directories by their paths in the ZIP file, like {@code textures/image.png}. With an empty path, only the content of the directory gets packed.
     * @param filter Decides what gets packed out of directories. Gets the path of every file and directory inside of them.
     * @param progress Counts the packed bytes. The total size gets added automatically. Cancelling throws a {@link java.util.concurrent.CancellationException}, and an existing ZIP file stays as it
     *                 was.
     */
    public static void zip(@NotNull Map<String, Path> sources, @NotNull Path zipFile, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        List<PackedFile> files = new ArrayList<>();
        for (Map.Entry<String, Path> source : sources.entrySet()) {
            collectFiles(source.getKey(), source.getValue(), zipFile, filter, progress, files);
        }
        writeZip(files, zipFile, progress);
    }

    /**
     * Packs everything in the directory, but not the directory itself, into a new ZIP file. An existing ZIP file gets replaced.
     */
    public static void zipContent(@NotNull Path directory, @NotNull Path zipFile) throws IOException {
        zipContent(directory, zipFile, null, null);
    }

    /**
     * Packs everything in the directory that the filter accepts, but not the directory itself, into a new ZIP file. An existing ZIP file gets replaced.
     *
     * @param filter Decides what gets packed. Gets the path of every file and directory inside the directory.
     * @param progress Counts the packed bytes. The total size gets added automatically. Cancelling throws a {@link java.util.concurrent.CancellationException}, and an existing ZIP file stays as it
     *                 was.
     */
    public static void zipContent(@NotNull Path directory, @NotNull Path zipFile, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress) throws IOException {
        zip(Map.of("", directory), zipFile, filter, progress);
    }

    /**
     * @param basePath The path of the source in the ZIP file. Empty if only the content of the source directory should get packed.
     */
    private static void collectFiles(@NotNull String basePath, @NotNull Path source, @NotNull Path zipFile, @Nullable Predicate<Path> filter, @Nullable FileTaskProgress progress, @NotNull List<PackedFile> files) throws IOException {
        Path root = FilePrimitives.resolveLink(source);
        Predicate<Path> rootFilter = FileTreeOperations.translateFilter(source, root, filter);
        String rootName = normalizeEntryName(basePath);
        if (rootName.endsWith("/")) rootName = rootName.substring(0, rootName.length() - 1);
        BasicFileAttributes rootAttributes = FilePrimitives.readAttributes(root);
        if (!rootAttributes.isDirectory()) {
            if (rootName.isEmpty()) throw new ZipException("A file needs a name in the ZIP file: " + source);
            files.add(new PackedFile(rootName, root, rootAttributes.lastModifiedTime(), rootAttributes.size()));
            return;
        }
        String namePrefix = rootName.isEmpty() ? "" : (rootName + "/");
        Path existingZip = Files.exists(zipFile) ? FilePrimitives.resolveLink(zipFile) : null;
        Files.walkFileTree(root, new SimpleFileVisitor<>() {

            @Override
            public @NotNull FileVisitResult preVisitDirectory(@NotNull Path dir, @NotNull BasicFileAttributes attributes) {
                if (progress != null) progress.throwIfCancelled();
                if (dir.equals(root)) {
                    if (!namePrefix.isEmpty()) files.add(new PackedFile(namePrefix, null, attributes.lastModifiedTime(), 0L));
                    return FileVisitResult.CONTINUE;
                }
                if (FilePrimitives.isTempPath(dir) || FilePrimitives.isJunction(dir, attributes) || ((rootFilter != null) && !rootFilter.test(dir))) return FileVisitResult.SKIP_SUBTREE;
                files.add(new PackedFile(this.toEntryName(dir) + "/", null, attributes.lastModifiedTime(), 0L));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public @NotNull FileVisitResult visitFile(@NotNull Path file, @NotNull BasicFileAttributes attributes) throws IOException {
                if (progress != null) progress.throwIfCancelled();
                if (!FilePrimitives.isRealFile(file, attributes) || ((rootFilter != null) && !rootFilter.test(file))) return FileVisitResult.CONTINUE;
                // Files that get written right now can disappear at any moment
                if (FilePrimitives.isTempPath(file)) return FileVisitResult.CONTINUE;
                // If the ZIP file is in the packed directory, its old version must not end up in the new one
                if ((existingZip != null) && PathUtils.getFileName(file).equalsIgnoreCase(PathUtils.getFileName(existingZip)) && Files.isSameFile(file, existingZip)) return FileVisitResult.CONTINUE;
                files.add(new PackedFile(this.toEntryName(file), file, attributes.lastModifiedTime(), attributes.size()));
                return FileVisitResult.CONTINUE;
            }

            @NotNull
            private String toEntryName(@NotNull Path path) {
                return namePrefix + PathUtils.toPortableString(root.relativize(path));
            }

        });
    }

    private static void writeZip(@NotNull List<PackedFile> files, @NotNull Path zipFile, @Nullable FileTaskProgress progress) throws IOException {
        if (progress != null) progress.addTotalBytes(files.stream().mapToLong(PackedFile::size).sum());
        FileUtils.write(zipFile, out -> {
            try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
                for (PackedFile file : files) {
                    if (progress != null) progress.throwIfCancelled();
                    ZipEntry entry = new ZipEntry(file.entryName());
                    entry.setLastModifiedTime(file.lastModified());
                    zip.setLevel(PathUtils.hasExtension(file.entryName(), COMPRESSED_EXTENSIONS) ? Deflater.NO_COMPRESSION : Deflater.DEFAULT_COMPRESSION);
                    zip.putNextEntry(entry);
                    if (file.path() != null) {
                        try (InputStream in = Files.newInputStream(file.path())) {
                            FileUtils.transfer(in, zip, progress);
                        }
                    }
                    zip.closeEntry();
                }
            }
        });
    }

    // ---------------------------------------- Unpacking ----------------------------------------

    /**
     * Unpacks a ZIP file. Permanently replaces files that exist already, and everything else in the target directory stays.
     *
     * <p><b>Only use this for ZIP files that you trust</b>, like the ones of your own mod, because it has no size limit. A tiny ZIP file can have enough content to fill the whole drive. For all
     * others, there is {@link #unzip(Path, Path, FileConflictStrategy, Predicate, long, FileTaskProgress)}.</p>
     *
     * @param targetDirectory Gets created if it doesn't exist.
     */
    public static void unzip(@NotNull Path zipFile, @NotNull Path targetDirectory) throws IOException {
        unzip(zipFile, targetDirectory, FileConflictStrategy.OVERWRITE, null, Long.MAX_VALUE, null);
    }

    /**
     * Unpacks a ZIP file. Creates the target directory if it doesn't exist.<br>
     * Looks for dangerous entries and conflicts with existing files before it writes the first file. But if something fails later, for example because of damaged files, or if it gets cancelled, the
     * files that got unpacked so far stay, and files that got replaced are gone.
     *
     * <p>Nothing gets written outside of the target directory, but everything in it can get replaced, and programs get unpacked as well. So for ZIP files from untrusted sources, set a size limit and
     * check all names before, see {@link ZipUtils}.</p>
     *
     * @param conflicts What to do with files that exist already.
     * @param filter Decides what gets unpacked. Gets the full path of every entry, like {@code textures/image.png}. Paths of directories end with a {@code /}. The paths can still have {@code .} and
     *               {@code ..} in them, so a check like {@code startsWith("mods/")} doesn't keep files out of a directory. Check names before calling this and not in the filter, because a
     *               {@link SecurityException} from it gets turned into a {@link ZipException}.
     * @param maxBytes How many bytes all unpacked files can have together. Every file and directory counts as 1 KB more than its size, so countless empty files can't get around the limit. Small ZIP
     *                 files can have gigantic content, so always set a limit for files from untrusted sources.
     * @param progress Counts the unpacked bytes. The total size gets added automatically. Cancelling throws a {@link java.util.concurrent.CancellationException}.
     * @throws ZipException If the file is damaged or no ZIP file, has entries that lead out of the target directory, or its content is bigger than allowed or doesn't fit on the drive. Also if multiple
     *                      files would end up at the same path, for example because their names only differ in upper and lower case and the drive can't keep them apart. Only
     *                      {@link FileConflictStrategy#RENAME} accepts that, because it gives them different names.
     * @throws FileAlreadyExistsException If a file exists already and the conflict strategy is {@link FileConflictStrategy#FAIL}, if a file is in the way of a directory, or if a directory is in the way
     *                                    of a file and the strategy is neither {@link FileConflictStrategy#SKIP} nor {@link FileConflictStrategy#RENAME}.
     */
    public static void unzip(@NotNull Path zipFile, @NotNull Path targetDirectory, @NotNull FileConflictStrategy conflicts, @Nullable Predicate<String> filter, long maxBytes, @Nullable FileTaskProgress progress) throws IOException {
        try (ZipFile zip = open(zipFile)) {
            FileUtils.createDirectory(targetDirectory);
            ConfinedPathResolver resolver = ConfinedPathResolver.create(targetDirectory);
            ConfinedPathResolver.ResolvedPath root = resolver.resolve(resolver.rootPath());
            List<UnpackedFile> files = new ArrayList<>();
            Set<Path> checkedDirectories = new HashSet<>();
            // RENAME gives files different names if they would end up at the same path
            SamePathCheck samePathCheck = (conflicts != FileConflictStrategy.RENAME) ? new SamePathCheck(zipFile, root.path()) : null;
            long totalSize = 0L;
            // A ZIP file can have multiple files with the same name, for example after updating a file in it. Only the last one counts, and it is the only one Java can read.
            for (String name : zip.stream().map(ZipEntry::getName).collect(Collectors.toCollection(LinkedHashSet::new))) {
                ZipEntry entry = zip.getEntry(name);
                String entryName = normalizeEntryName(name);
                if (entryName.isEmpty() || ((filter != null) && !filter.test(entryName))) continue;
                ConfinedPathResolver.ResolvedPath target = resolveEntry(root, entryName);
                if (target == null) continue;
                // Some old programs end directories with a backslash, which Java doesn't see as directory
                boolean directory = entryName.endsWith("/");
                requireDirectory(directory ? target.path() : target.path().getParent(), checkedDirectories);
                if (!directory) {
                    if (FilePrimitives.resolveConflict(target.path(), false, false, conflicts) == null) continue;
                    totalSize = LongMath.saturatedAdd(totalSize, Math.max(0L, entry.getSize()));
                }
                if (samePathCheck != null) samePathCheck.add(target.path(), directory);
                files.add(new UnpackedFile(entry, directory, target));
            }
            if (progress != null) progress.addTotalBytes(totalSize);
            long overhead = files.size() * ENTRY_OVERHEAD_BYTES;
            totalSize = LongMath.saturatedAdd(totalSize, overhead);
            long usableSpace = FileUtils.getUsableSpace(targetDirectory);
            if (totalSize > maxBytes) throw new ZipException("The content of the ZIP file is bigger than the allowed " + FileUtils.formatSize(maxBytes) + ": " + zipFile);
            if (totalSize > usableSpace) throw new ZipException("The content of the ZIP file needs " + FileUtils.formatSize(totalSize) + ", but only " + FileUtils.formatSize(usableSpace) + " are free: " + zipFile);
            // Not earlier, because this can create temporary files on the drive
            if (samePathCheck != null) samePathCheck.run(progress);
            // The sizes in a ZIP file can be wrong on purpose, so the real sizes have to get checked as well
            SizeLimit sizeLimit = new SizeLimit(Math.min(maxBytes, usableSpace) - overhead);
            // If a file has the same name as a directory, only the file can get another name, so the directory has to be there first
            if (conflicts == FileConflictStrategy.RENAME) {
                for (UnpackedFile file : files) FileUtils.createDirectory(file.directory() ? file.target().revalidate() : file.target().revalidate().getParent());
            }
            for (UnpackedFile file : files) {
                if (progress != null) progress.throwIfCancelled();
                unpack(zip, file, conflicts, sizeLimit, progress);
            }
        } catch (SecurityException ex) {
            throw zipException("The ZIP file has entries that lead out of the target directory: " + zipFile, ex);
        }
    }

    private static void unpack(@NotNull ZipFile zip, @NotNull UnpackedFile file, @NotNull FileConflictStrategy conflicts, @NotNull SizeLimit sizeLimit, @Nullable FileTaskProgress progress) throws IOException {
        ZipEntry entry = file.entry();
        Path path = file.target().revalidate();
        if (file.directory()) {
            FileUtils.createDirectory(path);
            return;
        }
        FileUtils.createParentDirectories(path);
        FilePrimitives.place(path, conflicts, tempPath -> {
            try (InputStream in = new EntryInputStream(zip.getInputStream(entry), entry, sizeLimit); OutputStream out = Files.newOutputStream(tempPath, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                FileUtils.transfer(in, out, progress);
            }
            FilePrimitives.setLastModifiedQuietly(tempPath, entry.getLastModifiedTime());
        });
    }

    /**
     * Makes sure that no file is in the way of a directory.
     *
     * @param checkedDirectories Remembers what got checked already, because most entries are in the same few directories.
     */
    private static void requireDirectory(@NotNull Path directory, @NotNull Set<Path> checkedDirectories) throws IOException {
        if (!checkedDirectories.add(directory)) return;
        Path existing = ConfinedPathResolver.findExistingAncestor(directory);
        if (!Files.isDirectory(existing)) throw new FileAlreadyExistsException(existing.toString(), null, "There is a file in the way of a directory");
    }

    /**
     * @return Where the entry should end up, or NULL if it is the target directory itself, like {@code ./}.
     */
    @Nullable
    private static ConfinedPathResolver.ResolvedPath resolveEntry(@NotNull ConfinedPathResolver.ResolvedPath root, @NotNull String entryName) throws IOException {
        try {
            return root.path().resolve(entryName).normalize().equals(root.path()) ? null : root.resolveRelativeChild(entryName);
        } catch (InvalidPathException ex) {
            throw zipException("The ZIP file has an entry with a name that isn't possible on this system: " + entryName, ex);
        }
    }

    // ---------------------------------------- Reading ----------------------------------------

    /**
     * Reads what is in a ZIP file, without unpacking anything.
     *
     * <p>The names and sizes come from the ZIP file without any checks. Names can have {@code ..} in them or be complete paths, so never use them as a path on the drive without
     * {@link PathUtils#resolveInside(Path, String)} or a {@link UserPathResolver}.</p>
     *
     * @return A mutable list with all files and directories in the ZIP file, with their names, sizes and modification times.
     */
    @NotNull
    public static List<ZipEntry> listEntries(@NotNull Path zipFile) throws IOException {
        try (ZipFile zip = open(zipFile)) {
            return new ArrayList<>(Collections.list(zip.entries()));
        }
    }

    /**
     * Reads a single file out of the ZIP file, without unpacking the rest. Opens the ZIP file again with every call, so use a {@link ReleasableZipFile} to read many files.
     *
     * @param entryName The full path of the file in the ZIP file, like {@code textures/image.png}.
     * @param maxBytes How many bytes the unpacked file can have.
     * @return The content, or NULL if the ZIP file has no such file.
     * @throws IOException If the ZIP file can't get read, the file in it is damaged, or the unpacked file has more bytes than allowed.
     */
    public static byte @Nullable [] readEntry(@NotNull Path zipFile, @NotNull String entryName, long maxBytes) throws IOException {
        try (ZipFile zip = open(zipFile)) {
            ZipEntry entry = findEntry(zip, entryName);
            if ((entry == null) || entry.isDirectory()) return null;
            try (InputStream in = new EntryInputStream(zip.getInputStream(entry), entry, new SizeLimit(Long.MAX_VALUE))) {
                return FileUtils.readBytes(in, maxBytes);
            }
        }
    }

    /**
     * Reads a single text file out of the ZIP file, with the same encodings as {@link FileUtils#readText(Path)}. Opens the ZIP file again with every call, so use a {@link ReleasableZipFile} to read
     * many files.
     *
     * @param entryName The full path of the file in the ZIP file, like {@code texts/readme.txt}.
     * @param maxBytes How many bytes the unpacked file can have.
     * @return The text, or NULL if the ZIP file has no such file.
     * @throws IOException If the ZIP file can't get read, the file in it is damaged, or the unpacked file has more bytes than allowed.
     */
    @Nullable
    public static String readEntryAsText(@NotNull Path zipFile, @NotNull String entryName, long maxBytes) throws IOException {
        byte[] content = readEntry(zipFile, entryName, maxBytes);
        return (content != null) ? FileUtils.decodeText(content) : null;
    }

    /**
     * @return How many bytes all files have together after unpacking them. Relies on what the ZIP file says about itself, which can be wrong on purpose. So this is only an estimate, for example for a
     *         dialog, and never replaces the size limit when unpacking.
     */
    public static long getUnpackedSize(@NotNull Path zipFile) throws IOException {
        long size = 0L;
        for (ZipEntry entry : listEntries(zipFile)) {
            size = LongMath.saturatedAdd(size, Math.max(0L, entry.getSize()));
        }
        return size;
    }

    // ---------------------------------------- Helpers ----------------------------------------

    @NotNull
    static ZipFile open(@NotNull Path zipFile) throws IOException {
        if (!Files.exists(zipFile)) throw new NoSuchFileException(zipFile.toString());
        try {
            return new ZipFile(zipFile.toFile(), StandardCharsets.UTF_8);
        } catch (ZipException ex) {
            // Java refuses to open files with names that are no valid UTF-8, and doesn't tell if that is the reason
            try {
                return new ZipFile(zipFile.toFile(), LEGACY_CHARSET);
            } catch (ZipException ignored) {
                throw ex;
            }
        }
    }

    @Nullable
    private static ZipEntry findEntry(@NotNull ZipFile zip, @NotNull String entryName) {
        ZipEntry entry = zip.getEntry(entryName);
        if (entry != null) return entry;
        // The names in the ZIP file can have other separators
        String normalizedName = normalizeEntryName(entryName);
        return zip.stream().filter(other -> normalizeEntryName(other.getName()).equals(normalizedName)).findFirst().orElse(null);
    }

    /**
     * Old programs write backslashes, and some write absolute paths. Those are meant to be relative to the target directory.
     */
    @NotNull
    private static String normalizeEntryName(@NotNull String entryName) {
        String name = PathUtils.normalizeSeparators(entryName);
        int start = 0;
        while ((start < name.length()) && (name.charAt(start) == '/')) start++;
        return name.substring(start);
    }

    @NotNull
    private static ZipException zipException(@NotNull String message, @NotNull Throwable cause) {
        ZipException exception = new ZipException(message);
        exception.initCause(cause);
        return exception;
    }

    /**
     * @param path NULL for directories.
     */
    private record PackedFile(@NotNull String entryName, @Nullable Path path, @NotNull FileTime lastModified, long size) {
    }

    private record UnpackedFile(@NotNull ZipEntry entry, boolean directory, @NotNull ConfinedPathResolver.ResolvedPath target) {
    }

    /**
     * Counts the unpacked bytes of all files together.
     */
    static final class SizeLimit {

        private long remainingBytes;

        SizeLimit(long maxBytes) {
            this.remainingBytes = maxBytes;
        }

        private void consume(long bytes) throws ZipException {
            this.remainingBytes -= bytes;
            if (this.remainingBytes < 0L) throw new ZipException("The content of the ZIP file is bigger than allowed");
        }

    }

    /**
     * Enforces the size limit and fails at the end if the content is damaged. {@link ZipFile} doesn't check that on its own.
     */
    static final class EntryInputStream extends FilterInputStream {

        private final ZipEntry entry;
        private final SizeLimit limit;
        private final CRC32 checksum = new CRC32();
        private long size = 0L;

        EntryInputStream(@NotNull InputStream in, @NotNull ZipEntry entry, @NotNull SizeLimit limit) {
            super(in);
            this.entry = entry;
            this.limit = limit;
        }

        @Override
        public int read() throws IOException {
            byte[] value = new byte[1];
            return (this.read(value, 0, 1) == -1) ? -1 : (value[0] & 0xFF);
        }

        @Override
        public int read(byte @NotNull [] buffer, int offset, int length) throws IOException {
            int read;
            try {
                read = super.read(buffer, offset, length);
            } catch (EOFException ex) {
                throw zipException("A file in the ZIP file is incomplete: " + this.entry.getName(), ex);
            }
            if (read > 0) {
                this.limit.consume(read);
                this.checksum.update(buffer, offset, read);
                this.size += read;
            } else if (read == -1) {
                boolean complete = (this.entry.getSize() == -1L) || (this.entry.getSize() == this.size);
                boolean intact = (this.entry.getCrc() == -1L) || (this.entry.getCrc() == this.checksum.getValue());
                if (!complete || !intact) throw new ZipException("A file in the ZIP file is damaged: " + this.entry.getName());
            }
            return read;
        }

        /**
         * Has to unpack the skipped part as well, because it is part of the checksum.
         */
        @Override
        public long skip(long count) throws IOException {
            byte[] buffer = new byte[(int) Math.clamp(count, 0L, FileUtils.BUFFER_SIZE)];
            long skipped = 0L;
            while (skipped < count) {
                int read = this.read(buffer, 0, (int) Math.min(buffer.length, count - skipped));
                if (read == -1) break;
                skipped += read;
            }
            return skipped;
        }

    }

}
