package de.keksuccino.persephone.file;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystem;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipOutputStream;

import static de.keksuccino.persephone.file.FileTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class ZipUtilsTest {

    @TempDir
    Path directory;
    private Path source;
    private Path target;
    private Path zipFile;

    @BeforeEach
    void createSource() throws Exception {
        this.source = this.directory.resolve("source");
        this.target = this.directory.resolve("target");
        this.zipFile = this.directory.resolve("zips/test.zip");
        writeFile(this.source.resolve("a.txt"), "a".repeat(1000));
        writeFile(this.source.resolve("sub/Grüße.png"), "image");
        Files.createDirectories(this.source.resolve("empty"));
    }

    @Test
    void packsAndUnpacksCompleteDirectories() throws Exception {
        FileTime time = FileTime.fromMillis(1_600_000_000_000L);
        Files.setLastModifiedTime(this.source.resolve("a.txt"), time);
        FileTaskProgress progress = new FileTaskProgress();
        ZipUtils.zip(List.of(this.source, this.source.resolve("a.txt")), this.zipFile, null, progress);
        assertEquals(List.of("a.txt", "source/", "source/a.txt", "source/empty/", "source/sub/", "source/sub/Grüße.png"), entryNames());
        assertEquals(2005L, progress.getProcessedBytes());
        assertEquals(2005L, ZipUtils.getUnpackedSize(this.zipFile));
        assertTrue(Files.size(this.zipFile) < 2000L);

        FileTaskProgress unzipProgress = new FileTaskProgress();
        ZipUtils.unzip(this.zipFile, this.target, FileConflictStrategy.FAIL, null, 2005L + (6L * 1024L), unzipProgress);
        assertEquals(tree(this.source), tree(this.target.resolve("source")));
        assertTrue(FileUtils.hasSameContent(this.source.resolve("sub/Grüße.png"), this.target.resolve("source/sub/Grüße.png")));
        assertEquals(time, Files.getLastModifiedTime(this.target.resolve("a.txt")));
        assertEquals(1.0F, unzipProgress.getProgress());
    }

    @Test
    void packsOnlyTheContentOrChosenPaths() throws Exception {
        ZipUtils.zipContent(this.source, this.zipFile, path -> !path.endsWith("sub"), null);
        assertEquals(List.of("a.txt", "empty/"), entryNames());
        Map<String, Path> sources = new LinkedHashMap<>();
        sources.put("texts/renamed.txt", this.source.resolve("a.txt"));
        sources.put("images\\", this.source.resolve("sub"));
        ZipUtils.zip(sources, this.zipFile, null, null);
        assertEquals(List.of("images/", "images/Grüße.png", "texts/renamed.txt"), entryNames());
    }

    @Test
    void leavesOutLinksAndTheZipFileItself() throws Exception {
        this.zipFile = this.source.resolve("backup.zip");
        writeFile(FilePrimitives.createTempPath(this.zipFile), "gets written right now");
        createLinkOrSkip(this.source.resolve("link.txt"), this.source.resolve("a.txt"));
        ZipUtils.zipContent(this.source, this.zipFile);
        ZipUtils.zipContent(this.source, this.zipFile);
        assertEquals(List.of("a.txt", "empty/", "sub/", "sub/Grüße.png"), entryNames());
    }

    @Test
    void failedPackingKeepsTheOldZipFile() throws Exception {
        ZipUtils.zip(this.source, this.zipFile);
        byte[] before = Files.readAllBytes(this.zipFile);
        FileTaskProgress progress = new FileTaskProgress();
        // Cancels while collecting the files, so writing stops before the first one
        assertThrows(CancellationException.class, () -> ZipUtils.zip(Map.of("x", this.source), this.zipFile, path -> {
            if (path.endsWith("a.txt")) progress.requestCancel();
            return true;
        }, progress));
        assertThrows(ZipException.class, () -> ZipUtils.zip(List.of(this.source.resolve("a.txt"), this.source.resolve("a.txt")), this.zipFile, null, null));
        assertThrows(NoSuchFileException.class, () -> ZipUtils.zip(this.directory.resolve("missing"), this.zipFile));
        assertArrayEquals(before, Files.readAllBytes(this.zipFile));
        assertEquals(List.of("test.zip"), tree(this.zipFile.getParent()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"../escaped.txt", "a/../../escaped.txt", "..\\escaped.txt", "C:/escaped.txt", "nul\0.txt"})
    void blocksDangerousEntriesBeforeWritingAnything(String entryName) throws Exception {
        createZip(StandardCharsets.UTF_8, "harmless.txt", entryName);
        assertThrows(ZipException.class, () -> ZipUtils.unzip(this.zipFile, this.target));
        assertEquals(List.of(), tree(this.target));
        assertFalse(Files.exists(this.directory.resolve("escaped.txt")));
    }

    @Test
    void neverWritesThroughLinksThatLeadOutOfTheTarget() throws Exception {
        Path outside = Files.createDirectory(this.directory.resolve("outside"));
        Files.createDirectory(this.target);
        createLinkOrSkip(this.target.resolve("link"), outside);
        createZip(StandardCharsets.UTF_8, "link/file.txt");
        assertThrows(ZipException.class, () -> ZipUtils.unzip(this.zipFile, this.target));
        assertEquals(List.of(), tree(outside));
    }

    @Test
    void acceptsUnusualButHarmlessEntries() throws Exception {
        createZip(StandardCharsets.UTF_8, "./", "/absolute.txt", "windows\\", "windows\\path.txt", "a/../normal.txt");
        ZipUtils.unzip(this.zipFile, this.target);
        assertEquals("windows\\path.txt", ZipUtils.readEntryAsText(this.zipFile, "windows/path.txt", 100L));
        assertEquals(List.of("absolute.txt", "normal.txt", "windows/", "windows/path.txt"), tree(this.target));
    }

    @Test
    void readsNamesOfOldWindowsZipFiles() throws Exception {
        createZip(Charset.forName("IBM437"), "Grüße.txt");
        assertEquals(List.of("Grüße.txt"), entryNames());
    }

    @Test
    void enforcesTheSizeLimit() throws Exception {
        ZipUtils.zip(this.source, this.zipFile);
        assertThrows(ZipException.class, () -> ZipUtils.unzip(this.zipFile, this.target, FileConflictStrategy.OVERWRITE, null, 1004L + (5L * 1024L), null));
        // Empty files and directories count as well
        assertThrows(ZipException.class, () -> ZipUtils.unzip(this.zipFile, this.target, FileConflictStrategy.OVERWRITE, name -> name.endsWith("/"), 1L, null));
        assertEquals(List.of(), tree(this.target));
        ZipUtils.unzip(this.zipFile, this.target, FileConflictStrategy.OVERWRITE, name -> !name.endsWith(".txt"), 5L + (4L * 1024L), null);
        assertEquals(List.of("source/", "source/empty/", "source/sub/", "source/sub/Grüße.png"), tree(this.target));
    }

    @Test
    void enforcesTheSizeLimitForZipFilesThatLieAboutTheirSize() throws Exception {
        ZipUtils.zip(this.source.resolve("a.txt"), this.zipFile);
        // The unpacked size is 24 bytes after the start of the entry in the directory at the end of the file
        byte[] bytes = Files.readAllBytes(this.zipFile);
        int entryStart = new String(bytes, StandardCharsets.ISO_8859_1).lastIndexOf("PK\u0001\u0002");
        bytes[entryStart + 24] = 1;
        bytes[entryStart + 25] = 0;
        Files.write(this.zipFile, bytes);
        assertEquals(1L, ZipUtils.getUnpackedSize(this.zipFile));
        assertThrows(IOException.class, () -> ZipUtils.unzip(this.zipFile, this.target, FileConflictStrategy.OVERWRITE, null, 500L + 1024L, null));
        assertEquals(List.of(), tree(this.target));
    }

    @Test
    void damagedFilesNeverReplaceGoodOnes() throws Exception {
        createZip(StandardCharsets.UTF_8, "file.txt");
        // Breaks the checksum in the directory at the end of the file, which is 16 bytes after the start of the entry
        byte[] bytes = Files.readAllBytes(this.zipFile);
        bytes[new String(bytes, StandardCharsets.ISO_8859_1).lastIndexOf("PK\u0001\u0002") + 16]++;
        Files.write(this.zipFile, bytes);
        writeFile(this.target.resolve("file.txt"), "good");
        assertThrows(ZipException.class, () -> ZipUtils.unzip(this.zipFile, this.target));
        assertThrows(ZipException.class, () -> ZipUtils.readEntry(this.zipFile, "file.txt", 100L));
        assertEquals("good", Files.readString(this.target.resolve("file.txt")));
        assertEquals(List.of("file.txt"), tree(this.target));
    }

    @Test
    void onlyTheLastFileWithTheSameNameCounts() throws Exception {
        createZip(StandardCharsets.UTF_8, "file1.txt", "file2.txt");
        // Java can't create such files, so this renames the second one in both places where a ZIP file has the name
        String content = new String(Files.readAllBytes(this.zipFile), StandardCharsets.ISO_8859_1);
        int data = content.indexOf("file2.txt", content.indexOf("file2.txt") - 1);
        content = content.substring(0, data) + "file1.txt" + content.substring(data + 9);
        int entry = content.lastIndexOf("file2.txt");
        content = content.substring(0, entry) + "file1.txt" + content.substring(entry + 9);
        Files.write(this.zipFile, content.getBytes(StandardCharsets.ISO_8859_1));
        assertEquals(List.of("file1.txt", "file1.txt"), entryNames());
        ZipUtils.unzip(this.zipFile, this.target, FileConflictStrategy.FAIL, null, Long.MAX_VALUE, null);
        assertEquals(List.of("file1.txt"), tree(this.target));
        assertEquals("file2.txt", Files.readString(this.target.resolve("file1.txt")));
    }

    /**
     * Either all files are there afterwards, or nothing gets written. Which of both depends on the drive, but a ZIP file system keeps all different names apart.
     *
     * @param same If the names are the same on every drive.
     */
    @ParameterizedTest
    @CsvSource({
            "Readme.txt, readme.txt, false", "Sub/file.txt, sub/file.txt, false", "docs/file.txt, Docs, false", "Maße.txt, MASSE.txt, false", "ΟΔΟΣ.txt, οδος.txt, false", "\u00E9.txt, e\u0301.txt, false", "file.txt, file.txt., false", "file.txt, fi\u200Dle.txt, false",
            "file.txt, /file.txt, true", "docs, docs/file.txt, true", "docs/, docs, true", "real/file.txt, link/file.txt, true"
    })
    void filesWithSimilarNamesNeverGetLost(String first, String second, boolean same) throws Exception {
        boolean links = second.startsWith("link");
        try (FileSystem caseSensitive = createCaseSensitiveDrive(this.directory.resolve("drive.zip"))) {
            for (Path drive : List.of(this.target, caseSensitive.getPath("/"))) {
                if (links && (drive != this.target)) continue;
                for (String[] names : new String[][]{{first, second}, {second, first}}) {
                    for (FileConflictStrategy conflicts : List.of(FileConflictStrategy.OVERWRITE, FileConflictStrategy.SKIP, FileConflictStrategy.FAIL)) {
                        createZip(StandardCharsets.UTF_8, names);
                        Path target = Files.createDirectories(drive.resolve(conflicts + "_" + names[0].equals(first)));
                        if (links) createLinkOrSkip(target.resolve("link"), Files.createDirectory(target.resolve("real")));
                        List<String> before = tree(target);
                        try {
                            ZipUtils.unzip(this.zipFile, target, conflicts, null, Long.MAX_VALUE, null);
                            assertFalse(same);
                            for (String name : names) assertEquals(name, Files.readString(target.resolve(name)));
                            assertEquals(names.length, tree(target).stream().filter(path -> !path.endsWith("/")).count());
                        } catch (ZipException ex) {
                            assertTrue(same || (drive == this.target), ex.toString());
                            assertEquals(before, tree(target));
                        }
                    }
                }
            }
        }
    }

    @Test
    void differentFilesInTheSameDirectoriesNeverCountAsTheSame() throws Exception {
        createZip(StandardCharsets.UTF_8, "Docs/a.txt", "docs/b.txt", "Docs/", "docs/", "docs/sub/a.txt");
        ZipUtils.unzip(this.zipFile, this.target);
        assertEquals("docs/b.txt", Files.readString(this.target.resolve("docs/b.txt")));
        assertEquals("docs/sub/a.txt", Files.readString(this.target.resolve("docs/sub/a.txt")));
        assertEquals("Docs/a.txt", Files.readString(this.target.resolve("Docs/a.txt")));
    }

    @Test
    void renamingKeepsFilesWithTheSamePath() throws Exception {
        // The file gets the other name, no matter if it comes before or after the directory
        createZip(StandardCharsets.UTF_8, "Readme.txt", "readme.txt", "/readme.txt", "a", "a/file.txt", "b/file.txt", "b", "c", "c/");
        ZipUtils.unzip(this.zipFile, this.target, FileConflictStrategy.RENAME, null, Long.MAX_VALUE, null);
        Set<String> contents = new HashSet<>();
        for (String name : tree(this.target)) {
            if (!name.endsWith("/")) contents.add(Files.readString(this.target.resolve(name)));
        }
        assertEquals(Set.of("Readme.txt", "readme.txt", "/readme.txt", "a", "a/file.txt", "b/file.txt", "b", "c"), contents);
    }

    @Test
    void noticesFilesAndDirectoriesInTheWayBeforeWritingAnything() throws Exception {
        createZip(StandardCharsets.UTF_8, "first.txt", "blocked/file.txt");
        writeFile(this.target.resolve("blocked"), "file");
        assertThrows(FileAlreadyExistsException.class, () -> ZipUtils.unzip(this.zipFile, this.target));
        createZip(StandardCharsets.UTF_8, "first.txt", "directory");
        writeFile(this.target.resolve("directory/file.txt"), "file");
        assertThrows(FileAlreadyExistsException.class, () -> ZipUtils.unzip(this.zipFile, this.target));
        assertEquals(List.of("blocked", "directory/", "directory/file.txt"), tree(this.target));
    }

    @Test
    void unpackConflictsFollowTheStrategy() throws Exception {
        createZip(StandardCharsets.UTF_8, "first.txt", "file.txt");
        for (FileConflictStrategy conflicts : FileConflictStrategy.values()) {
            Path target = this.directory.resolve(conflicts.name());
            writeFile(target.resolve("file.txt"), "old");
            if (conflicts == FileConflictStrategy.FAIL) {
                assertThrows(FileAlreadyExistsException.class, () -> ZipUtils.unzip(this.zipFile, target, conflicts, null, Long.MAX_VALUE, null));
            } else {
                ZipUtils.unzip(this.zipFile, target, conflicts, null, Long.MAX_VALUE, null);
            }
            assertEquals((conflicts == FileConflictStrategy.OVERWRITE) ? "file.txt" : "old", Files.readString(target.resolve("file.txt")));
            assertEquals(conflicts != FileConflictStrategy.FAIL, Files.exists(target.resolve("first.txt")));
            assertEquals(conflicts == FileConflictStrategy.RENAME, Files.exists(target.resolve("file_1.txt")));
        }
    }

    @Test
    void readsSingleEntries() throws Exception {
        ZipUtils.zip(this.source, this.zipFile);
        assertEquals("image", ZipUtils.readEntryAsText(this.zipFile, "source/sub/Grüße.png", 5L));
        assertNull(ZipUtils.readEntry(this.zipFile, "missing.txt", 5L));
        assertNull(ZipUtils.readEntry(this.zipFile, "source/empty/", 5L));
        assertThrows(IOException.class, () -> ZipUtils.readEntry(this.zipFile, "source/a.txt", 999L));
        assertThrows(NoSuchFileException.class, () -> ZipUtils.listEntries(this.directory.resolve("missing.zip")));
        assertThrows(ZipException.class, () -> ZipUtils.listEntries(this.source.resolve("a.txt")));
    }

    private List<String> entryNames() throws IOException {
        return ZipUtils.listEntries(this.zipFile).stream().map(ZipEntry::getName).sorted().toList();
    }

    /**
     * Every file has its own name as content.
     */
    private void createZip(Charset charset, String... entryNames) throws IOException {
        Files.createDirectories(this.zipFile.getParent());
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(this.zipFile), charset)) {
            for (String entryName : entryNames) {
                zip.putNextEntry(new ZipEntry(entryName));
                if (!entryName.endsWith("/")) zip.write(entryName.getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
    }

}
