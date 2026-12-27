package de.keksuccino.persephone.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.concurrent.CancellationException;

import static de.keksuccino.persephone.file.FileTestSupport.*;
import static org.junit.jupiter.api.Assertions.*;

class FileUtilsTest {

    @TempDir
    Path directory;

    @Test
    void readsTextInAllEncodingsOfWindowsEditorsAndNeverFailsOnBrokenCharacters() throws Exception {
        Path file = this.directory.resolve("text.txt");
        assertEquals("Grüße", FileUtils.readText(Files.write(file, "Grüße".getBytes(StandardCharsets.UTF_8))));
        assertEquals("Grüße", FileUtils.readText(Files.write(file, "\uFEFFGrüße".getBytes(StandardCharsets.UTF_8))));
        assertEquals("Grüße", FileUtils.readText(Files.write(file, "\uFEFFGrüße".getBytes(StandardCharsets.UTF_16LE))));
        assertEquals("Grüße", FileUtils.readText(Files.write(file, "\uFEFFGrüße".getBytes(StandardCharsets.UTF_16BE))));
        assertEquals("Gr\uFFFD\uFFFDe", FileUtils.readText(Files.write(file, "Grüße".getBytes(StandardCharsets.ISO_8859_1))));
    }

    @Test
    void readsLinesWithAnyLineBreak() throws Exception {
        List<String> lines = FileUtils.readLines(writeFile(this.directory.resolve("lines.txt"), "a\nb\r\n\nc\r"));
        assertEquals(List.of("a", "b", "", "c"), lines);
        lines.add("lists are mutable");
        assertEquals(List.of(), FileUtils.readLines(new ByteArrayInputStream(new byte[0])));
    }

    @Test
    void usesFallbacksOnlyWhenAFileCanNotGetRead() throws Exception {
        Path empty = Files.createFile(this.directory.resolve("empty.txt"));
        assertEquals("", FileUtils.readTextOrDefault(empty, "fallback"));
        assertEquals("fallback", FileUtils.readTextOrDefault(this.directory.resolve("missing.txt"), "fallback"));
        assertEquals(List.of("fallback"), FileUtils.readLinesOrDefault(this.directory, List.of("fallback")));
        assertNull(FileUtils.readBytesOrDefault(this.directory.resolve("missing.txt"), null));
        assertThrows(NoSuchFileException.class, () -> FileUtils.readText(this.directory.resolve("missing.txt")));
    }

    @Test
    void refusesToReadMoreThanTheAllowedBytes() throws Exception {
        Path file = writeFile(this.directory.resolve("file.txt"), "12345");
        assertEquals("12345", FileUtils.readText(file, 5L));
        assertEquals("12345", FileUtils.readText(file, Long.MAX_VALUE));
        assertThrows(IOException.class, () -> FileUtils.readText(file, 4L));
        assertThrows(IOException.class, () -> FileUtils.readLines(file, 4L));
    }

    @Test
    void writesIntoMissingDirectoriesAndReplacesOldContent() throws Exception {
        Path file = this.directory.resolve("a/b/file.txt");
        FileUtils.writeText(file, "a much longer first version");
        FileUtils.writeLines(file, List.of("Grüße", "zwei"));
        assertEquals("Grüße\nzwei\n", Files.readString(file));
        FileUtils.appendText(file, "drei");
        FileUtils.appendLines(this.directory.resolve("c/new.txt"), List.of("new"));
        assertEquals("Grüße\nzwei\ndrei", Files.readString(file));
        assertEquals("new\n", Files.readString(this.directory.resolve("c/new.txt")));
        assertEquals(List.of("a/", "a/b/", "a/b/file.txt", "c/", "c/new.txt"), tree(this.directory));
    }

    @Test
    void failedAndCancelledWritesKeepTheOldContentAndLeaveNothingBehind() throws Exception {
        Path file = writeFile(this.directory.resolve("file.txt"), "old");
        IOException failure = assertThrows(IOException.class, () -> FileUtils.write(file, out -> {
            out.write(new byte[FileUtils.BUFFER_SIZE * 2]);
            throw new IOException("simulated");
        }));
        assertEquals("simulated", failure.getMessage());
        FileTaskProgress progress = new FileTaskProgress();
        progress.requestCancel();
        assertThrows(CancellationException.class, () -> FileUtils.writeStream(file, new ByteArrayInputStream(new byte[10]), progress));
        FileTaskProgress cancelledInTheMiddle = new FileTaskProgress();
        InputStream endless = new InputStream() {
            @Override
            public int read() {
                if (cancelledInTheMiddle.getProcessedBytes() > FileUtils.BUFFER_SIZE) cancelledInTheMiddle.requestCancel();
                return 0;
            }
        };
        assertThrows(CancellationException.class, () -> FileUtils.writeStream(file, endless, cancelledInTheMiddle));
        assertEquals("old", Files.readString(file));
        assertEquals(List.of("file.txt"), tree(this.directory));
    }

    @Test
    void writesWhileTheThreadIsInterrupted() throws Exception {
        Path file = this.directory.resolve("file.txt");
        Thread.currentThread().interrupt();
        try {
            FileUtils.writeText(file, "content");
        } finally {
            assertTrue(Thread.interrupted());
        }
        assertEquals("content", Files.readString(file));
    }

    @Test
    void writesThroughLinksInsteadOfReplacingThem() throws Exception {
        Path real = writeFile(this.directory.resolve("shared/real.txt"), "old");
        Path link = this.directory.resolve("link.txt");
        Path relativeLink = this.directory.resolve("new.txt");
        createLinkOrSkip(link, real);
        createLinkOrSkip(relativeLink, Path.of("shared/new.txt"));
        FileUtils.writeText(link, "new");
        FileUtils.writeText(relativeLink, "created");
        assertTrue(Files.isSymbolicLink(link) && Files.isSymbolicLink(relativeLink));
        assertEquals("new", Files.readString(real));
        assertEquals("created", Files.readString(this.directory.resolve("shared/new.txt")));
    }

    @Test
    void keepsPermissionsAndNeverReplacesReadOnlyFiles() throws Exception {
        assumePosix(this.directory);
        assumeNotRoot();
        Path file = writeFile(this.directory.resolve("file.txt"), "old");
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-rw-r--"));
        FileUtils.writeText(file, "new");
        assertEquals("rw-rw-r--", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("r--r--r--"));
        assertThrows(AccessDeniedException.class, () -> FileUtils.writeText(file, "protected"));
        assertEquals("new", Files.readString(file));
    }

    @Test
    void onlyWritesChangedContent() throws Exception {
        Path file = this.directory.resolve("file.txt");
        FileTime old = FileTime.fromMillis(1_000_000L);
        assertTrue(FileUtils.writeTextIfChanged(file, "abc"));
        Files.setLastModifiedTime(file, old);
        assertFalse(FileUtils.writeTextIfChanged(file, "abc"));
        assertEquals(old, Files.getLastModifiedTime(file));
        assertTrue(FileUtils.writeTextIfChanged(file, "abd"));
        assertEquals("abd", Files.readString(file));
    }

    @Test
    void extractsResourcesOnlyWhenNeeded() throws Exception {
        String resource = "/de/keksuccino/persephone/file/FileUtilsTest.class";
        Path target = this.directory.resolve("web/resource.bin");
        assertTrue(FileUtils.extractResource(FileUtilsTest.class, resource, target, true));
        assertTrue(Files.size(target) > 0L);
        assertFalse(FileUtils.extractResource(FileUtilsTest.class, resource, target, false));
        Files.writeString(target, "edited");
        assertFalse(FileUtils.extractResource(FileUtilsTest.class, resource, target, true));
        assertEquals("edited", Files.readString(target));
        assertTrue(FileUtils.extractResource(FileUtilsTest.class, resource, target, false));
        assertThrows(FileNotFoundException.class, () -> FileUtils.extractResource(FileUtilsTest.class, "/missing.txt", this.directory.resolve("missing"), false));
    }

    @Test
    void findsAvailablePathsWithoutBreakingExtensions() throws Exception {
        Path image = this.directory.resolve("image.png");
        assertEquals(image, FileUtils.findAvailableFile(image));
        Files.createFile(image);
        Files.createFile(this.directory.resolve("image_1.png"));
        Path version = Files.createDirectory(this.directory.resolve("1.21.11"));
        Path noExtension = Files.createFile(this.directory.resolve("README"));
        assertEquals("image_2.png", FileUtils.findAvailableFile(image).getFileName().toString());
        assertEquals("1.21.11_1", FileUtils.findAvailableDirectory(version).getFileName().toString());
        assertEquals("README_1", FileUtils.findAvailableFile(noExtension).getFileName().toString());
    }

    @Test
    void findsAvailablePathsForNamesOfMaximumLength() throws Exception {
        Path file = writeFile(this.directory.resolve("a".repeat(251) + ".txt"), "");
        Path available = FileUtils.findAvailableFile(file);
        assertTrue(available.getFileName().toString().endsWith("a_1.txt"));
        FileUtils.writeText(available, "works");
    }

    @Test
    void findsAllDotDirectoriesThatHaveToGetHiddenOnWindows() {
        Path mod = this.directory.resolve(".mod");
        assertEquals(List.of(mod.resolve("cache/.images"), mod), FileUtils.findMissingDotDirectories(mod.resolve("cache/.images")));
        assertEquals(List.of(), FileUtils.findMissingDotDirectories(FilePrimitives.createTempPath(this.directory.resolve("moved"))));
    }

    @Test
    void privateFilesStayPrivateWhileTheyGetWritten() throws Exception {
        assumePosix(this.directory);
        Path file = writeFile(this.directory.resolve("token.txt"), "old");
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        FileUtils.write(file, out -> {
            for (Path entry : FileFinder.listFiles(this.directory)) {
                assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(entry)));
            }
        });
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
    }

    @Test
    void makesFilesExecutableForEveryoneWhoCanReadThem() throws Exception {
        assumePosix(this.directory);
        Path file = writeFile(this.directory.resolve("tool"), "");
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r-----"));
        FileUtils.setExecutable(file);
        assertEquals("rwxr-x---", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
    }

    @Test
    void measuresFilesDirectoriesAndFreeSpace() throws Exception {
        writeFile(this.directory.resolve("a.txt"), "12345");
        writeFile(this.directory.resolve("sub/b.txt"), "123");
        assertEquals(5L, FileUtils.getSize(this.directory.resolve("a.txt")));
        assertEquals(8L, FileUtils.getSize(this.directory));
        assertEquals(5L, FileUtils.getSize(this.directory, path -> !path.endsWith("sub"), null));
        assertEquals(0L, FileUtils.getSize(this.directory.resolve("missing")));
        assertTrue(FileUtils.getUsableSpace(this.directory.resolve("not/created/yet")) > 0L);
    }

    @ParameterizedTest
    @CsvSource({"0,0 B", "1023,1023 B", "1024,1.0 KB", "1536,1.5 KB", "1048524,1023.9 KB", "1048525,1.0 MB", "13002342,12.4 MB", "9223372036854775807,8.0 EB", "-2048,-2.0 KB"})
    void formatsSizes(long bytes, String expected) {
        assertEquals(expected, FileUtils.formatSize(bytes));
    }

    @Test
    void comparesContent() throws Exception {
        Path first = writeFile(this.directory.resolve("a.txt"), "same");
        Path second = writeFile(this.directory.resolve("b.txt"), "same");
        assertTrue(FileUtils.hasSameContent(first, second));
        assertFalse(FileUtils.hasSameContent(first, writeFile(second, "diff")));
        assertFalse(FileUtils.hasSameContent(first, this.directory.resolve("missing.txt")));
    }

    @Test
    void transfersWithProgress() throws Exception {
        byte[] content = new byte[FileUtils.BUFFER_SIZE + 10];
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        FileTaskProgress progress = new FileTaskProgress();
        assertEquals(content.length, FileUtils.transfer(new ByteArrayInputStream(content), out, progress));
        assertEquals(content.length, progress.getProcessedBytes());
        assertArrayEquals(content, out.toByteArray());
    }

}
